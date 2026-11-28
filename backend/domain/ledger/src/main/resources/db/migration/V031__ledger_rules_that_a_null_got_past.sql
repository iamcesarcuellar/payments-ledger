-- Rules of the ledger that a NULL got past, and one the comments stated and nothing kept (ADR 134).
--
-- A CHECK passes when its expression is NULL:
-- 1. A seal numbered above 1 that named no previous seal passed seals_follow_previous, and seals_previous_fk, a key of
--    several columns, is not checked when one of them is NULL: the chain was not kept for it.
-- 2. uuid_extract_timestamp answers NULL for an identifier that is neither version 1 nor 7, so an entry or a hold with
--    such an identifier passed with any instant.
ALTER TABLE ledger.seals
    DROP CONSTRAINT seals_follow_previous,
    ADD CONSTRAINT seals_follow_previous CHECK (
        (number = 1 AND previous_number IS NULL AND previous_sha256 IS NULL)
        OR (number > 1 AND previous_number IS NOT NULL AND previous_sha256 IS NOT NULL
            AND previous_number = number - 1 AND octet_length(previous_sha256) = 32));

ALTER TABLE ledger.entries
    DROP CONSTRAINT entries_recorded_at_is_id_time,
    ADD CONSTRAINT entries_recorded_at_is_id_time CHECK (recorded_at IS NOT DISTINCT FROM uuid_extract_timestamp(id)),
    -- 3. Manual entries and reversals come from no operation: they name no origin.
    ADD CONSTRAINT entries_manual_without_origin CHECK (
        kind NOT IN ('manual', 'reversal') OR (origin_type IS NULL AND origin_id IS NULL));

ALTER TABLE ledger.holds
    DROP CONSTRAINT holds_created_at_is_id_time,
    ADD CONSTRAINT holds_created_at_is_id_time CHECK (created_at IS NOT DISTINCT FROM uuid_extract_timestamp(id));
