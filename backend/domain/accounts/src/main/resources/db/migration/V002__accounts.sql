-- Accounts: currencies, the chart of accounts of each organization, and wallets with their holders.
-- No amount lives here: amounts arrive with journal entries, as integers of each currency's minor unit.
-- What the database can guarantee, it guarantees: keys, checks, unique indexes and composite foreign
-- keys shape the chart, and a trigger keeps rows from being deleted and their identity from changing.

CREATE SCHEMA accounts;

-- Trigram indexes for searching holders by name or reference. Extensions live in the public schema.
CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE TABLE accounts.currencies (
    code        text        PRIMARY KEY,
    minor_units smallint    NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT currencies_code_iso4217 CHECK (code ~ '^[A-Z]{3}$'),
    CONSTRAINT currencies_minor_units_range CHECK (minor_units BETWEEN 0 AND 4)
);

INSERT INTO accounts.currencies (code, minor_units) VALUES ('COP', 2), ('USD', 2);

-- One row per organization: the version of the system catalogue its chart holds, and the counter
-- that numbers its wallet accounts. Creating a wallet increments the counter first, so the wallets
-- of one organization are created one after another and their codes never collide.
CREATE TABLE accounts.charts (
    organization_id    uuid        PRIMARY KEY REFERENCES identity.organizations (id),
    catalogue_version  integer     NOT NULL,
    last_wallet_number bigint      NOT NULL DEFAULT 0,
    created_at         timestamptz NOT NULL DEFAULT now(),
    updated_at         timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT charts_catalogue_version_not_negative CHECK (catalogue_version >= 0),
    CONSTRAINT charts_last_wallet_number_not_negative CHECK (last_wallet_number >= 0)
);

CREATE TABLE accounts.accounts (
    id                 uuid        PRIMARY KEY DEFAULT uuidv7(),
    organization_id    uuid        NOT NULL REFERENCES accounts.charts (organization_id),
    code               text        NOT NULL,
    name               text        NOT NULL,
    type               text        NOT NULL,
    -- The side on which the balance grows, derived from the type and never stored apart from it.
    normal_side        text        GENERATED ALWAYS AS (
                                       CASE WHEN type IN ('asset', 'expense') THEN 'debit' ELSE 'credit' END) STORED,
    kind               text        NOT NULL,
    currency           text        REFERENCES accounts.currencies (code),
    parent_id          uuid,
    balance_constraint text        NOT NULL DEFAULT 'none',
    origin             text        NOT NULL,
    purpose            text,
    status             text        NOT NULL DEFAULT 'active',
    created_at         timestamptz NOT NULL DEFAULT now(),
    updated_at         timestamptz NOT NULL DEFAULT now(),
    closed_at          timestamptz,
    -- What a group takes as children (wallet accounts or other accounts); nothing for posting accounts.
    accepts            text        GENERATED ALWAYS AS (
                                       CASE WHEN kind <> 'group' THEN NULL
                                            WHEN purpose IN ('customer_wallets', 'merchant_wallets') THEN 'wallet'
                                            ELSE 'account' END) STORED,
    -- What this account needs its parent to accept. Compared with "accepts" by accounts_parent_fk.
    fits               text        GENERATED ALWAYS AS (
                                       CASE WHEN parent_id IS NULL THEN NULL
                                            WHEN origin = 'wallet' THEN 'wallet'
                                            ELSE 'account' END) STORED,
    CONSTRAINT accounts_type_known CHECK (type IN ('asset', 'liability', 'equity', 'income', 'expense')),
    CONSTRAINT accounts_kind_known CHECK (kind IN ('group', 'posting')),
    CONSTRAINT accounts_balance_constraint_known CHECK (balance_constraint IN ('none', 'non_negative')),
    CONSTRAINT accounts_origin_known CHECK (origin IN ('system', 'custom', 'wallet')),
    CONSTRAINT accounts_status_known CHECK (status IN ('active', 'closed')),
    CONSTRAINT accounts_name_length CHECK (char_length(name) BETWEEN 1 AND 120 AND name = btrim(name)),
    -- Four digits, then optional segments: 1100, 5000.TRAVEL, 2100.0000001.
    CONSTRAINT accounts_code_format CHECK (char_length(code) <= 64 AND code ~ '^[1-9][0-9]{3}(\.[0-9A-Z]{1,12})*$'),
    CONSTRAINT accounts_purpose_format CHECK (purpose ~ '^[a-z]+(_[a-z]+)*$'),
    -- Posting accounts receive entries in exactly one currency; groups only gather other accounts.
    CONSTRAINT accounts_currency_on_posting_only CHECK ((kind = 'posting') = (currency IS NOT NULL)),
    CONSTRAINT accounts_balance_constraint_on_posting_only CHECK (kind = 'posting' OR balance_constraint = 'none'),
    -- System accounts: a purpose, a four-digit code reserved to them, always active. Only they are roots.
    CONSTRAINT accounts_purpose_on_system_only CHECK ((origin = 'system') = (purpose IS NOT NULL)),
    CONSTRAINT accounts_four_digit_codes_are_system CHECK ((origin = 'system') = (code ~ '^[1-9][0-9]{3}$')),
    CONSTRAINT accounts_system_always_active CHECK (origin <> 'system' OR status = 'active'),
    CONSTRAINT accounts_roots_are_system CHECK (parent_id IS NOT NULL OR origin = 'system'),
    -- Wallet accounts: posting liabilities whose balance may not go below zero.
    CONSTRAINT accounts_wallet_shape CHECK (
        origin <> 'wallet' OR (kind = 'posting' AND type = 'liability' AND balance_constraint = 'non_negative')),
    CONSTRAINT accounts_closed_at_matches_status CHECK ((status = 'closed') = (closed_at IS NOT NULL)),
    CONSTRAINT accounts_code_unique UNIQUE (organization_id, code),
    -- Targets of the composite foreign keys: a child's parent, and a wallet's account.
    CONSTRAINT accounts_parent_key UNIQUE (organization_id, id, type, accepts),
    CONSTRAINT accounts_wallet_key UNIQUE (organization_id, id, currency, origin)
);

-- A child belongs to its parent's organization, has its parent's type, and its parent is a group that
-- accepts it: wallet groups hold only wallet accounts, and wallet accounts live only in wallet groups.
ALTER TABLE accounts.accounts ADD CONSTRAINT accounts_parent_fk
    FOREIGN KEY (organization_id, parent_id, type, fits)
    REFERENCES accounts.accounts (organization_id, id, type, accepts);

-- Purpose and currency identify a system account inside its organization; groups have no currency.
CREATE UNIQUE INDEX accounts_purpose_key ON accounts.accounts (organization_id, purpose, currency)
    NULLS NOT DISTINCT WHERE purpose IS NOT NULL;
CREATE INDEX accounts_parent_idx ON accounts.accounts (parent_id);

-- A customer or a merchant of the organization, known by a reference from the organization's systems.
CREATE TABLE accounts.holders (
    id                 uuid        PRIMARY KEY DEFAULT uuidv7(),
    organization_id    uuid        NOT NULL REFERENCES accounts.charts (organization_id),
    kind               text        NOT NULL,
    name               text        NOT NULL,
    external_reference text        NOT NULL,
    created_at         timestamptz NOT NULL DEFAULT now(),
    updated_at         timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT holders_kind_known CHECK (kind IN ('customer', 'merchant')),
    CONSTRAINT holders_name_length CHECK (char_length(name) BETWEEN 1 AND 120 AND name = btrim(name)),
    CONSTRAINT holders_reference_length CHECK (
        char_length(external_reference) BETWEEN 1 AND 64 AND external_reference = btrim(external_reference)),
    CONSTRAINT holders_reference_unique UNIQUE (organization_id, external_reference),
    CONSTRAINT holders_wallet_key UNIQUE (organization_id, id)
);

CREATE INDEX holders_search_idx ON accounts.holders
    USING gin (name gin_trgm_ops, external_reference gin_trgm_ops);

-- A wallet joins a holder to the ledger account that holds their money in one currency. Its status is
-- the status of that account.
CREATE TABLE accounts.wallets (
    id              uuid        PRIMARY KEY DEFAULT uuidv7(),
    organization_id uuid        NOT NULL,
    holder_id       uuid        NOT NULL,
    currency        text        NOT NULL,
    account_id      uuid        NOT NULL,
    account_origin  text        GENERATED ALWAYS AS ('wallet') STORED,
    created_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT wallets_one_per_holder_and_currency UNIQUE (holder_id, currency),
    CONSTRAINT wallets_account_unique UNIQUE (account_id),
    CONSTRAINT wallets_holder_fk FOREIGN KEY (organization_id, holder_id)
        REFERENCES accounts.holders (organization_id, id),
    -- The account is a wallet account of the same organization and in the wallet's currency.
    CONSTRAINT wallets_account_fk FOREIGN KEY (organization_id, account_id, currency, account_origin)
        REFERENCES accounts.accounts (organization_id, id, currency, origin)
);

CREATE INDEX wallets_page_idx ON accounts.wallets (organization_id, id);

-- Rows are never deleted, and only the columns named as trigger arguments may change. It runs after
-- the row is written so that generated columns are computed on both sides of the comparison.
CREATE FUNCTION accounts.refuse_changes() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    mutable text[];
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'rows of %.% are never deleted', TG_TABLE_SCHEMA, TG_TABLE_NAME
            USING ERRCODE = 'restrict_violation';
    END IF;
    mutable := coalesce(TG_ARGV, '{}');
    IF (to_jsonb(NEW) - mutable) IS DISTINCT FROM (to_jsonb(OLD) - mutable) THEN
        RAISE EXCEPTION 'in %.% only these columns may change: %', TG_TABLE_SCHEMA, TG_TABLE_NAME,
            coalesce(nullif(array_to_string(mutable, ', '), ''), 'none')
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE FUNCTION accounts.refuse_truncate() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '%.% is never truncated', TG_TABLE_SCHEMA, TG_TABLE_NAME USING ERRCODE = 'restrict_violation';
END
$$;

CREATE TRIGGER charts_keep AFTER UPDATE OR DELETE ON accounts.charts
    FOR EACH ROW EXECUTE FUNCTION accounts.refuse_changes('catalogue_version', 'last_wallet_number', 'updated_at');
CREATE TRIGGER accounts_keep AFTER UPDATE OR DELETE ON accounts.accounts
    FOR EACH ROW EXECUTE FUNCTION accounts.refuse_changes('name', 'status', 'closed_at', 'updated_at');
CREATE TRIGGER holders_keep AFTER UPDATE OR DELETE ON accounts.holders
    FOR EACH ROW EXECUTE FUNCTION accounts.refuse_changes('name', 'updated_at');
CREATE TRIGGER wallets_keep AFTER UPDATE OR DELETE ON accounts.wallets
    FOR EACH ROW EXECUTE FUNCTION accounts.refuse_changes();

CREATE TRIGGER charts_no_truncate BEFORE TRUNCATE ON accounts.charts
    FOR EACH STATEMENT EXECUTE FUNCTION accounts.refuse_truncate();
CREATE TRIGGER accounts_no_truncate BEFORE TRUNCATE ON accounts.accounts
    FOR EACH STATEMENT EXECUTE FUNCTION accounts.refuse_truncate();
CREATE TRIGGER holders_no_truncate BEFORE TRUNCATE ON accounts.holders
    FOR EACH STATEMENT EXECUTE FUNCTION accounts.refuse_truncate();
CREATE TRIGGER wallets_no_truncate BEFORE TRUNCATE ON accounts.wallets
    FOR EACH STATEMENT EXECUTE FUNCTION accounts.refuse_truncate();

-- Organizations that exist before this migration get an empty chart at catalogue version 0. The API
-- adds every missing system account when it starts, the same way later catalogue versions arrive.
INSERT INTO accounts.charts (organization_id, catalogue_version, created_at, updated_at)
SELECT id, 0, created_at, now() FROM identity.organizations;
