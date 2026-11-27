-- Charges and the release schedule in payments (ADR 50 to 55). A payment credited to a merchant now pays its charges
-- in its own entry, and its net may stay apart in a hold of the release schedule until a date the payment keeps. A
-- return gives everything back: the wallet the net it kept (the capture of the return's hold, as before) and the
-- organization what it charged (one more entry, from the return). When the net was zero there is nothing to set
-- apart, so a completed payment's return no longer always has a hold, as V009 required. Payments and returns
-- recorded before this migration keep what they had: no charges, the whole amount in the wallet.

-- The payment's release schedule: the hold that keeps its net apart (it comes from this very payment) and the instant
-- the net is available, set once when the payment is credited to a wallet.
ALTER TABLE payments.incoming_payments
    ADD COLUMN release_hold_id          uuid,
    ADD COLUMN release_hold_origin_type text GENERATED ALWAYS AS ('incoming_payment') STORED,
    ADD COLUMN available_at             timestamptz,
    ADD CONSTRAINT incoming_payments_release_hold_fk FOREIGN KEY (release_hold_id, organization_id, release_hold_origin_type, id)
        REFERENCES ledger.holds (id, organization_id, origin_type, origin_id),
    ADD CONSTRAINT incoming_payments_release_hold_where_credited CHECK (
        release_hold_id IS NULL OR (status IN ('completed', 'returned') AND available_at IS NOT NULL)),
    ADD CONSTRAINT incoming_payments_available_where_credited CHECK (
        available_at IS NULL OR (status IN ('completed', 'returned') AND available_at >= settled_at));

-- A payment moves forward once per step, as V009 set; the release hold and the instant of availability are set
-- once, with the settlement, like its entry.
CREATE OR REPLACE FUNCTION payments.move_payment_once() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.status <> 'received' THEN
            RAISE EXCEPTION 'payment % arrives as %, but every payment is born received', NEW.id, NEW.status
                USING ERRCODE = 'check_violation';
        END IF;
        RETURN NULL;
    END IF;
    IF NOT ((OLD.status = 'received' AND NEW.status IN ('accepted', 'rejected'))
            OR (OLD.status = 'accepted' AND NEW.status IN ('completed', 'unapplied', 'failed'))
            OR (OLD.status IN ('completed', 'unapplied') AND NEW.status = 'returned')) THEN
        RAISE EXCEPTION 'payment % is % and cannot become %', OLD.id, OLD.status, NEW.status
            USING ERRCODE = 'restrict_violation';
    END IF;
    IF (OLD.decided_at IS NOT NULL AND NEW.decided_at IS DISTINCT FROM OLD.decided_at)
            OR (OLD.reason IS NOT NULL AND NEW.reason IS DISTINCT FROM OLD.reason)
            OR (OLD.settled_at IS NOT NULL AND NEW.settled_at IS DISTINCT FROM OLD.settled_at)
            OR (OLD.entry_id IS NOT NULL AND NEW.entry_id IS DISTINCT FROM OLD.entry_id)
            OR (OLD.settled_at IS NOT NULL AND NEW.release_hold_id IS DISTINCT FROM OLD.release_hold_id)
            OR (OLD.settled_at IS NOT NULL AND NEW.available_at IS DISTINCT FROM OLD.available_at) THEN
        RAISE EXCEPTION 'payment % keeps what each of its steps set', OLD.id USING ERRCODE = 'restrict_violation';
    END IF;
    IF NEW.status = 'returned' AND NOT EXISTS (
            SELECT 1 FROM payments.payment_returns WHERE payment_id = NEW.id AND status = 'completed') THEN
        RAISE EXCEPTION 'payment % is returned only by a completed return', NEW.id USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END
$$;

DROP TRIGGER incoming_payments_keep ON payments.incoming_payments;
CREATE TRIGGER incoming_payments_keep AFTER UPDATE OR DELETE ON payments.incoming_payments
    FOR EACH ROW EXECUTE FUNCTION payments.refuse_changes('status', 'reason', 'decided_at', 'settled_at', 'failed_at',
        'returned_at', 'entry_id', 'release_hold_id', 'available_at');

-- A return of a completed payment gives back two parts: the wallet's net, set apart in the return's hold (there is
-- one only when the net is not zero) and captured into 1100; and what the organization charged (charges_amount),
-- given back by one entry of kind payment_return from the return, which debits what the charges credited and
-- credits 1100. An unapplied payment had no charges: its money waits in 2600, as before. Each entry is named through
-- a composite foreign key on its origin, and the ledger keeps one payment_return entry per return.
ALTER TABLE payments.payment_returns
    ADD COLUMN charges_amount            bigint NOT NULL DEFAULT 0,
    ADD COLUMN charges_entry_id          uuid,
    ADD COLUMN charges_entry_origin_type text GENERATED ALWAYS AS ('payment_return') STORED,
    DROP CONSTRAINT payment_returns_hold_where_completed,
    DROP CONSTRAINT payment_returns_entry,
    ADD CONSTRAINT payment_returns_charges_entry_fk FOREIGN KEY (charges_entry_id, organization_id, charges_entry_origin_type, id)
        REFERENCES ledger.entries (id, organization_id, origin_type, origin_id),
    ADD CONSTRAINT payment_returns_charges_range CHECK (
        charges_amount BETWEEN 0 AND amount AND (from_status = 'completed' OR charges_amount = 0)),
    -- The wallet sets apart its net, the amount minus what the organization gives back, only when it is not zero.
    ADD CONSTRAINT payment_returns_hold_where_held CHECK (
        (hold_id IS NOT NULL) = (from_status = 'completed' AND charges_amount < amount)),
    -- A completed return names the entry that took the money back from where it waited (the wallet's hold or 2600),
    -- and, when the organization charged something, the entry that gave that back.
    ADD CONSTRAINT payment_returns_entry CHECK (
        (entry_id IS NOT NULL) = (status = 'completed' AND (hold_id IS NOT NULL OR from_status = 'unapplied'))),
    ADD CONSTRAINT payment_returns_charges_entry CHECK (
        (charges_entry_id IS NOT NULL) = (status = 'completed' AND charges_amount > 0));

DROP TRIGGER payment_returns_keep ON payments.payment_returns;
CREATE TRIGGER payment_returns_keep AFTER UPDATE OR DELETE ON payments.payment_returns
    FOR EACH ROW EXECUTE FUNCTION payments.refuse_changes('status', 'rejection_reason', 'resolved_at', 'entry_id',
        'charges_entry_id');
