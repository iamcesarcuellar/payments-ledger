-- Ledger: journal entries and the balances they produce. Amounts are bigint integers of each currency's
-- minor unit, never fractions (ADR 25). What the database can guarantee, it guarantees: an entry that
-- does not balance, has fewer than two lines or puts a line in another currency than its account's is
-- never committed, whatever the code above it does; entries and lines are never changed or removed;
-- and a balance that may not go negative never does.

CREATE SCHEMA ledger;

-- One row per posting account. The ledger keeps here what it must know about the account to post to it
-- (copied when the account is opened, and fixed for ever: type, currency, parent and constraint never
-- change) and the account's materialized balance as two running totals.
--   Accounts that may not go negative (wallets) are updated in the transaction of each entry, and the
--   check below refuses a negative result. Every other account (system accounts above all: the rail's
--   clearing account or fee income take part in almost every entry) is never updated by an entry: each
--   line leaves a delta in balance_deltas, the worker folds the deltas into these totals, and a read adds
--   the totals and the pending deltas in one statement, so it is exact whether or not the worker runs.
CREATE TABLE ledger.balances (
    account_id         uuid        PRIMARY KEY,
    organization_id    uuid        NOT NULL,
    currency           text        NOT NULL,
    account_origin     text        NOT NULL,
    parent_id          uuid        NOT NULL,
    normal_side        text        NOT NULL,
    balance_constraint text        NOT NULL,
    debits             bigint      NOT NULL DEFAULT 0,
    credits            bigint      NOT NULL DEFAULT 0,
    created_at         timestamptz NOT NULL,
    updated_at         timestamptz NOT NULL,
    -- The account exists, belongs to the organization and is a posting account in this currency.
    CONSTRAINT balances_account_fk FOREIGN KEY (organization_id, account_id, currency, account_origin)
        REFERENCES accounts.accounts (organization_id, id, currency, origin),
    CONSTRAINT balances_normal_side_known CHECK (normal_side IN ('debit', 'credit')),
    CONSTRAINT balances_constraint_known CHECK (balance_constraint IN ('none', 'non_negative')),
    -- Each running total stays within the integers a JSON number carries exactly (2^53 - 1).
    CONSTRAINT balances_turnover_limit CHECK (
        debits BETWEEN 0 AND 9007199254740991 AND credits BETWEEN 0 AND 9007199254740991),
    -- The balance on the normal side of an account that may not go negative is never below zero.
    CONSTRAINT balances_non_negative CHECK (balance_constraint <> 'non_negative'
        OR (CASE normal_side WHEN 'debit' THEN debits - credits ELSE credits - debits END) >= 0),
    -- Target of the lines' foreign key: a line's account, organization and currency match.
    CONSTRAINT balances_line_key UNIQUE (account_id, organization_id, currency)
);

CREATE INDEX balances_organization_idx ON ledger.balances (organization_id, parent_id);

-- A journal entry. Its identifier is a UUID version 7 whose timestamp is the instant it was recorded,
-- set by the server: that is its only date. Nothing in it is shared with other entries (no counter, no
-- sequence per organization), so entries of one organization never wait for each other because of it.
CREATE TABLE ledger.entries (
    id                uuid        PRIMARY KEY,
    organization_id   uuid        NOT NULL,
    kind              text        NOT NULL,
    description       text        NOT NULL,
    line_count        smallint    NOT NULL,
    recorded_at       timestamptz NOT NULL,
    recorded_by       uuid        NOT NULL,
    -- The operation the entry comes from (a payment, a payout, an adjustment), for the modules that
    -- record entries on behalf of an operation. Manual entries and reversals have none.
    origin_type       text,
    origin_id         uuid,
    reverses_entry_id uuid        REFERENCES ledger.entries (id),
    CONSTRAINT entries_kind_known CHECK (kind IN ('manual', 'reversal')),
    CONSTRAINT entries_description_length CHECK (
        char_length(description) BETWEEN 1 AND 200 AND description = btrim(description)),
    CONSTRAINT entries_line_count_range CHECK (line_count BETWEEN 2 AND 100),
    CONSTRAINT entries_recorded_at_is_id_time CHECK (recorded_at = uuid_extract_timestamp(id)),
    CONSTRAINT entries_origin_complete CHECK ((origin_type IS NULL) = (origin_id IS NULL)),
    CONSTRAINT entries_origin_type_format CHECK (origin_type ~ '^[a-z]+(_[a-z]+)*$'),
    CONSTRAINT entries_reversal_link CHECK ((kind = 'reversal') = (reverses_entry_id IS NOT NULL)),
    -- Target of the lines' foreign key, and the index of the newest-first list of an organization.
    CONSTRAINT entries_line_key UNIQUE (organization_id, id, line_count)
);

-- An entry is reversed at most once.
CREATE UNIQUE INDEX entries_reversed_once ON ledger.entries (reverses_entry_id) WHERE reverses_entry_id IS NOT NULL;
CREATE INDEX entries_kind_idx ON ledger.entries (organization_id, kind, id);

-- The lines of an entry, numbered 1 to line_count. The number is part of the key and may not exceed the
-- count declared by the entry, so once an entry has committed with all its lines no line can ever be
-- added to it.
CREATE TABLE ledger.entry_lines (
    entry_id        uuid     NOT NULL,
    line_no         smallint NOT NULL,
    organization_id uuid     NOT NULL,
    line_count      smallint NOT NULL,
    account_id      uuid     NOT NULL,
    currency        text     NOT NULL,
    side            text     NOT NULL,
    amount          bigint   NOT NULL,
    CONSTRAINT entry_lines_pkey PRIMARY KEY (entry_id, line_no),
    CONSTRAINT entry_lines_entry_fk FOREIGN KEY (organization_id, entry_id, line_count)
        REFERENCES ledger.entries (organization_id, id, line_count),
    CONSTRAINT entry_lines_number_in_range CHECK (line_no BETWEEN 1 AND line_count),
    -- A posting account of the entry's organization, and the line is in that account's currency.
    CONSTRAINT entry_lines_account_fk FOREIGN KEY (account_id, organization_id, currency)
        REFERENCES ledger.balances (account_id, organization_id, currency),
    CONSTRAINT entry_lines_side_known CHECK (side IN ('debit', 'credit')),
    CONSTRAINT entry_lines_amount_range CHECK (amount BETWEEN 1 AND 999999999999999)
);

CREATE INDEX entry_lines_account_idx ON ledger.entry_lines (account_id, entry_id);

-- Lines on accounts that are not updated in place, waiting to be folded into their balance. Entries
-- only ever insert here; the folding job deletes what it has added to a balance, in the same
-- transaction. Each delta copies its line, which must exist.
CREATE TABLE ledger.balance_deltas (
    entry_id   uuid        NOT NULL,
    line_no    smallint    NOT NULL,
    account_id uuid        NOT NULL,
    side       text        NOT NULL,
    amount     bigint      NOT NULL,
    created_at timestamptz NOT NULL,
    CONSTRAINT balance_deltas_pkey PRIMARY KEY (entry_id, line_no),
    CONSTRAINT balance_deltas_line_fk FOREIGN KEY (entry_id, line_no) REFERENCES ledger.entry_lines (entry_id, line_no),
    CONSTRAINT balance_deltas_side_known CHECK (side IN ('debit', 'credit')),
    CONSTRAINT balance_deltas_amount_range CHECK (amount BETWEEN 1 AND 999999999999999)
);

CREATE INDEX balance_deltas_account_idx ON ledger.balance_deltas (account_id);

-- Every entry is checked when its transaction commits: all its lines are there, it balances in each of
-- its currencies within the per-entry limit, and a reversal mirrors its original, which is no reversal.
CREATE FUNCTION ledger.check_entry() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    found_lines integer;
    unbalanced  text;
    original    ledger.entries%ROWTYPE;
    mirrored    integer;
BEGIN
    SELECT count(*) INTO found_lines FROM ledger.entry_lines WHERE entry_id = NEW.id;
    IF found_lines <> NEW.line_count THEN
        RAISE EXCEPTION 'entry % has % lines but declares %', NEW.id, found_lines, NEW.line_count
            USING ERRCODE = 'check_violation';
    END IF;
    SELECT currency INTO unbalanced FROM ledger.entry_lines WHERE entry_id = NEW.id
        GROUP BY currency
        HAVING sum(CASE side WHEN 'debit' THEN amount ELSE -amount END) <> 0
            OR sum(CASE side WHEN 'debit' THEN amount ELSE 0 END) > 999999999999999
        LIMIT 1;
    IF FOUND THEN
        RAISE EXCEPTION 'entry % does not balance in %, or exceeds the limit of an entry', NEW.id, unbalanced
            USING ERRCODE = 'check_violation';
    END IF;
    IF NEW.reverses_entry_id IS NOT NULL THEN
        SELECT * INTO original FROM ledger.entries WHERE id = NEW.reverses_entry_id;
        IF original.kind = 'reversal' OR original.organization_id <> NEW.organization_id
                OR original.line_count <> NEW.line_count THEN
            RAISE EXCEPTION 'entry % cannot reverse entry %', NEW.id, original.id USING ERRCODE = 'check_violation';
        END IF;
        SELECT count(*) INTO mirrored
            FROM ledger.entry_lines o
            JOIN ledger.entry_lines r ON r.entry_id = NEW.id AND r.line_no = o.line_no AND r.account_id = o.account_id
                AND r.currency = o.currency AND r.amount = o.amount AND r.side <> o.side
            WHERE o.entry_id = original.id;
        IF mirrored <> NEW.line_count THEN
            RAISE EXCEPTION 'entry % does not mirror the lines of entry %', NEW.id, original.id
                USING ERRCODE = 'check_violation';
        END IF;
    END IF;
    RETURN NULL;
END
$$;

CREATE CONSTRAINT TRIGGER entries_checked AFTER INSERT ON ledger.entries
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION ledger.check_entry();

-- Entries and lines are append-only: no UPDATE, no DELETE, no TRUNCATE.
CREATE FUNCTION ledger.refuse_change() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% on %.% refused: its rows never change', TG_OP, TG_TABLE_SCHEMA, TG_TABLE_NAME
        USING ERRCODE = 'restrict_violation';
END
$$;

CREATE FUNCTION ledger.refuse_truncate() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '%.% is never truncated', TG_TABLE_SCHEMA, TG_TABLE_NAME USING ERRCODE = 'restrict_violation';
END
$$;

-- Balances are never deleted, and only their running totals change. It runs after the row is written so
-- that every column is compared as stored.
CREATE FUNCTION ledger.keep_balance_identity() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'rows of %.% are never deleted', TG_TABLE_SCHEMA, TG_TABLE_NAME
            USING ERRCODE = 'restrict_violation';
    END IF;
    IF (to_jsonb(NEW) - ARRAY['debits', 'credits', 'updated_at']) IS DISTINCT FROM
            (to_jsonb(OLD) - ARRAY['debits', 'credits', 'updated_at']) THEN
        RAISE EXCEPTION 'in %.% only debits, credits and updated_at may change', TG_TABLE_SCHEMA, TG_TABLE_NAME
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER entries_append_only BEFORE UPDATE OR DELETE ON ledger.entries
    FOR EACH ROW EXECUTE FUNCTION ledger.refuse_change();
CREATE TRIGGER entry_lines_append_only BEFORE UPDATE OR DELETE ON ledger.entry_lines
    FOR EACH ROW EXECUTE FUNCTION ledger.refuse_change();
CREATE TRIGGER balance_deltas_insert_only BEFORE UPDATE ON ledger.balance_deltas
    FOR EACH ROW EXECUTE FUNCTION ledger.refuse_change();
CREATE TRIGGER balances_keep AFTER UPDATE OR DELETE ON ledger.balances
    FOR EACH ROW EXECUTE FUNCTION ledger.keep_balance_identity();

CREATE TRIGGER entries_no_truncate BEFORE TRUNCATE ON ledger.entries
    FOR EACH STATEMENT EXECUTE FUNCTION ledger.refuse_truncate();
CREATE TRIGGER entry_lines_no_truncate BEFORE TRUNCATE ON ledger.entry_lines
    FOR EACH STATEMENT EXECUTE FUNCTION ledger.refuse_truncate();
CREATE TRIGGER balance_deltas_no_truncate BEFORE TRUNCATE ON ledger.balance_deltas
    FOR EACH STATEMENT EXECUTE FUNCTION ledger.refuse_truncate();
CREATE TRIGGER balances_no_truncate BEFORE TRUNCATE ON ledger.balances
    FOR EACH STATEMENT EXECUTE FUNCTION ledger.refuse_truncate();

-- Posting accounts that exist before this migration get their balance row, at zero. Later accounts get
-- theirs in the transaction that opens them.
INSERT INTO ledger.balances (account_id, organization_id, currency, account_origin, parent_id, normal_side,
    balance_constraint, created_at, updated_at)
SELECT id, organization_id, currency, origin, parent_id, normal_side, balance_constraint, created_at, now()
FROM accounts.accounts WHERE kind = 'posting';
