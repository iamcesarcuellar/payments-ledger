-- Rules of the common schema that a NULL got past (ADR 134): uuid_extract_version and uuid_extract_timestamp answer NULL
-- for an identifier of another variant or version, and a CHECK passes when its expression is NULL.
ALTER TABLE common.outbox
    DROP CONSTRAINT outbox_event_id_is_v7,
    ADD CONSTRAINT outbox_event_id_is_v7 CHECK (uuid_extract_version(event_id) IS NOT DISTINCT FROM 7);

ALTER TABLE common.invariant_failures
    DROP CONSTRAINT invariant_failures_since_is_id_time,
    ADD CONSTRAINT invariant_failures_since_is_id_time
        CHECK (failing_since IS NOT DISTINCT FROM uuid_extract_timestamp(id));
