-- Holds: money set aside on an account that may not go negative, until it is captured by an entry,
-- released, or expires. A hold is not an entry and never changes the balance; it changes what is
-- available, the balance minus what is held. What the database can guarantee, it guarantees: a hold
-- exists only on a posting account that may not go negative, in that account's currency; no such account
-- ever has less than nothing available; a hold is born active, is resolved once and never otherwise
-- changes; and a capture and the entry that records it name each other.

-- What each balance holds, next to its running totals, moved in the transaction of each hold. Only
-- accounts that may not go negative hold anything, and the check that kept their balance from going
-- negative now keeps their available balance from it: an entry that would spend held money is refused
-- exactly like an overdraft.
ALTER TABLE ledger.balances ADD COLUMN held bigint NOT NULL DEFAULT 0;

ALTER TABLE ledger.balances DROP CONSTRAINT balances_non_negative;

ALTER TABLE ledger.balances
    ADD CONSTRAINT balances_held_range CHECK (held BETWEEN 0 AND 9007199254740991),
    ADD CONSTRAINT balances_held_where_constrained CHECK (balance_constraint = 'non_negative' OR held = 0),
    -- The balance on the normal side, minus what is held, of an account that may not go negative is never
    -- below zero. With held never below zero, a zero balance holds nothing, so closing at zero still works.
    ADD CONSTRAINT balances_available_non_negative CHECK (balance_constraint <> 'non_negative'
        OR (CASE normal_side WHEN 'debit' THEN debits - credits ELSE credits - debits END) - held >= 0),
    -- Target of the holds' foreign key: a hold's account, organization, currency and constraint match.
    ADD CONSTRAINT balances_hold_key UNIQUE (account_id, organization_id, currency, balance_constraint);

-- Balances are never deleted, and only their running totals and what they hold change.
CREATE OR REPLACE FUNCTION ledger.keep_balance_identity() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'rows of %.% are never deleted', TG_TABLE_SCHEMA, TG_TABLE_NAME
            USING ERRCODE = 'restrict_violation';
    END IF;
    IF (to_jsonb(NEW) - ARRAY['debits', 'credits', 'held', 'updated_at']) IS DISTINCT FROM
            (to_jsonb(OLD) - ARRAY['debits', 'credits', 'held', 'updated_at']) THEN
        RAISE EXCEPTION 'in %.% only debits, credits, held and updated_at may change', TG_TABLE_SCHEMA, TG_TABLE_NAME
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

-- A capture is recorded as an entry of its own kind, whose origin is the hold it captures; no other entry
-- comes from a hold.
ALTER TABLE ledger.entries DROP CONSTRAINT entries_kind_known;

ALTER TABLE ledger.entries
    ADD CONSTRAINT entries_kind_known CHECK (kind IN ('manual', 'reversal', 'hold_capture')),
    ADD CONSTRAINT entries_hold_capture_origin CHECK ((kind = 'hold_capture') = (origin_type IS NOT DISTINCT FROM 'hold'));

-- A hold. Its identifier is a UUID version 7 whose timestamp is the instant it was placed, set by the
-- server. It lives from 1 minute to 30 days (720 hours, so that no time zone stretches a day). While it is
-- active its whole amount counts in its balance's held; once resolved it never counts again:
--   captured: an entry moved captured_amount (all of it or less) out of the account, and the rest was
--             released at that instant, which comes before the expiry;
--   released: someone released all of it;
--   expired:  its expiry came and the worker returned all of it, at or after that instant.
CREATE TABLE ledger.holds (
    id                 uuid        PRIMARY KEY,
    organization_id    uuid        NOT NULL,
    account_id         uuid        NOT NULL,
    currency           text        NOT NULL,
    -- Always non_negative: with the foreign key below, only an account that may not go negative takes holds.
    balance_constraint text        GENERATED ALWAYS AS ('non_negative') STORED,
    amount             bigint      NOT NULL,
    description        text        NOT NULL,
    status             text        NOT NULL,
    created_at         timestamptz NOT NULL,
    created_by         uuid        NOT NULL,
    expires_at         timestamptz NOT NULL,
    -- The operation the hold comes from (a payment, a payout, a release schedule), as entries have it.
    origin_type        text,
    origin_id          uuid,
    resolved_at        timestamptz,
    resolved_by        uuid,
    captured_amount    bigint,
    capture_entry_id   uuid        REFERENCES ledger.entries (id),
    CONSTRAINT holds_account_fk FOREIGN KEY (account_id, organization_id, currency, balance_constraint)
        REFERENCES ledger.balances (account_id, organization_id, currency, balance_constraint),
    CONSTRAINT holds_status_known CHECK (status IN ('active', 'captured', 'released', 'expired')),
    CONSTRAINT holds_amount_range CHECK (amount BETWEEN 1 AND 999999999999999),
    CONSTRAINT holds_description_length CHECK (
        char_length(description) BETWEEN 1 AND 200 AND description = btrim(description)),
    CONSTRAINT holds_created_at_is_id_time CHECK (created_at = uuid_extract_timestamp(id)),
    CONSTRAINT holds_expiry_range CHECK (
        expires_at BETWEEN created_at + interval '1 minute' AND created_at + interval '720 hours'),
    CONSTRAINT holds_origin_complete CHECK ((origin_type IS NULL) = (origin_id IS NULL)),
    CONSTRAINT holds_origin_type_format CHECK (origin_type ~ '^[a-z]+(_[a-z]+)*$'),
    -- Only a resolved hold has a resolution instant, never before the hold was placed.
    CONSTRAINT holds_resolution_time CHECK ((status = 'active') = (resolved_at IS NULL) AND resolved_at >= created_at),
    -- Captures and releases are done by someone; expiries by the worker.
    CONSTRAINT holds_resolver CHECK ((status IN ('captured', 'released')) = (resolved_by IS NOT NULL)),
    CONSTRAINT holds_capture_complete CHECK (
        (status = 'captured') = (captured_amount IS NOT NULL) AND (status = 'captured') = (capture_entry_id IS NOT NULL)),
    CONSTRAINT holds_captured_amount_range CHECK (captured_amount BETWEEN 1 AND amount),
    -- A hold is captured only before it expires, and expires only once its expiry has come.
    CONSTRAINT holds_resolved_in_time CHECK (
        (status <> 'captured' OR resolved_at < expires_at) AND (status <> 'expired' OR resolved_at >= expires_at))
);

-- An entry captures at most one hold.
CREATE UNIQUE INDEX holds_capture_entry_unique ON ledger.holds (capture_entry_id) WHERE capture_entry_id IS NOT NULL;
-- The newest-first list of an organization, of an account, and of a status.
CREATE INDEX holds_organization_idx ON ledger.holds (organization_id, id);
CREATE INDEX holds_account_idx ON ledger.holds (account_id, id);
CREATE INDEX holds_status_idx ON ledger.holds (organization_id, status, id);
-- The worker's search for active holds whose expiry has come, oldest expiry first.
CREATE INDEX holds_expiry_idx ON ledger.holds (expires_at) WHERE status = 'active';

-- A hold is born active and is never deleted. Once, an active hold becomes captured, released or expired,
-- and only its resolution columns change with it. A captured hold names the entry that captured it: an
-- entry of kind hold_capture that comes from this hold, recorded at the instant of the capture, whose
-- lines take exactly the captured amount out of the held account. It runs after the row is written so
-- that every column, the generated one included, is compared as stored.
CREATE FUNCTION ledger.resolve_hold_once() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    resolution text[] := ARRAY['status', 'resolved_at', 'resolved_by', 'captured_amount', 'capture_entry_id'];
    capture    ledger.entries%ROWTYPE;
    debited    bigint;
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'rows of %.% are never deleted', TG_TABLE_SCHEMA, TG_TABLE_NAME
            USING ERRCODE = 'restrict_violation';
    END IF;
    IF TG_OP = 'INSERT' THEN
        IF NEW.status <> 'active' THEN
            RAISE EXCEPTION 'hold % is placed as %, but every hold is born active', NEW.id, NEW.status
                USING ERRCODE = 'check_violation';
        END IF;
        RETURN NULL;
    END IF;
    IF OLD.status <> 'active' OR NEW.status = 'active' THEN
        RAISE EXCEPTION 'hold % is % and cannot become %', OLD.id, OLD.status, NEW.status
            USING ERRCODE = 'restrict_violation';
    END IF;
    IF (to_jsonb(NEW) - resolution) IS DISTINCT FROM (to_jsonb(OLD) - resolution) THEN
        RAISE EXCEPTION 'in %.% only the resolution of a hold may change', TG_TABLE_SCHEMA, TG_TABLE_NAME
            USING ERRCODE = 'restrict_violation';
    END IF;
    IF NEW.status = 'captured' THEN
        SELECT * INTO capture FROM ledger.entries WHERE id = NEW.capture_entry_id;
        SELECT coalesce(sum(CASE side WHEN 'debit' THEN amount ELSE -amount END), 0) INTO debited
            FROM ledger.entry_lines WHERE entry_id = NEW.capture_entry_id AND account_id = NEW.account_id;
        IF capture.kind IS DISTINCT FROM 'hold_capture' OR capture.origin_id IS DISTINCT FROM NEW.id
                OR capture.organization_id IS DISTINCT FROM NEW.organization_id
                OR capture.recorded_at IS DISTINCT FROM NEW.resolved_at
                OR debited IS DISTINCT FROM NEW.captured_amount THEN
            RAISE EXCEPTION 'entry % does not record the capture of hold %', NEW.capture_entry_id, NEW.id
                USING ERRCODE = 'check_violation';
        END IF;
    END IF;
    RETURN NULL;
END
$$;

CREATE TRIGGER holds_resolved_once AFTER INSERT OR UPDATE OR DELETE ON ledger.holds
    FOR EACH ROW EXECUTE FUNCTION ledger.resolve_hold_once();
CREATE TRIGGER holds_no_truncate BEFORE TRUNCATE ON ledger.holds
    FOR EACH STATEMENT EXECUTE FUNCTION ledger.refuse_truncate();

-- Every entry is checked when its transaction commits, as before, and a capture also needs its hold:
-- an entry of kind hold_capture exists only together with the hold it captured, which names it.
CREATE OR REPLACE FUNCTION ledger.check_entry() RETURNS trigger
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
    IF NEW.kind = 'hold_capture' AND NOT EXISTS (
            SELECT 1 FROM ledger.holds WHERE id = NEW.origin_id AND capture_entry_id = NEW.id) THEN
        RAISE EXCEPTION 'entry % records the capture of no hold', NEW.id USING ERRCODE = 'check_violation';
    END IF;
    RETURN NULL;
END
$$;
