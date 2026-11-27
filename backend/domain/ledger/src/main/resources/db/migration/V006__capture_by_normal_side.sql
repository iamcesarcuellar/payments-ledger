-- A capture takes the captured amount out of the held account on the side that lowers its balance (ADR 33):
-- a debit when the account's balance grows on the credit side (a wallet, a liability), a credit when it grows
-- on the debit side (an asset that may not go negative). V005 required the capture's entry to debit the held
-- account, which, on an account whose balance grows on the debit side, adds to it instead. Only the check of a
-- capture changes; everything else the trigger guarantees stays as V005 wrote it.
CREATE OR REPLACE FUNCTION ledger.resolve_hold_once() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    resolution text[] := ARRAY['status', 'resolved_at', 'resolved_by', 'captured_amount', 'capture_entry_id'];
    capture    ledger.entries%ROWTYPE;
    taken_out  bigint;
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
        -- What the entry's lines on the held account take out of its balance: the side opposite to the
        -- account's normal side lowers it, the normal side raises it.
        SELECT coalesce(sum(CASE WHEN l.side = b.normal_side THEN -l.amount ELSE l.amount END), 0) INTO taken_out
            FROM ledger.entry_lines l
            JOIN ledger.balances b ON b.account_id = l.account_id
            WHERE l.entry_id = NEW.capture_entry_id AND l.account_id = NEW.account_id;
        IF capture.kind IS DISTINCT FROM 'hold_capture' OR capture.origin_id IS DISTINCT FROM NEW.id
                OR capture.organization_id IS DISTINCT FROM NEW.organization_id
                OR capture.recorded_at IS DISTINCT FROM NEW.resolved_at
                OR taken_out IS DISTINCT FROM NEW.captured_amount THEN
            RAISE EXCEPTION 'entry % does not record the capture of hold %', NEW.capture_entry_id, NEW.id
                USING ERRCODE = 'check_violation';
        END IF;
    END IF;
    RETURN NULL;
END
$$;
