-- Payments: incoming payments over the instant-payment rail (a simulator of this repository), their returns,
-- the payment keys of wallets and each organization's enrollment in the rail. The money itself moves only
-- through the ledger's entry points; this schema keeps what each rail message decided. What the database can
-- guarantee, it guarantees: a payment moves forward only, once per step, and never changes otherwise; a
-- completed payment names exactly one entry, which comes from that very payment; a payment is returned at most
-- once; and a key lives on one wallet of an organization at a time (ADR 35 to 40).

CREATE SCHEMA payments;

-- Rows of this schema are never deleted, and only the columns named as trigger arguments may change.
CREATE FUNCTION payments.refuse_changes() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    mutable text[];
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'rows of %.% are never deleted', TG_TABLE_SCHEMA, TG_TABLE_NAME
            USING ERRCODE = 'restrict_violation';
    END IF;
    mutable := coalesce(TG_ARGV, '{}');
    IF (to_jsonb(NEW) - mutable) IS DISTINCT FROM (to_jsonb(OLD) - mutable) THEN
        RAISE EXCEPTION 'in %.% only these columns may change: %', TG_TABLE_SCHEMA, TG_TABLE_NAME,
            coalesce(nullif(array_to_string(mutable, ', '), ''), 'none')
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE FUNCTION payments.refuse_truncate() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '%.% is never truncated', TG_TABLE_SCHEMA, TG_TABLE_NAME USING ERRCODE = 'restrict_violation';
END
$$;

-- The organization as a participant of the rail: enrolled the first time it needs the rail, once.
CREATE TABLE payments.rail_participants (
    organization_id uuid        PRIMARY KEY REFERENCES identity.organizations (id),
    participant_id  text        NOT NULL,
    enrolled_at     timestamptz NOT NULL,
    CONSTRAINT rail_participants_id_unique UNIQUE (participant_id),
    CONSTRAINT rail_participants_id_format CHECK (participant_id ~ '^[0-9]{6}$')
);

-- A payment key of a wallet: how a payer names the wallet on the rail. It lives in the ledger and in the rail's
-- directory, or in neither: it is registered pending, becomes active once the rail registered it, or refused
-- when the rail did not; cancelling goes through cancelling to cancelled. A key's type and value belong to one
-- live key of the organization at a time. A key whose wallet closes stays: payments to it are refused.
CREATE TABLE payments.wallet_keys (
    id                  uuid        PRIMARY KEY,
    organization_id     uuid        NOT NULL,
    wallet_id           uuid        NOT NULL,
    key_type            text        NOT NULL,
    key_value           text        NOT NULL,
    status              text        NOT NULL,
    -- The Idempotency-Key of the request that registered it, so that a retry finds its own pending key.
    request_key         text,
    created_at          timestamptz NOT NULL,
    created_by          uuid        NOT NULL,
    activated_at        timestamptz,
    cancel_requested_at timestamptz,
    cancelled_by        uuid,
    cancelled_at        timestamptz,
    refused_at          timestamptz,
    refusal             text,
    CONSTRAINT wallet_keys_wallet_fk FOREIGN KEY (organization_id, wallet_id)
        REFERENCES accounts.wallets (organization_id, id),
    CONSTRAINT wallet_keys_type_known CHECK (key_type IN ('document', 'mobile', 'email', 'alphanumeric', 'merchant_code')),
    CONSTRAINT wallet_keys_status_known CHECK (status IN ('pending', 'active', 'cancelling', 'cancelled', 'refused')),
    CONSTRAINT wallet_keys_value_format CHECK (CASE key_type
        WHEN 'document' THEN key_value ~ '^([1-9][0-9]{2,9}|[0-9]{5,15}-[0-9]|[A-Z0-9]{5,20})$'
        WHEN 'mobile' THEN key_value ~ '^3[0-9]{9}$'
        WHEN 'email' THEN char_length(key_value) <= 64 AND key_value = lower(key_value) AND key_value ~ '^[^@\s]+@[^@\s]+\.[^@\s]+$'
        WHEN 'alphanumeric' THEN key_value ~ '^@[a-z0-9]{4,19}$'
        WHEN 'merchant_code' THEN key_value ~ '^[0-9]{10}$'
        ELSE false END),
    CONSTRAINT wallet_keys_created_at_is_id_time CHECK (created_at = uuid_extract_timestamp(id)),
    CONSTRAINT wallet_keys_activated CHECK ((status IN ('active', 'cancelling', 'cancelled')) = (activated_at IS NOT NULL)),
    CONSTRAINT wallet_keys_cancelling CHECK (
        (status IN ('cancelling', 'cancelled')) = (cancel_requested_at IS NOT NULL AND cancelled_by IS NOT NULL)),
    CONSTRAINT wallet_keys_cancelled CHECK ((status = 'cancelled') = (cancelled_at IS NOT NULL)),
    CONSTRAINT wallet_keys_refused CHECK ((status = 'refused') = (refused_at IS NOT NULL AND refusal IS NOT NULL)),
    CONSTRAINT wallet_keys_refusal_known CHECK (refusal IN ('taken', 'no_answer'))
);

CREATE UNIQUE INDEX wallet_keys_live ON payments.wallet_keys (organization_id, key_type, key_value)
    WHERE status IN ('pending', 'active', 'cancelling');
CREATE INDEX wallet_keys_wallet_idx ON payments.wallet_keys (wallet_id, id);
-- The worker's search for registrations and cancellations left half-done.
CREATE INDEX wallet_keys_unsettled_idx ON payments.wallet_keys (created_at) WHERE status IN ('pending', 'cancelling');

-- A key moves forward once per step: pending to active or refused, active to cancelling, cancelling to
-- cancelled. Nothing else of its row changes, and it is never deleted.
CREATE FUNCTION payments.move_key_once() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.status <> 'pending' THEN
            RAISE EXCEPTION 'key % is registered as %, but every key is born pending', NEW.id, NEW.status
                USING ERRCODE = 'check_violation';
        END IF;
        RETURN NULL;
    END IF;
    IF OLD.status IS DISTINCT FROM NEW.status AND NOT (
            (OLD.status = 'pending' AND NEW.status IN ('active', 'refused'))
            OR (OLD.status = 'active' AND NEW.status = 'cancelling')
            OR (OLD.status = 'cancelling' AND NEW.status = 'cancelled')) THEN
        RAISE EXCEPTION 'key % is % and cannot become %', OLD.id, OLD.status, NEW.status
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER wallet_keys_move_once AFTER INSERT OR UPDATE ON payments.wallet_keys
    FOR EACH ROW EXECUTE FUNCTION payments.move_key_once();
CREATE TRIGGER wallet_keys_keep AFTER UPDATE OR DELETE ON payments.wallet_keys
    FOR EACH ROW EXECUTE FUNCTION payments.refuse_changes('status', 'activated_at', 'cancel_requested_at',
        'cancelled_by', 'cancelled_at', 'refused_at', 'refusal');

-- An incoming payment: what the rail delivered (an order of its own identifier, rail_transaction_id), what the
-- ledger decided and how it ended. It is born received and, in the same transaction, accepted or rejected
-- (rejected says why, with an ISO 20022 status reason). An accepted payment ends once: completed when the rail
-- settled it and the wallet took the entry, unapplied when the rail settled it but the wallet no longer took it
-- (the money waits in 2600 to go back), failed when the rail did not settle it. A completed or unapplied payment
-- may be returned once. The entry it names is of its organization and comes from this very payment.
CREATE TABLE payments.incoming_payments (
    id                  uuid        PRIMARY KEY,
    organization_id     uuid        NOT NULL,
    participant_id      text        NOT NULL,
    rail_transaction_id text        NOT NULL,
    rail_message_id     text        NOT NULL,
    end_to_end_id       text        NOT NULL,
    -- SHA-256 of what the order says, so that the same identifier with other content is told apart (AM05).
    fingerprint         bytea       NOT NULL,
    -- In minor units of the currency; empty when the order's amount could not be read as one.
    amount              bigint,
    currency            text        NOT NULL,
    key_type            text        NOT NULL,
    key_value           text        NOT NULL,
    creditor_account    text,
    debtor_name         text        NOT NULL,
    debtor_account      text,
    debtor_participant  text        NOT NULL,
    reference           text,
    wallet_id           uuid,
    account_id          uuid,
    status              text        NOT NULL,
    reason              text,
    -- When the rail accepted the payer's order: where the time to the answer and to the entry is measured from.
    ordered_at          timestamptz,
    received_at         timestamptz NOT NULL,
    decided_at          timestamptz,
    settled_at          timestamptz,
    failed_at           timestamptz,
    returned_at         timestamptz,
    entry_id            uuid,
    entry_origin_type   text        GENERATED ALWAYS AS ('incoming_payment') STORED,
    CONSTRAINT incoming_payments_rail_unique UNIQUE (organization_id, rail_transaction_id),
    -- Target of the returns' foreign key: a return belongs to its payment's organization.
    CONSTRAINT incoming_payments_return_key UNIQUE (id, organization_id),
    CONSTRAINT incoming_payments_participant_fk FOREIGN KEY (organization_id)
        REFERENCES payments.rail_participants (organization_id),
    CONSTRAINT incoming_payments_wallet_fk FOREIGN KEY (organization_id, wallet_id)
        REFERENCES accounts.wallets (organization_id, id),
    -- The entry exists, belongs to the organization and comes from this very payment (V007).
    CONSTRAINT incoming_payments_entry_fk FOREIGN KEY (entry_id, organization_id, entry_origin_type, id)
        REFERENCES ledger.entries (id, organization_id, origin_type, origin_id),
    CONSTRAINT incoming_payments_status_known CHECK (
        status IN ('received', 'accepted', 'rejected', 'completed', 'unapplied', 'failed', 'returned')),
    CONSTRAINT incoming_payments_received_at_is_id_time CHECK (received_at = uuid_extract_timestamp(id)),
    CONSTRAINT incoming_payments_reason_known CHECK (reason IN ('AC03', 'AC04', 'AM02', 'AM03', 'AM05', 'AB05', 'AB06', 'MS03')),
    -- A rejected or a failed payment says why; no other does.
    CONSTRAINT incoming_payments_reason_where_refused CHECK ((status IN ('rejected', 'failed')) = (reason IS NOT NULL)),
    -- What was accepted names its wallet and account, in COP, with an amount an entry can carry.
    CONSTRAINT incoming_payments_accepted_shape CHECK (status IN ('received', 'rejected')
        OR (wallet_id IS NOT NULL AND account_id IS NOT NULL AND currency = 'COP' AND amount BETWEEN 1 AND 999999999999999)),
    CONSTRAINT incoming_payments_decided CHECK ((status = 'received') = (decided_at IS NULL)),
    CONSTRAINT incoming_payments_settled CHECK ((status IN ('completed', 'unapplied', 'returned')) = (settled_at IS NOT NULL)),
    CONSTRAINT incoming_payments_entry CHECK ((status IN ('completed', 'unapplied', 'returned')) = (entry_id IS NOT NULL)),
    CONSTRAINT incoming_payments_failed CHECK ((status = 'failed') = (failed_at IS NOT NULL)),
    CONSTRAINT incoming_payments_returned CHECK ((status = 'returned') = (returned_at IS NOT NULL)),
    CONSTRAINT incoming_payments_in_order CHECK (
        decided_at >= received_at AND settled_at >= decided_at AND failed_at >= decided_at AND returned_at >= settled_at)
);

CREATE INDEX incoming_payments_organization_idx ON payments.incoming_payments (organization_id, id);
CREATE INDEX incoming_payments_status_idx ON payments.incoming_payments (organization_id, status, id);
CREATE INDEX incoming_payments_wallet_idx ON payments.incoming_payments (wallet_id, id);
-- The worker's search for accepted payments whose confirmation did not arrive.
CREATE INDEX incoming_payments_awaiting_idx ON payments.incoming_payments (decided_at) WHERE status = 'accepted';

-- A return of an incoming payment, whole and through the rail. Its money waits apart until the rail answers: a
-- completed payment's in a hold on the wallet (the return's hold, which comes from the return), an unapplied
-- payment's in 2600. Pending until the rail answers; then completed (an entry gave the money back: the hold's
-- capture, or an entry of kind payment_return from 2600) or rejected (the hold is released; the payment may be
-- returned again). At most one return of a payment is pending or completed.
CREATE TABLE payments.payment_returns (
    id                uuid        PRIMARY KEY,
    organization_id   uuid        NOT NULL,
    payment_id        uuid        NOT NULL,
    -- Where the money was when the return was asked for: completed (the wallet) or unapplied (2600).
    from_status       text        NOT NULL,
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
    hold_id           uuid,
    hold_origin_type  text        GENERATED ALWAYS AS ('payment_return') STORED,
    entry_id          uuid,
    -- A completed payment's return is the capture of its hold; an unapplied payment's, an entry from the return.
    entry_origin_type text        GENERATED ALWAYS AS (CASE WHEN hold_id IS NULL THEN 'payment_return' ELSE 'hold' END) STORED,
    entry_origin_id   uuid        GENERATED ALWAYS AS (coalesce(hold_id, id)) STORED,
    CONSTRAINT payment_returns_message_unique UNIQUE (rail_message_id),
    CONSTRAINT payment_returns_payment_fk FOREIGN KEY (payment_id, organization_id)
        REFERENCES payments.incoming_payments (id, organization_id),
    -- The hold exists, belongs to the organization and comes from this very return.
    CONSTRAINT payment_returns_hold_fk FOREIGN KEY (hold_id, organization_id, hold_origin_type, id)
        REFERENCES ledger.holds (id, organization_id, origin_type, origin_id),
    -- The entry exists, belongs to the organization and comes from the return's hold, or from the return itself.
    CONSTRAINT payment_returns_entry_fk FOREIGN KEY (entry_id, organization_id, entry_origin_type, entry_origin_id)
        REFERENCES ledger.entries (id, organization_id, origin_type, origin_id),
    CONSTRAINT payment_returns_status_known CHECK (status IN ('pending', 'completed', 'rejected')),
    CONSTRAINT payment_returns_from_status_known CHECK (from_status IN ('completed', 'unapplied')),
    CONSTRAINT payment_returns_reason_known CHECK (reason IN (
        'requested_by_holder', 'not_recognized', 'duplicate_payment', 'suspected_fraud', 'wallet_closed', 'other')),
    CONSTRAINT payment_returns_rejection_reason_known CHECK (
        rejection_reason IN ('AC03', 'AC04', 'AM02', 'AM03', 'AM05', 'AB05', 'AB06', 'MS03')),
    CONSTRAINT payment_returns_amount_range CHECK (amount BETWEEN 1 AND 999999999999999),
    CONSTRAINT payment_returns_currency CHECK (currency = 'COP'),
    CONSTRAINT payment_returns_requested_at_is_id_time CHECK (requested_at = uuid_extract_timestamp(id)),
    CONSTRAINT payment_returns_hold_where_completed CHECK ((from_status = 'completed') = (hold_id IS NOT NULL)),
    CONSTRAINT payment_returns_entry CHECK ((status = 'completed') = (entry_id IS NOT NULL)),
    CONSTRAINT payment_returns_rejection CHECK ((status = 'rejected') = (rejection_reason IS NOT NULL)),
    CONSTRAINT payment_returns_resolution CHECK ((status = 'pending') = (resolved_at IS NULL) AND resolved_at >= requested_at)
);

CREATE UNIQUE INDEX payment_returns_one_live ON payments.payment_returns (payment_id) WHERE status IN ('pending', 'completed');
CREATE INDEX payment_returns_payment_idx ON payments.payment_returns (payment_id, id);
-- The worker's search for returns the rail did not answer.
CREATE INDEX payment_returns_pending_idx ON payments.payment_returns (requested_at) WHERE status = 'pending';

-- A payment is born received and moves forward once per step: received to accepted or rejected; accepted to
-- completed, unapplied or failed; completed or unapplied to returned, which needs its completed return. Only the
-- columns of each step change, each set once; nothing else of its row ever changes, and it is never deleted.
CREATE FUNCTION payments.move_payment_once() RETURNS trigger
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
            OR (OLD.entry_id IS NOT NULL AND NEW.entry_id IS DISTINCT FROM OLD.entry_id) THEN
        RAISE EXCEPTION 'payment % keeps what each of its steps set', OLD.id USING ERRCODE = 'restrict_violation';
    END IF;
    IF NEW.status = 'returned' AND NOT EXISTS (
            SELECT 1 FROM payments.payment_returns WHERE payment_id = NEW.id AND status = 'completed') THEN
        RAISE EXCEPTION 'payment % is returned only by a completed return', NEW.id USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER incoming_payments_move_once AFTER INSERT OR UPDATE ON payments.incoming_payments
    FOR EACH ROW EXECUTE FUNCTION payments.move_payment_once();
CREATE TRIGGER incoming_payments_keep AFTER UPDATE OR DELETE ON payments.incoming_payments
    FOR EACH ROW EXECUTE FUNCTION payments.refuse_changes('status', 'reason', 'decided_at', 'settled_at', 'failed_at',
        'returned_at', 'entry_id');

-- A return is born pending and is resolved once, completed or rejected, with nothing but its resolution.
CREATE FUNCTION payments.resolve_return_once() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.status <> 'pending' THEN
            RAISE EXCEPTION 'return % is asked for as %, but every return is born pending', NEW.id, NEW.status
                USING ERRCODE = 'check_violation';
        END IF;
        RETURN NULL;
    END IF;
    IF OLD.status <> 'pending' OR NEW.status = 'pending' THEN
        RAISE EXCEPTION 'return % is % and cannot become %', OLD.id, OLD.status, NEW.status
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER payment_returns_resolve_once AFTER INSERT OR UPDATE ON payments.payment_returns
    FOR EACH ROW EXECUTE FUNCTION payments.resolve_return_once();
CREATE TRIGGER payment_returns_keep AFTER UPDATE OR DELETE ON payments.payment_returns
    FOR EACH ROW EXECUTE FUNCTION payments.refuse_changes('status', 'rejection_reason', 'resolved_at', 'entry_id');

-- A completed return leaves its payment returned when the transaction commits.
CREATE FUNCTION payments.check_return_completed() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.status = 'completed' AND NOT EXISTS (
            SELECT 1 FROM payments.incoming_payments WHERE id = NEW.payment_id AND status = 'returned') THEN
        RAISE EXCEPTION 'return % is completed but its payment % is not returned', NEW.id, NEW.payment_id
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE CONSTRAINT TRIGGER payment_returns_payment_returned AFTER UPDATE ON payments.payment_returns
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION payments.check_return_completed();

-- Enrollments never change.
CREATE TRIGGER rail_participants_keep AFTER UPDATE OR DELETE ON payments.rail_participants
    FOR EACH ROW EXECUTE FUNCTION payments.refuse_changes();

CREATE TRIGGER rail_participants_no_truncate BEFORE TRUNCATE ON payments.rail_participants
    FOR EACH STATEMENT EXECUTE FUNCTION payments.refuse_truncate();
CREATE TRIGGER wallet_keys_no_truncate BEFORE TRUNCATE ON payments.wallet_keys
    FOR EACH STATEMENT EXECUTE FUNCTION payments.refuse_truncate();
CREATE TRIGGER incoming_payments_no_truncate BEFORE TRUNCATE ON payments.incoming_payments
    FOR EACH STATEMENT EXECUTE FUNCTION payments.refuse_truncate();
CREATE TRIGGER payment_returns_no_truncate BEFORE TRUNCATE ON payments.payment_returns
    FOR EACH STATEMENT EXECUTE FUNCTION payments.refuse_truncate();
