-- Failed sign-ins and registrations counted per account and per origin (ADR 155, 156), and invitations to an
-- organization, which take the place of adding a registered user directly (ADR 156).

-- One row per account or origin that failed to sign in, or per origin that registered: how many times, when last, and
-- until when it waits. The key is the SHA-256 of the normalized e-mail address or of the address the request came from;
-- neither is kept as it is. Rows change as attempts come and are deleted once forgotten.
CREATE TABLE identity.attempts (
    kind       text        NOT NULL,
    key_hash   bytea       NOT NULL,
    attempts   integer     NOT NULL,
    last_at    timestamptz NOT NULL,
    wait_until timestamptz NOT NULL,
    CONSTRAINT attempts_kind_known CHECK (kind IN ('sign-in-account', 'sign-in-origin', 'registration-origin')),
    CONSTRAINT attempts_key_hash_sha256 CHECK (octet_length(key_hash) = 32),
    CONSTRAINT attempts_counted CHECK (attempts >= 1),
    PRIMARY KEY (kind, key_hash)
);

-- An invitation to an organization, made by e-mail address whether or not anyone registered with it. It becomes a
-- membership the first time the person with that address, signed in, reaches the organization or lists their own; it
-- may be cancelled before. An accepted or cancelled invitation stays as a record.
CREATE TABLE identity.invitations (
    id              uuid        PRIMARY KEY,
    organization_id uuid        NOT NULL REFERENCES identity.organizations (id),
    email           text        NOT NULL,
    role            text        NOT NULL,
    invited_by      uuid        NOT NULL REFERENCES identity.users (id),
    invited_at      timestamptz NOT NULL,
    accepted_by     uuid        REFERENCES identity.users (id),
    accepted_at     timestamptz,
    cancelled_at    timestamptz,
    CONSTRAINT invitations_email_normalized CHECK (email = lower(btrim(email))),
    CONSTRAINT invitations_email_length CHECK (char_length(email) BETWEEN 3 AND 254),
    CONSTRAINT invitations_role_known CHECK (role IN ('owner', 'admin', 'operator', 'viewer')),
    CONSTRAINT invitations_accepted_together CHECK ((accepted_by IS NULL) = (accepted_at IS NULL)),
    CONSTRAINT invitations_ends_once CHECK (accepted_at IS NULL OR cancelled_at IS NULL)
);

CREATE UNIQUE INDEX invitations_one_open ON identity.invitations (organization_id, email)
    WHERE accepted_at IS NULL AND cancelled_at IS NULL;
CREATE INDEX invitations_open_by_email ON identity.invitations (email)
    WHERE accepted_at IS NULL AND cancelled_at IS NULL;
