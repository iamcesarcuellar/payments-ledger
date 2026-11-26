-- Idempotency keys of the API's writes. Shared by every module that accepts the Idempotency-Key header,
-- so the table belongs to the common platform module and lives in its schema. A key is written in the
-- transaction of the effect it protects, together with the response: only successful responses are
-- ever kept, and a request that fails leaves no key behind.

CREATE SCHEMA common;

CREATE TABLE common.idempotency_keys (
    -- Whose key it is: the active organization, or the user where a request has none.
    scope_kind      text        NOT NULL,
    scope_id        uuid        NOT NULL,
    idempotency_key text        NOT NULL,
    -- Method and route of the first request, for diagnosis; the comparison uses the fingerprint.
    operation       text        NOT NULL,
    -- SHA-256 of the caller, the method, the path and the body in canonical JSON.
    fingerprint     bytea       NOT NULL,
    -- The stored response; empty only inside the transaction that claimed the key.
    status_code     smallint,
    location        text,
    body            bytea,
    created_at      timestamptz NOT NULL,
    expires_at      timestamptz NOT NULL,
    CONSTRAINT idempotency_keys_pkey PRIMARY KEY (scope_kind, scope_id, idempotency_key),
    CONSTRAINT idempotency_keys_scope_kind_known CHECK (scope_kind IN ('organization', 'user')),
    CONSTRAINT idempotency_keys_key_format CHECK (idempotency_key ~ '^[A-Za-z0-9._:-]{8,128}$'),
    CONSTRAINT idempotency_keys_fingerprint_sha256 CHECK (octet_length(fingerprint) = 32),
    CONSTRAINT idempotency_keys_only_successes CHECK (status_code BETWEEN 200 AND 299),
    CONSTRAINT idempotency_keys_expire_after_creation CHECK (expires_at > created_at)
);

-- The worker deletes expired keys in batches, oldest first.
CREATE INDEX idempotency_keys_expiry_idx ON common.idempotency_keys (expires_at);
