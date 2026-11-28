-- The turnover limit of the accounts that take deltas (ADR 25, 132).
--
-- An account that may go negative is moved by deltas, never locked by the entries that move it (ADR 22, 44), and its
-- running totals only met balances_turnover_limit when the folder added the deltas up. Until now an entry could take
-- such an account past 2^53 - 1: the entry was accepted, and the folder then failed on that batch over and over, so no
-- balance of any account was folded any more.
--
-- 1. The database checks every delta when it arrives: the folded total of its side plus the delta and, once that
--    passes half the range, every delta still pending on that side as well. Past 2^53 - 1 the delta, and with it the
--    entry, is refused. The pending deltas are only added up past half the range, so that the busiest accounts do not
--    pay for it on every entry while far from the limit.
-- 2. Entries that raced each other at the limit, or that arrived while the folder was stopped, can still leave deltas
--    that do not fit. The folder then marks the account (folding_stopped_at), leaves its deltas pending, where reads
--    still add them up, and keeps folding every other account. A marked account takes no more entries.
ALTER TABLE ledger.balances
    ADD COLUMN folding_stopped_at timestamptz,
    ADD CONSTRAINT balances_folding_stopped CHECK (folding_stopped_at IS NULL OR balance_constraint = 'none');

CREATE INDEX balances_folding_stopped_idx ON ledger.balances (account_id) WHERE folding_stopped_at IS NOT NULL;

-- Balances are never deleted; only their running totals and what they hold change, and an account's folding is
-- stopped once, never resumed.
CREATE OR REPLACE FUNCTION ledger.keep_balance_identity() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'rows of %.% are never deleted', TG_TABLE_SCHEMA, TG_TABLE_NAME
            USING ERRCODE = 'restrict_violation';
    END IF;
    IF (to_jsonb(NEW) - ARRAY['debits', 'credits', 'held', 'updated_at', 'folding_stopped_at']) IS DISTINCT FROM
            (to_jsonb(OLD) - ARRAY['debits', 'credits', 'held', 'updated_at', 'folding_stopped_at']) THEN
        RAISE EXCEPTION 'in %.% only debits, credits, held, updated_at and folding_stopped_at may change',
            TG_TABLE_SCHEMA, TG_TABLE_NAME
            USING ERRCODE = 'restrict_violation';
    END IF;
    IF OLD.folding_stopped_at IS NOT NULL AND NEW.folding_stopped_at IS DISTINCT FROM OLD.folding_stopped_at THEN
        RAISE EXCEPTION 'in %.% the folding of an account is stopped once and never resumed',
            TG_TABLE_SCHEMA, TG_TABLE_NAME
            USING ERRCODE = 'restrict_violation';
    END IF;
    RETURN NULL;
END
$$;

CREATE FUNCTION ledger.check_delta_turnover() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    folded  bigint;
    stopped timestamptz;
    pending numeric;
BEGIN
    SELECT CASE WHEN NEW.side = 'debit' THEN b.debits ELSE b.credits END, b.folding_stopped_at INTO folded, stopped
    FROM ledger.balances b WHERE b.account_id = NEW.account_id;
    -- An account with no balance is the foreign keys' to refuse; half the range is far from the limit.
    IF folded IS NULL OR (stopped IS NULL AND folded + NEW.amount <= 4503599627370495) THEN
        RETURN NEW;
    END IF;
    IF stopped IS NULL THEN
        SELECT coalesce(sum(d.amount), 0) INTO pending FROM ledger.balance_deltas d
        WHERE d.account_id = NEW.account_id AND d.side = NEW.side;
    END IF;
    IF stopped IS NOT NULL OR folded + pending + NEW.amount > 9007199254740991 THEN
        RAISE EXCEPTION 'the % of account % would pass 2^53 - 1', NEW.side || 's', NEW.account_id
            USING ERRCODE = 'check_violation', CONSTRAINT = 'balance_deltas_turnover_limit',
                  DETAIL = NEW.account_id::text;
    END IF;
    RETURN NEW;
END
$$;

CREATE TRIGGER balance_deltas_turnover_limit BEFORE INSERT ON ledger.balance_deltas
    FOR EACH ROW EXECUTE FUNCTION ledger.check_delta_turnover();
