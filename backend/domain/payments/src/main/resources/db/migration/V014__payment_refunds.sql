-- Refunds of incoming payments (ADR 65): part or all of a completed payment goes back to its payer through the rail, as
-- a return of that amount, at the request of whoever received it. A payment may have several. Its money waits apart in a
-- hold on the wallet that comes from the refund until the rail answers; then the hold is captured into 1100 (an entry of
-- kind hold_capture, from the hold) or released. The payment's charges are not touched. What the database can
-- guarantee, it guarantees: a refund is born pending and resolved once; what a payment's refunds pending and completed
-- add up to never exceeds its amount; only a completed payment is refunded; and a payment is either refunded in parts or
-- returned whole, never both.

CREATE TABLE payments.payment_refunds (
    id                uuid        PRIMARY KEY,
    organization_id   uuid        NOT NULL,
    payment_id        uuid        NOT NULL,
    amount            bigint      NOT NULL,
    currency          text        NOT NULL,
    reason            text        NOT NULL,
    status            text        NOT NULL,
    rejection_reason  text,
    -- The identifier of the return message the ledger sends (and sends again, unchanged, if the rail never got it).
    rail_message_id   text        NOT NULL,
    request_key       text,
    requested_by      uuid        NOT NULL,
    requested_at      timestamptz NOT NULL,
    resolved_at       timestamptz,
    hold_id           uuid        NOT NULL,
    hold_origin_type  text        GENERATED ALWAYS AS ('payment_refund') STORED,
    entry_id          uuid,
    entry_origin_type text        GENERATED ALWAYS AS ('hold') STORED,
    CONSTRAINT payment_refunds_message_unique UNIQUE (rail_message_id),
    CONSTRAINT payment_refunds_payment_fk FOREIGN KEY (payment_id, organization_id)
        REFERENCES payments.incoming_payments (id, organization_id),
    -- The hold exists, belongs to the organization and comes from this very refund.
    CONSTRAINT payment_refunds_hold_fk FOREIGN KEY (hold_id, organization_id, hold_origin_type, id)
        REFERENCES ledger.holds (id, organization_id, origin_type, origin_id),
    -- The entry is the capture of the refund's own hold.
    CONSTRAINT payment_refunds_entry_fk FOREIGN KEY (entry_id, organization_id, entry_origin_type, hold_id)
        REFERENCES ledger.entries (id, organization_id, origin_type, origin_id),
    CONSTRAINT payment_refunds_status_known CHECK (status IN ('pending', 'completed', 'rejected')),
    CONSTRAINT payment_refunds_reason_known CHECK (
        reason IN ('requested_by_payer', 'goods_returned', 'order_cancelled', 'overpayment', 'other')),
    CONSTRAINT payment_refunds_rejection_reason_known CHECK (
        rejection_reason IN ('AC03', 'AC04', 'AM02', 'AM03', 'AM05', 'AB05', 'AB06', 'MS03')),
    CONSTRAINT payment_refunds_amount_range CHECK (amount BETWEEN 1 AND 999999999999999),
    CONSTRAINT payment_refunds_currency CHECK (currency = 'COP'),
    CONSTRAINT payment_refunds_requested_at_is_id_time CHECK (requested_at = uuid_extract_timestamp(id)),
    CONSTRAINT payment_refunds_entry CHECK ((status = 'completed') = (entry_id IS NOT NULL)),
    CONSTRAINT payment_refunds_rejection CHECK ((status = 'rejected') = (rejection_reason IS NOT NULL)),
    CONSTRAINT payment_refunds_resolution CHECK ((status = 'pending') = (resolved_at IS NULL) AND resolved_at >= requested_at)
);

CREATE INDEX payment_refunds_payment_idx ON payments.payment_refunds (payment_id, id);
-- The worker's search for refunds the rail did not answer.
CREATE INDEX payment_refunds_pending_idx ON payments.payment_refunds (requested_at) WHERE status = 'pending';

-- A refund is born pending and is resolved once, completed or rejected, with nothing but its resolution.
CREATE FUNCTION payments.resolve_refund_once() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.status <> 'pending' THEN
            RAISE EXCEPTION 'refund % is asked for as %, but every refund is born pending', NEW.id, NEW.status
                USING ERRCODE = 'check_violation';
        END IF;
        RETURN NULL;
    END IF;
    IF OLD.status <> 'pending' OR NEW.status = 'pending' THEN
        RAISE EXCEPTION 'refund % is % and cannot become %', OLD.id, OLD.status, NEW.status
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER payment_refunds_resolve_once AFTER INSERT OR UPDATE ON payments.payment_refunds
    FOR EACH ROW EXECUTE FUNCTION payments.resolve_refund_once();
CREATE TRIGGER payment_refunds_keep AFTER UPDATE OR DELETE ON payments.payment_refunds
    FOR EACH ROW EXECUTE FUNCTION payments.refuse_changes('status', 'rejection_reason', 'resolved_at', 'entry_id');
CREATE TRIGGER payment_refunds_no_truncate BEFORE TRUNCATE ON payments.payment_refunds
    FOR EACH STATEMENT EXECUTE FUNCTION payments.refuse_truncate();

-- A refund is written only for a completed payment without a whole return pending or completed, and what the payment's
-- refunds pending and completed add up to never exceeds its amount. The payment's row is locked first, so that refunds
-- of one payment written at once are checked one after another, each seeing the others once they commit.
CREATE FUNCTION payments.check_refund_total() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    payment  payments.incoming_payments%ROWTYPE;
    refunded bigint;
BEGIN
    SELECT * INTO payment FROM payments.incoming_payments WHERE id = NEW.payment_id FOR UPDATE;
    IF TG_OP = 'INSERT' THEN
        IF payment.status <> 'completed' THEN
            RAISE EXCEPTION 'payment % is %: only a completed payment is refunded', payment.id, payment.status
                USING ERRCODE = 'check_violation';
        END IF;
        IF EXISTS (SELECT 1 FROM payments.payment_returns
                   WHERE payment_id = NEW.payment_id AND status IN ('pending', 'completed')) THEN
            RAISE EXCEPTION 'payment % has a whole return: it is not refunded', payment.id USING ERRCODE = 'check_violation';
        END IF;
    END IF;
    SELECT coalesce(sum(amount), 0) INTO refunded FROM payments.payment_refunds
        WHERE payment_id = NEW.payment_id AND status IN ('pending', 'completed');
    IF refunded > payment.amount THEN
        RAISE EXCEPTION 'the refunds of payment % add up to %, more than its amount %', payment.id, refunded, payment.amount
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER payment_refunds_within_amount AFTER INSERT OR UPDATE ON payments.payment_refunds
    FOR EACH ROW EXECUTE FUNCTION payments.check_refund_total();

-- A whole return is written only for a payment without refunds pending or completed. The payment's row is locked
-- first, as for refunds, so that a return and a refund of the same payment are checked one after the other.
CREATE FUNCTION payments.check_return_without_refunds() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    PERFORM 1 FROM payments.incoming_payments WHERE id = NEW.payment_id FOR UPDATE;
    IF EXISTS (SELECT 1 FROM payments.payment_refunds
               WHERE payment_id = NEW.payment_id AND status IN ('pending', 'completed')) THEN
        RAISE EXCEPTION 'payment % has refunds: it is not returned whole', NEW.payment_id USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER payment_returns_without_refunds AFTER INSERT ON payments.payment_returns
    FOR EACH ROW EXECUTE FUNCTION payments.check_return_without_refunds();
