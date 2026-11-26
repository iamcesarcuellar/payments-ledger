-- Identity: users, organizations, memberships with roles, and panel sessions.
-- Identifiers are UUID version 7, assigned by the application; the defaults cover manual inserts.

CREATE SCHEMA identity;

CREATE TABLE identity.users (
    id            uuid        PRIMARY KEY DEFAULT uuidv7(),
    email         text        NOT NULL,
    display_name  text        NOT NULL,
    password_hash text        NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT users_email_normalized CHECK (email = lower(btrim(email))),
    CONSTRAINT users_email_length CHECK (char_length(email) BETWEEN 3 AND 254),
    CONSTRAINT users_display_name_length CHECK (char_length(display_name) BETWEEN 1 AND 120)
);

CREATE UNIQUE INDEX users_email_key ON identity.users (email);

CREATE TABLE identity.organizations (
    id         uuid        PRIMARY KEY DEFAULT uuidv7(),
    name       text        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT organizations_name_length CHECK (char_length(name) BETWEEN 1 AND 120),
    CONSTRAINT organizations_name_trimmed CHECK (name = btrim(name))
);

CREATE TABLE identity.memberships (
    id              uuid        PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL REFERENCES identity.organizations (id),
    user_id         uuid        NOT NULL REFERENCES identity.users (id),
    role            text        NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT memberships_role_known CHECK (role IN ('owner', 'admin', 'operator', 'viewer')),
    CONSTRAINT memberships_member_once UNIQUE (organization_id, user_id)
);

CREATE INDEX memberships_user_idx ON identity.memberships (user_id);

-- Only the SHA-256 of a session token is kept; the token itself exists only in the browser cookie.
CREATE TABLE identity.sessions (
    id           uuid        PRIMARY KEY DEFAULT uuidv7(),
    token_hash   bytea       NOT NULL,
    user_id      uuid        NOT NULL REFERENCES identity.users (id),
    created_at   timestamptz NOT NULL DEFAULT now(),
    last_seen_at timestamptz NOT NULL,
    expires_at   timestamptz NOT NULL,
    revoked_at   timestamptz,
    CONSTRAINT sessions_token_hash_sha256 CHECK (octet_length(token_hash) = 32),
    CONSTRAINT sessions_expire_after_creation CHECK (expires_at > created_at)
);

CREATE UNIQUE INDEX sessions_token_hash_key ON identity.sessions (token_hash);
CREATE INDEX sessions_user_idx ON identity.sessions (user_id);
