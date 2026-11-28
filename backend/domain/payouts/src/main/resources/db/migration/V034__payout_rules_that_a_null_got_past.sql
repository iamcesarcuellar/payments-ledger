-- Rules of payouts that a NULL got past, a key that was missing, and what a payout's steps set, kept once set (ADR 134).
--
-- A CHECK passes when its expression is NULL:
-- 1. A rule of the form (state) = (a IS NOT NULL AND b IS NOT NULL) let a row outside that state carry one of the two:
--    an active destination with a deactivation instant, a closed batch with a bank file.
-- 2. uuid_extract_timestamp answers NULL for an identifier that is neither version 1 nor 7, so such a row passed with
--    any instant.
ALTER TABLE payouts.destinations
    DROP CONSTRAINT destinations_deactivated,
    ADD CONSTRAINT destinations_deactivated CHECK (
        (status = 'inactive') = (deactivated_at IS NOT NULL) AND (status = 'inactive') = (deactivated_by IS NOT NULL)
        AND (deactivated_at IS NULL OR deactivated_at >= created_at)),
    DROP CONSTRAINT destinations_created_at_is_id_time,
    ADD CONSTRAINT destinations_created_at_is_id_time CHECK (created_at IS NOT DISTINCT FROM uuid_extract_timestamp(id));

ALTER TABLE payouts.batches
    DROP CONSTRAINT batches_sent,
    ADD CONSTRAINT batches_sent CHECK ((status IN ('sent', 'answered')) = (sent_at IS NOT NULL)
        AND (status IN ('sent', 'answered')) = (bank_file_id IS NOT NULL)),
    DROP CONSTRAINT batches_closed_at_is_id_time,
    ADD CONSTRAINT batches_closed_at_is_id_time CHECK (closed_at IS NOT DISTINCT FROM uuid_extract_timestamp(id));

ALTER TABLE payouts.payouts
    DROP CONSTRAINT payouts_requested_at_is_id_time,
    ADD CONSTRAINT payouts_requested_at_is_id_time CHECK (requested_at IS NOT DISTINCT FROM uuid_extract_timestamp(id));

ALTER TABLE payouts.bank_files
    DROP CONSTRAINT bank_files_received_at_is_id_time,
    ADD CONSTRAINT bank_files_received_at_is_id_time CHECK (received_at IS NOT DISTINCT FROM uuid_extract_timestamp(id));

-- 3. An answer of the bank names the payout it is about, unless the ledger did not know it (outcome unknown); nothing
--    said that the payout it names exists.
-- The partial index bank_answers_payout_idx (V013) already serves the key.
ALTER TABLE payouts.bank_answers
    ADD CONSTRAINT bank_answers_payout_fk FOREIGN KEY (payout_id) REFERENCES payouts.payouts (id);

-- 4. A payout moves once from step to step (move_payout_once), but what a final step set could be written again while
--    the payout stayed in its state. Now each of those columns, once set, never changes.
CREATE FUNCTION payouts.keep_set_once() RETURNS trigger
    LANGUAGE plpgsql AS $$
DECLARE
    field text;
BEGIN
    FOREACH field IN ARRAY TG_ARGV LOOP
        IF to_jsonb(OLD) -> field <> 'null'::jsonb
                AND (to_jsonb(NEW) -> field) IS DISTINCT FROM (to_jsonb(OLD) -> field) THEN
            RAISE EXCEPTION 'in %.% % is set once and never changes', TG_TABLE_SCHEMA, TG_TABLE_NAME, field
                USING ERRCODE = 'restrict_violation';
        END IF;
    END LOOP;
    RETURN NULL;
END
$$;

CREATE TRIGGER payouts_set_once AFTER UPDATE ON payouts.payouts
    FOR EACH ROW EXECUTE FUNCTION payouts.keep_set_once('rejected_at', 'returned_at', 'cancelled_at', 'cancelled_by',
        'return_message_id');
