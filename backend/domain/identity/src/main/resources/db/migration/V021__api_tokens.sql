-- API tokens (ADR 101): credentials of an organization for a system that uses the API without a person's session. A
-- token carries a name, its scopes (permissions of the product, never one that only a person may hold, ADR 102) and an
-- optional expiry, and remembers who created it, when, and roughly when it was last used. It is revoked, never deleted.
--
-- The secret exists only in the answer that created the token and in the system that keeps it: the database keeps its
-- SHA-256 and the first characters, so that a list can tell tokens apart. Its identifier is a UUID version 8, laid out
-- like a version 7: what a token does is recorded in its name, and the version tells a token from a person (ADR 103).

CREATE TABLE identity.api_tokens (
    id            uuid        PRIMARY KEY,
    organization_id uuid      NOT NULL REFERENCES identity.organizations (id),
    name          text        NOT NULL,
    secret_prefix text        NOT NULL,
    secret_hash   bytea       NOT NULL,
    scopes        text[]      NOT NULL,
    created_by    uuid        NOT NULL REFERENCES identity.users (id),
    created_at    timestamptz NOT NULL,
    expires_at    timestamptz,
    last_used_at  timestamptz,
    revoked_at    timestamptz,
    revoked_by    uuid,
    CONSTRAINT api_tokens_id_is_v8 CHECK (uuid_extract_version(id) = 8),
    CONSTRAINT api_tokens_name_length CHECK (char_length(name) BETWEEN 1 AND 80 AND name = btrim(name)),
    CONSTRAINT api_tokens_prefix_format CHECK (secret_prefix ~ '^plt_[A-Za-z0-9_-]{8}$'),
    CONSTRAINT api_tokens_secret_hash_sha256 CHECK (octet_length(secret_hash) = 32),
    CONSTRAINT api_tokens_scopes_present CHECK (cardinality(scopes) BETWEEN 1 AND 64),
    CONSTRAINT api_tokens_scopes_format CHECK (array_to_string(scopes, ' ') ~ '^[a-z]+(\.[a-z]+)+( [a-z]+(\.[a-z]+)+)*$'),
    CONSTRAINT api_tokens_expire_after_creation CHECK (expires_at > created_at),
    CONSTRAINT api_tokens_used_after_creation CHECK (last_used_at >= created_at),
    CONSTRAINT api_tokens_revocation_complete CHECK ((revoked_at IS NULL) = (revoked_by IS NULL)),
    CONSTRAINT api_tokens_revoked_after_creation CHECK (revoked_at >= created_at)
);

-- A secret names one token; a request is resolved by its SHA-256 alone.
CREATE UNIQUE INDEX api_tokens_secret_hash_key ON identity.api_tokens (secret_hash);
CREATE INDEX api_tokens_organization_idx ON identity.api_tokens (organization_id, id);
CREATE INDEX api_tokens_creator_idx ON identity.api_tokens (organization_id, created_by) WHERE revoked_at IS NULL;
-- Two tokens of an organization that are not revoked never share a name.
CREATE UNIQUE INDEX api_tokens_live_name_key ON identity.api_tokens (organization_id, name) WHERE revoked_at IS NULL;

-- A token is never deleted; what was given at its creation never changes; its last use only moves forward; and it is
-- revoked once, for good. It runs after the row is written so that every column is compared as stored.
CREATE FUNCTION identity.keep_api_token() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'API token % is revoked, never deleted', OLD.id USING ERRCODE = 'restrict_violation';
    END IF;
    IF (to_jsonb(NEW) - ARRAY['last_used_at', 'revoked_at', 'revoked_by'])
            IS DISTINCT FROM (to_jsonb(OLD) - ARRAY['last_used_at', 'revoked_at', 'revoked_by']) THEN
        RAISE EXCEPTION 'in identity.api_tokens only the last use and the revocation change' USING ERRCODE = 'restrict_violation';
    END IF;
    IF NEW.last_used_at < OLD.last_used_at OR (OLD.last_used_at IS NOT NULL AND NEW.last_used_at IS NULL) THEN
        RAISE EXCEPTION 'the last use of API token % only moves forward', OLD.id USING ERRCODE = 'restrict_violation';
    END IF;
    IF OLD.revoked_at IS NOT NULL AND (NEW.revoked_at IS DISTINCT FROM OLD.revoked_at
            OR NEW.revoked_by IS DISTINCT FROM OLD.revoked_by) THEN
        RAISE EXCEPTION 'API token % is revoked once, for good', OLD.id USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE FUNCTION identity.refuse_truncate() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '%.% is never truncated', TG_TABLE_SCHEMA, TG_TABLE_NAME USING ERRCODE = 'restrict_violation';
END
$$;

CREATE TRIGGER api_tokens_keep AFTER UPDATE OR DELETE ON identity.api_tokens
    FOR EACH ROW EXECUTE FUNCTION identity.keep_api_token();
CREATE TRIGGER api_tokens_no_truncate BEFORE TRUNCATE ON identity.api_tokens
    FOR EACH STATEMENT EXECUTE FUNCTION identity.refuse_truncate();
