-- Rules of the tokens that a NULL got past (ADR 134).
--
-- A CHECK passes when its expression is NULL. uuid_extract_version answers NULL for an identifier of another variant,
-- so a token's identifier of any variant passed as a version 8; and array_to_string skips the NULL elements of an
-- array, so a scope list with a NULL in it passed the format.
ALTER TABLE identity.api_tokens
    DROP CONSTRAINT api_tokens_id_is_v8,
    ADD CONSTRAINT api_tokens_id_is_v8 CHECK (uuid_extract_version(id) IS NOT DISTINCT FROM 8),
    DROP CONSTRAINT api_tokens_scopes_format,
    ADD CONSTRAINT api_tokens_scopes_format CHECK (array_position(scopes, NULL::text) IS NULL
        AND array_to_string(scopes, ' ') ~ '^[a-z]+(\.[a-z]+)+( [a-z]+(\.[a-z]+)+)*$');
