-- An idempotency key is committed with its response, or not at all (ADR 24, 134).
--
-- A key is claimed with an empty response inside the transaction of its write, and the response is stored before that
-- transaction commits. Until now only the code made sure of it: a transaction that committed a claimed key without its
-- response would leave status 0 behind, which no replay can answer. The check runs when the transaction commits.
CREATE FUNCTION common.check_key_completed() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM common.idempotency_keys k
            WHERE k.scope_kind = NEW.scope_kind AND k.scope_id = NEW.scope_id
                AND k.idempotency_key = NEW.idempotency_key AND k.status_code IS NULL) THEN
        RAISE EXCEPTION 'idempotency key % was committed without its response', NEW.idempotency_key
            USING ERRCODE = 'check_violation', CONSTRAINT = 'idempotency_keys_completed';
    END IF;
    RETURN NULL;
END
$$;

CREATE CONSTRAINT TRIGGER idempotency_keys_completed AFTER INSERT OR UPDATE ON common.idempotency_keys
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION common.check_key_completed();
