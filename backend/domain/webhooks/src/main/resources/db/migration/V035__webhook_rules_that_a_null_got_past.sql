-- Rules of webhooks that a NULL got past (ADR 134): uuid_extract_timestamp answers NULL for an identifier that is
-- neither version 1 nor 7, and a CHECK passes when its expression is NULL, so such a row passed with any instant.
ALTER TABLE webhooks.endpoints
    DROP CONSTRAINT endpoints_created_at_is_id_time,
    ADD CONSTRAINT endpoints_created_at_is_id_time CHECK (created_at IS NOT DISTINCT FROM uuid_extract_timestamp(id));

ALTER TABLE webhooks.deliveries
    DROP CONSTRAINT deliveries_created_at_is_id_time,
    ADD CONSTRAINT deliveries_created_at_is_id_time CHECK (created_at IS NOT DISTINCT FROM uuid_extract_timestamp(id));
