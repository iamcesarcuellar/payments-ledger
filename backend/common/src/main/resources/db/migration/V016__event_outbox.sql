-- Events: every fact of the ledger leaves as an event (ADR 70, 71). An event is written into the outbox in the same
-- transaction as its fact, by the common piece every module uses; a relay publishes it to Kafka and marks it published
-- once Kafka has confirmed it. Consumers keep, in the inbox, which events they have applied, in the same transaction as
-- the effect. Shared by every module, so these tables belong to the common platform module and live in its schema.

-- The outbox. Rows are only ever inserted; the relay sets the published mark once, and the purge deletes rows published
-- long ago (ADR 70). The position is the order in which events were written; the lane is derived from the key, so every
-- event of a key lands in the same lane, and one relay at a time publishes a lane, oldest position first (ADR 74).
CREATE TABLE common.outbox (
    position        bigint      GENERATED ALWAYS AS IDENTITY,
    event_id        uuid        NOT NULL,
    topic           text        NOT NULL,
    event_type      text        NOT NULL,
    schema_version  smallint    NOT NULL,
    organization_id uuid        NOT NULL,
    event_key       uuid        NOT NULL,
    -- Eight lanes, from the last byte of the key: random in a UUID version 7, so keys spread evenly.
    lane            smallint    GENERATED ALWAYS AS (get_byte(uuid_send(event_key), 15) % 8) STORED,
    occurred_at     timestamptz NOT NULL,
    -- The W3C trace context of whoever produced the event, when there was one.
    traceparent     text,
    -- The whole event as it is published: its envelope and its body, in JSON.
    message         text        NOT NULL,
    published_at    timestamptz,
    CONSTRAINT outbox_pkey PRIMARY KEY (position),
    CONSTRAINT outbox_event_unique UNIQUE (event_id),
    CONSTRAINT outbox_topic_format CHECK (topic ~ '^[a-z]+(\.[a-z]+(-[a-z]+)*)+\.v[1-9][0-9]*$'),
    CONSTRAINT outbox_type_format CHECK (event_type ~ '^[a-z]+(_[a-z]+)*\.[a-z]+(_[a-z]+)*$'),
    CONSTRAINT outbox_schema_version_range CHECK (schema_version BETWEEN 1 AND 999),
    CONSTRAINT outbox_traceparent_format CHECK (traceparent ~ '^[0-9a-f]{2}-[0-9a-f]{32}-[0-9a-f]{16}-[0-9a-f]{2}$'),
    CONSTRAINT outbox_message_is_an_object CHECK (left(message, 1) = '{'),
    CONSTRAINT outbox_event_id_is_v7 CHECK (uuid_extract_version(event_id) = 7),
    CONSTRAINT outbox_published_after CHECK (published_at >= occurred_at - interval '1 minute')
);

-- What each lane has still to publish, oldest first, and what the purge may delete.
CREATE INDEX outbox_pending_idx ON common.outbox (lane, position) WHERE published_at IS NULL;
CREATE INDEX outbox_published_idx ON common.outbox (published_at) WHERE published_at IS NOT NULL;

-- Only the published mark changes, once; only a published event is deleted. It runs after the row is written so that
-- every column, the generated lane included, is compared as stored.
CREATE FUNCTION common.keep_outbox() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF OLD.published_at IS NULL THEN
            RAISE EXCEPTION 'event % is deleted from the outbox only once published', OLD.event_id
                USING ERRCODE = 'restrict_violation';
        END IF;
        RETURN NULL;
    END IF;
    IF OLD.published_at IS NOT NULL OR NEW.published_at IS NULL
            OR (to_jsonb(NEW) - 'published_at') IS DISTINCT FROM (to_jsonb(OLD) - 'published_at') THEN
        RAISE EXCEPTION 'in common.outbox only the published mark of an event is set, once'
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE FUNCTION common.refuse_truncate() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '%.% is never truncated', TG_TABLE_SCHEMA, TG_TABLE_NAME USING ERRCODE = 'restrict_violation';
END
$$;

CREATE TRIGGER outbox_insert_only AFTER UPDATE OR DELETE ON common.outbox
    FOR EACH ROW EXECUTE FUNCTION common.keep_outbox();
CREATE TRIGGER outbox_no_truncate BEFORE TRUNCATE ON common.outbox
    FOR EACH STATEMENT EXECUTE FUNCTION common.refuse_truncate();

-- How a migration writes an event, as the common piece does from the code: the same row, published later by the relay.
CREATE FUNCTION common.append_event(p_event_id uuid, p_topic text, p_event_type text, p_schema_version smallint,
        p_organization_id uuid, p_event_key uuid, p_occurred_at timestamptz, p_traceparent text, p_message text)
    RETURNS void
    LANGUAGE sql AS $$
    INSERT INTO common.outbox (event_id, topic, event_type, schema_version, organization_id, event_key, occurred_at,
        traceparent, message)
    VALUES (p_event_id, p_topic, p_event_type, p_schema_version, p_organization_id, p_event_key, p_occurred_at,
        p_traceparent, p_message);
$$;

-- The relay's lanes. A relay locks a lane with FOR UPDATE SKIP LOCKED for as long as it publishes it, so no two relays
-- ever publish the same lane at once (ADR 74). Nothing else locks these rows, and no other table points at them.
CREATE TABLE common.outbox_lanes (
    lane            smallint    PRIMARY KEY,
    last_claimed_at timestamptz,
    CONSTRAINT outbox_lanes_range CHECK (lane BETWEEN 0 AND 7)
);

INSERT INTO common.outbox_lanes (lane) SELECT generate_series(0, 7);

-- The last position a relay sent of each lane, written and committed before it waits for Kafka, apart from the lane's
-- lock: an event at or below it that is still unpublished is being published again (a lost confirmation or a relay that
-- died), and is counted so.
CREATE TABLE common.outbox_sent (
    lane          smallint    PRIMARY KEY,
    last_position bigint      NOT NULL,
    sent_at       timestamptz NOT NULL,
    CONSTRAINT outbox_sent_range CHECK (lane BETWEEN 0 AND 7)
);

-- The inbox: which events each consumer has applied. A consumer inserts the row in the transaction of the event's
-- effect, so an event repeated finds it and does nothing (ADR 76). A projection rebuilt from the start forgets its own.
CREATE TABLE common.inbox (
    consumer     text        NOT NULL,
    event_id     uuid        NOT NULL,
    event_type   text        NOT NULL,
    processed_at timestamptz NOT NULL,
    CONSTRAINT inbox_pkey PRIMARY KEY (consumer, event_id),
    CONSTRAINT inbox_consumer_format CHECK (consumer ~ '^[a-z]+(-[a-z]+)*$')
);

-- How far behind each consumer is, per partition of each topic it reads, as the worker last measured it (ADR 85). The
-- API reads it from here, so that answering never waits for Kafka.
CREATE TABLE common.consumer_lag (
    consumer         text        NOT NULL,
    topic            text        NOT NULL,
    topic_partition  integer     NOT NULL,
    committed_offset bigint      NOT NULL,
    end_offset       bigint      NOT NULL,
    measured_at      timestamptz NOT NULL,
    CONSTRAINT consumer_lag_pkey PRIMARY KEY (consumer, topic, topic_partition),
    CONSTRAINT consumer_lag_offsets CHECK (committed_offset >= 0 AND end_offset >= 0)
);
