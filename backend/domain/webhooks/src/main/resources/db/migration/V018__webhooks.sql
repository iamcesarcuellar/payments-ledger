-- Webhooks (ADR 81): an organization's destinations, the deliveries of events to them and every attempt of each
-- delivery. The worker's consumer creates one delivery per event and destination, once however often the event arrives;
-- a job sends each one outside any transaction, signed with the destination's secret, and retries it with a growing
-- wait up to a number of attempts. Delivery is at least once and in no particular order.

CREATE SCHEMA webhooks;

-- A destination: where an organization's events go, which types it takes, and its state. Its secret signs every
-- delivery; it is shown once, when it is created or rotated, and replaced at once by a rotation. A destination that
-- reaches the property's number of failed deliveries in a row is disabled by the system, which says so.
CREATE TABLE webhooks.endpoints (
    id                   uuid        NOT NULL,
    organization_id      uuid        NOT NULL,
    url                  text        NOT NULL,
    description          text        NOT NULL,
    event_types          text[]      NOT NULL,
    status               text        NOT NULL,
    disabled_reason      text,
    status_changed_at    timestamptz NOT NULL,
    status_changed_by    uuid        NOT NULL,
    secret               text        NOT NULL,
    secret_rotated_at    timestamptz NOT NULL,
    consecutive_failures integer     NOT NULL DEFAULT 0,
    created_at           timestamptz NOT NULL,
    created_by           uuid        NOT NULL,
    CONSTRAINT endpoints_pkey PRIMARY KEY (id),
    -- Target of the deliveries' foreign key: a delivery's destination is of its organization.
    CONSTRAINT endpoints_organization_key UNIQUE (organization_id, id),
    CONSTRAINT endpoints_status_known CHECK (status IN ('active', 'paused', 'disabled')),
    CONSTRAINT endpoints_disabled_reason CHECK (
        (status = 'disabled') = (disabled_reason IS NOT NULL)
        AND disabled_reason IN ('by_member', 'consecutive_failures')),
    CONSTRAINT endpoints_url_format CHECK (url ~ '^https?://[^\s/?#]+[^\s]*$' AND char_length(url) <= 2000),
    CONSTRAINT endpoints_description_length CHECK (
        char_length(description) BETWEEN 1 AND 200 AND description = btrim(description)),
    CONSTRAINT endpoints_event_types_count CHECK (cardinality(event_types) BETWEEN 1 AND 50),
    CONSTRAINT endpoints_secret_length CHECK (char_length(secret) >= 32),
    CONSTRAINT endpoints_failures_range CHECK (consecutive_failures >= 0),
    CONSTRAINT endpoints_created_at_is_id_time CHECK (created_at = uuid_extract_timestamp(id))
);

CREATE INDEX endpoints_organization_idx ON webhooks.endpoints (organization_id, id);

-- A delivery: one event to one destination, once (endpoint and event are unique together). Pending while it waits for
-- its next attempt (next_attempt_at); delivered when a destination answered 2xx; failed when its attempts ran out, the
-- destination was disabled, or a resend by hand failed. message is the event as it was published.
CREATE TABLE webhooks.deliveries (
    id                  uuid        NOT NULL,
    organization_id     uuid        NOT NULL,
    endpoint_id         uuid        NOT NULL,
    event_id            uuid        NOT NULL,
    event_type          text        NOT NULL,
    event_occurred_at   timestamptz NOT NULL,
    message             text        NOT NULL,
    traceparent         text,
    status              text        NOT NULL,
    attempts            integer     NOT NULL DEFAULT 0,
    next_attempt_at     timestamptz,
    last_attempt_at     timestamptz,
    delivered_at        timestamptz,
    failed_at           timestamptz,
    resend_requested_at timestamptz,
    resend_requested_by uuid,
    created_at          timestamptz NOT NULL,
    CONSTRAINT deliveries_pkey PRIMARY KEY (id),
    CONSTRAINT deliveries_endpoint_fk FOREIGN KEY (organization_id, endpoint_id)
        REFERENCES webhooks.endpoints (organization_id, id),
    CONSTRAINT deliveries_once UNIQUE (endpoint_id, event_id),
    CONSTRAINT deliveries_status_known CHECK (status IN ('pending', 'delivered', 'failed')),
    CONSTRAINT deliveries_pending_scheduled CHECK ((status = 'pending') = (next_attempt_at IS NOT NULL)),
    CONSTRAINT deliveries_delivered_at CHECK (status <> 'delivered' OR delivered_at IS NOT NULL),
    CONSTRAINT deliveries_failed_at CHECK (status <> 'failed' OR failed_at IS NOT NULL),
    CONSTRAINT deliveries_resend_complete CHECK ((resend_requested_at IS NULL) = (resend_requested_by IS NULL)),
    CONSTRAINT deliveries_attempts_range CHECK (attempts >= 0),
    CONSTRAINT deliveries_created_at_is_id_time CHECK (created_at = uuid_extract_timestamp(id))
);

-- The sender's search for deliveries whose next attempt is due, and a destination's deliveries, newest first.
CREATE INDEX deliveries_due_idx ON webhooks.deliveries (next_attempt_at) WHERE status = 'pending';
CREATE INDEX deliveries_endpoint_idx ON webhooks.deliveries (endpoint_id, id);

-- Every attempt of a delivery, numbered from 1, written once after it ends and never changed: when it started, how
-- long it took, the HTTP status the destination answered (none for a timeout or a failed connection) and its outcome.
CREATE TABLE webhooks.attempts (
    delivery_id uuid        NOT NULL,
    number      integer     NOT NULL,
    started_at  timestamptz NOT NULL,
    duration_ms integer     NOT NULL,
    status_code integer,
    outcome     text        NOT NULL,
    error       text,
    manual      boolean     NOT NULL,
    CONSTRAINT attempts_pkey PRIMARY KEY (delivery_id, number),
    CONSTRAINT attempts_delivery_fk FOREIGN KEY (delivery_id) REFERENCES webhooks.deliveries (id),
    CONSTRAINT attempts_number_range CHECK (number >= 1),
    CONSTRAINT attempts_duration_range CHECK (duration_ms >= 0),
    CONSTRAINT attempts_status_range CHECK (status_code BETWEEN 100 AND 599),
    CONSTRAINT attempts_outcome_known CHECK (outcome IN ('delivered', 'http_error', 'timeout', 'connection_error')),
    CONSTRAINT attempts_status_where_answered CHECK ((status_code IS NOT NULL) = (outcome IN ('delivered', 'http_error')))
);

CREATE FUNCTION webhooks.refuse_change() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% on %.% refused: its rows never change', TG_OP, TG_TABLE_SCHEMA, TG_TABLE_NAME
        USING ERRCODE = 'restrict_violation';
END
$$;

CREATE TRIGGER attempts_append_only BEFORE UPDATE OR DELETE ON webhooks.attempts
    FOR EACH ROW EXECUTE FUNCTION webhooks.refuse_change();
