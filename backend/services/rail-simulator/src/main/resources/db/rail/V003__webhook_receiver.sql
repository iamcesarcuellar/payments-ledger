-- The simulator's webhook test receiver (ADR 82), in a schema of its own (receiver) of the stack's PostgreSQL, migrated
-- with the simulator's own history. It stands for a destination of the ledger's webhooks on the local stack: each
-- receiver, known by its name, keeps the secret it verifies signatures with and two faults, and everything it receives
-- is kept with whether its signature was valid. Every piece of its data is synthetic.

CREATE SCHEMA receiver;

-- A receiver: its name (the last segment of its address, /webhooks/<name>), the secret it verifies signatures with, and
-- its two faults: answer 500 to the next fail_next deliveries, and take slow_seconds before answering the next slow_next.
CREATE TABLE receiver.receivers (
    name              text        PRIMARY KEY,
    secret            text,
    secret_updated_at timestamptz,
    fail_next         integer     NOT NULL DEFAULT 0,
    slow_next         integer     NOT NULL DEFAULT 0,
    slow_seconds      integer     NOT NULL DEFAULT 10,
    created_at        timestamptz NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT receivers_name_format CHECK (name ~ '^[a-z0-9][a-z0-9-]{1,38}[a-z0-9]$'),
    CONSTRAINT receivers_secret_complete CHECK ((secret IS NULL) = (secret_updated_at IS NULL)),
    CONSTRAINT receivers_faults_range CHECK (fail_next BETWEEN 0 AND 1000 AND slow_next BETWEEN 0 AND 1000
        AND slow_seconds BETWEEN 1 AND 120)
);

-- What a receiver received, written once: the headers that matter, the body as it arrived, whether the signature was
-- valid with the secret the receiver had then (null when it had none), what it answered and how long it waited.
CREATE TABLE receiver.received (
    id              uuid        PRIMARY KEY,
    receiver        text        NOT NULL REFERENCES receiver.receivers (name),
    event_id        text,
    event_type      text,
    timestamp_value text,
    signature       text,
    signature_valid boolean,
    answered_status integer     NOT NULL,
    delayed_ms      integer     NOT NULL DEFAULT 0,
    body            text        NOT NULL,
    received_at     timestamptz NOT NULL,
    CONSTRAINT received_status_range CHECK (answered_status BETWEEN 100 AND 599),
    CONSTRAINT received_delay_range CHECK (delayed_ms >= 0)
);

CREATE INDEX received_newest_idx ON receiver.received (received_at DESC);
CREATE INDEX received_receiver_idx ON receiver.received (receiver, received_at DESC);

CREATE FUNCTION receiver.refuse_change() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% on %.% refused: what was received is never changed', TG_OP, TG_TABLE_SCHEMA, TG_TABLE_NAME
        USING ERRCODE = 'restrict_violation';
END
$$;

CREATE TRIGGER received_append_only BEFORE UPDATE OR DELETE ON receiver.received
    FOR EACH ROW EXECUTE FUNCTION receiver.refuse_change();
