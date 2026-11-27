-- The simulated instant-payment rail of this repository (ADR 34, 43): participants, the key directory, transfers
-- settled one by one and at once, returns, the position of each participant and the switches of the faults. It
-- is modelled on the public architecture of an interoperable instant-payment system (a central key directory
-- and a gross, real-time settlement mechanism) and connects to nothing. Its schema belongs to the simulator
-- alone; the ledger never reads it. Amounts are bigint minor units of COP.

-- A participant: one per organization of the ledger that uses the rail, and the simulated external participant
-- that sends the test payments. Messages for a ledger participant are delivered to its delivery address.
CREATE TABLE rail.participants (
    id           text        PRIMARY KEY,
    kind         text        NOT NULL,
    name         text        NOT NULL,
    -- The enrolling side's own reference for itself (the organization's identifier); an enrollment with the same
    -- reference answers the same participant.
    reference    text,
    delivery_url text,
    created_at   timestamptz NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT participants_id_format CHECK (id ~ '^[0-9]{6}$'),
    CONSTRAINT participants_kind_known CHECK (kind IN ('ledger', 'external')),
    CONSTRAINT participants_reference_unique UNIQUE (reference),
    CONSTRAINT participants_delivery CHECK ((kind = 'ledger') = (delivery_url IS NOT NULL AND reference IS NOT NULL)),
    CONSTRAINT participants_name_length CHECK (char_length(name) BETWEEN 1 AND 140)
);

CREATE SEQUENCE rail.participant_numbers START 100001 MAXVALUE 899999;

INSERT INTO rail.participants (id, kind, name) VALUES ('900001', 'external', 'Simulated external participant');

-- The key directory. A key (its type and value) belongs to one account of one participant at a time across the
-- whole directory; an account may have several. Cancelled keys stay as history and never resolve.
CREATE TABLE rail.directory_keys (
    id                uuid        PRIMARY KEY,
    key_type          text        NOT NULL,
    key_value         text        NOT NULL,
    participant_id    text        NOT NULL REFERENCES rail.participants (id),
    account_reference text        NOT NULL,
    holder_name       text        NOT NULL,
    merchant          boolean     NOT NULL,
    status            text        NOT NULL,
    registered_at     timestamptz NOT NULL,
    cancelled_at      timestamptz,
    CONSTRAINT directory_keys_type_known CHECK (key_type IN ('document', 'mobile', 'email', 'alphanumeric', 'merchant_code')),
    CONSTRAINT directory_keys_status_known CHECK (status IN ('active', 'cancelled')),
    CONSTRAINT directory_keys_cancelled CHECK ((status = 'cancelled') = (cancelled_at IS NOT NULL)),
    -- A merchant code belongs to merchants only.
    CONSTRAINT directory_keys_merchant_code CHECK (key_type <> 'merchant_code' OR merchant)
);

CREATE UNIQUE INDEX directory_keys_one_owner ON rail.directory_keys (key_type, key_value) WHERE status = 'active';
CREATE INDEX directory_keys_participant_idx ON rail.directory_keys (participant_id, id);

-- A transfer: the payer's order, as the rail accepted it, and how it ended. It is born pending (or rejected at
-- once, never delivered, when its key does not resolve or its amount or currency is not allowed); a pending
-- transfer is settled or rejected once. It settles only before its deadline, which the database's own clock
-- decides: an answer that comes later never settles it.
CREATE TABLE rail.transfers (
    id                   uuid        PRIMARY KEY,
    debtor_participant   text        NOT NULL REFERENCES rail.participants (id),
    creditor_participant text        REFERENCES rail.participants (id),
    end_to_end_id        text        NOT NULL,
    order_message_id     text        NOT NULL,
    delivery_message_id  text        NOT NULL,
    fingerprint          bytea       NOT NULL,
    amount               bigint      NOT NULL,
    currency             text        NOT NULL,
    key_type             text        NOT NULL,
    key_value            text        NOT NULL,
    creditor_account     text,
    creditor_name        text,
    debtor_name          text        NOT NULL,
    debtor_account       text        NOT NULL,
    reference            text,
    channel              text        NOT NULL,
    status               text        NOT NULL,
    reason               text,
    -- The faults applied to this transfer, and the answer the creditor gave when one arrived.
    faults               text[]      NOT NULL DEFAULT '{}',
    creditor_answer      text,
    accepted_at          timestamptz NOT NULL,
    deadline_at          timestamptz NOT NULL,
    delivered_at         timestamptz,
    answered_at          timestamptz,
    resolved_at          timestamptz,
    notified_at          timestamptz,
    CONSTRAINT transfers_end_to_end_unique UNIQUE (debtor_participant, end_to_end_id),
    CONSTRAINT transfers_delivery_message_unique UNIQUE (delivery_message_id),
    CONSTRAINT transfers_channel_known CHECK (channel IN ('key', 'static_qr', 'dynamic_qr')),
    CONSTRAINT transfers_status_known CHECK (status IN ('pending', 'settled', 'rejected')),
    CONSTRAINT transfers_reason_known CHECK (reason IN ('AC03', 'AC04', 'AM02', 'AM03', 'AM05', 'AB05', 'AB06', 'MS03')),
    CONSTRAINT transfers_reason_where_rejected CHECK ((status = 'rejected') = (reason IS NOT NULL)),
    CONSTRAINT transfers_resolution CHECK ((status = 'pending') = (resolved_at IS NULL)),
    CONSTRAINT transfers_answer_known CHECK (creditor_answer IN ('ACCP', 'RJCT')),
    CONSTRAINT transfers_deadline CHECK (deadline_at > accepted_at AND deadline_at <= accepted_at + interval '20 seconds'),
    -- Settled: in time, to a creditor, in COP, within the amounts an entry can carry.
    CONSTRAINT transfers_settled_in_time CHECK (status <> 'settled' OR (resolved_at < deadline_at
        AND creditor_participant IS NOT NULL AND currency = 'COP' AND amount BETWEEN 1 AND 999999999999999)),
    -- A rejection for time comes once the deadline has passed.
    CONSTRAINT transfers_timeout_after_deadline CHECK (reason NOT IN ('AB05', 'AB06') OR resolved_at >= deadline_at)
);

CREATE INDEX transfers_created_idx ON rail.transfers (accepted_at DESC, id);
CREATE INDEX transfers_pending_idx ON rail.transfers (deadline_at) WHERE status = 'pending';
CREATE INDEX transfers_creditor_idx ON rail.transfers (creditor_participant, id);

-- A transfer moves once, from pending to settled or rejected, and only what its processing records changes.
CREATE FUNCTION rail.resolve_transfer_once() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    mutable text[] := ARRAY['status', 'reason', 'creditor_answer', 'delivered_at', 'answered_at', 'resolved_at', 'notified_at'];
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'transfers are never deleted' USING ERRCODE = 'restrict_violation';
    END IF;
    IF OLD.status <> NEW.status AND (OLD.status <> 'pending' OR NEW.status = 'pending') THEN
        RAISE EXCEPTION 'transfer % is % and cannot become %', OLD.id, OLD.status, NEW.status
            USING ERRCODE = 'restrict_violation';
    END IF;
    IF OLD.status <> 'pending' AND (NEW.reason IS DISTINCT FROM OLD.reason OR NEW.resolved_at IS DISTINCT FROM OLD.resolved_at) THEN
        RAISE EXCEPTION 'transfer % is resolved already', OLD.id USING ERRCODE = 'restrict_violation';
    END IF;
    IF (to_jsonb(NEW) - mutable) IS DISTINCT FROM (to_jsonb(OLD) - mutable) THEN
        RAISE EXCEPTION 'only the processing of transfer % may change', OLD.id USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER transfers_resolve_once AFTER UPDATE OR DELETE ON rail.transfers
    FOR EACH ROW EXECUTE FUNCTION rail.resolve_transfer_once();

-- A return: the participant that received a settled transfer sends it back. The rail decides it at once: settled
-- (reversed positions) or rejected. A transfer is returned once at most, and never for more than it settled.
CREATE TABLE rail.returns (
    id               uuid        PRIMARY KEY,
    transfer_id      uuid        REFERENCES rail.transfers (id),
    participant_id   text        NOT NULL REFERENCES rail.participants (id),
    message_id       text        NOT NULL,
    return_id        text        NOT NULL,
    original_tx_id   text        NOT NULL,
    fingerprint      bytea       NOT NULL,
    amount           bigint      NOT NULL,
    currency         text        NOT NULL,
    reason           text,
    status           text        NOT NULL,
    rejection_reason text,
    faults           text[]      NOT NULL DEFAULT '{}',
    received_at      timestamptz NOT NULL,
    CONSTRAINT returns_message_unique UNIQUE (participant_id, message_id),
    CONSTRAINT returns_status_known CHECK (status IN ('settled', 'rejected')),
    CONSTRAINT returns_rejection CHECK ((status = 'rejected') = (rejection_reason IS NOT NULL)),
    CONSTRAINT returns_rejection_known CHECK (rejection_reason IN ('AC03', 'AC04', 'AM02', 'AM03', 'AM05', 'AB05', 'AB06', 'MS03')),
    CONSTRAINT returns_settled_shape CHECK (status <> 'settled' OR (transfer_id IS NOT NULL AND currency = 'COP'
        AND amount BETWEEN 1 AND 999999999999999))
);

CREATE UNIQUE INDEX returns_once ON rail.returns (transfer_id) WHERE status = 'settled';
CREATE INDEX returns_created_idx ON rail.returns (received_at DESC, id);

-- A settled return gives back no more than its transfer settled, to the participant that received it; returns
-- are written once and never change.
CREATE FUNCTION rail.check_return() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP <> 'INSERT' THEN
        RAISE EXCEPTION 'returns are written once and never change' USING ERRCODE = 'restrict_violation';
    END IF;
    IF NEW.status = 'settled' AND NOT EXISTS (
            SELECT 1 FROM rail.transfers t WHERE t.id = NEW.transfer_id AND t.status = 'settled'
                AND t.creditor_participant = NEW.participant_id AND t.currency = NEW.currency AND NEW.amount <= t.amount) THEN
        RAISE EXCEPTION 'return % gives back more than transfer % settled for %', NEW.id, NEW.transfer_id, NEW.participant_id
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER returns_checked AFTER INSERT OR UPDATE OR DELETE ON rail.returns
    FOR EACH ROW EXECUTE FUNCTION rail.check_return();

-- What each participant received and sent in settled transfers and returns; its net position is the difference.
CREATE TABLE rail.positions (
    participant_id text        NOT NULL REFERENCES rail.participants (id),
    currency       text        NOT NULL,
    received       bigint      NOT NULL DEFAULT 0,
    sent           bigint      NOT NULL DEFAULT 0,
    updated_at     timestamptz NOT NULL,
    CONSTRAINT positions_pkey PRIMARY KEY (participant_id, currency),
    CONSTRAINT positions_totals CHECK (received >= 0 AND sent >= 0)
);

-- The faults that can be switched on: for the next operation only, or until switched off.
--   reject:            the rail rejects the operation even if the participant accepts it, and does not settle it;
--   slow_delivery:     the order reaches the participant that many seconds late;
--   slow_confirmation: the confirmation (or a return's answer) reaches the participant that many seconds late;
--   duplicate:         the order and the confirmation are delivered that many times at once;
--   drop_response:     the rail discards the participant's answer, so the deadline passes and nothing settles;
--   drop_confirmation: the rail settles and the confirmation (or a return's answer) never reaches the participant.
CREATE TABLE rail.faults (
    kind       text        PRIMARY KEY,
    mode       text        NOT NULL DEFAULT 'off',
    seconds    integer     NOT NULL DEFAULT 0,
    copies     integer     NOT NULL DEFAULT 2,
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT faults_kind_known CHECK (kind IN ('reject', 'slow_delivery', 'slow_confirmation', 'duplicate',
        'drop_response', 'drop_confirmation')),
    CONSTRAINT faults_mode_known CHECK (mode IN ('off', 'next', 'on')),
    CONSTRAINT faults_seconds_range CHECK (seconds BETWEEN 0 AND 120),
    CONSTRAINT faults_copies_range CHECK (copies BETWEEN 2 AND 20)
);

INSERT INTO rail.faults (kind, seconds) VALUES
    ('reject', 0), ('slow_delivery', 25), ('slow_confirmation', 15), ('duplicate', 0), ('drop_response', 0),
    ('drop_confirmation', 0);
