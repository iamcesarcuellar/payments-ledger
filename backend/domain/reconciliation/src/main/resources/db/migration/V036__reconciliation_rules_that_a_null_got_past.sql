-- Rules of the reconciliation that a NULL got past, and a file's photo kept once taken (ADR 134).
--
-- A CHECK passes when its expression is NULL:
-- 1. Resolutions: a rule of the form (pending) = (decided_at IS NULL AND decided_by IS NULL) let a decided resolution
--    lack one of the two, and then decided_by <> proposed_by was NULL: an approval with no one who approved it skipped
--    the two people. The same NULL got past the withdrawal by its proposer, the cancellation by the system and the
--    entry of an approval.
-- 2. Files: a file that was not rejected passed files_readable with any of its figures NULL (and a NULL sequence got
--    past files_sequence_once), and one that was not reconciled could carry part of a photo.
-- 3. Differences: an open difference could carry late_by_ms (closed_how is NULL while open), or a closing instant
--    without how it closed; and a difference could name half of a file's line, which differences_line_fk, a key of two
--    columns, does not check.
-- 4. uuid_extract_timestamp answers NULL for an identifier that is neither version 1 nor 7, so such a row passed with
--    any instant.
ALTER TABLE reconciliation.resolutions
    DROP CONSTRAINT resolutions_decided,
    ADD CONSTRAINT resolutions_decided CHECK (
        (status = 'pending') = (decided_at IS NULL) AND (status = 'pending') = (decided_by IS NULL)),
    DROP CONSTRAINT resolutions_two_people,
    ADD CONSTRAINT resolutions_two_people CHECK (
        status NOT IN ('approved', 'rejected') OR coalesce(decided_by <> proposed_by, false)),
    DROP CONSTRAINT resolutions_withdrawn_by_proposer,
    ADD CONSTRAINT resolutions_withdrawn_by_proposer CHECK (
        status <> 'withdrawn' OR decided_by IS NOT DISTINCT FROM proposed_by),
    DROP CONSTRAINT resolutions_cancelled_by_system,
    ADD CONSTRAINT resolutions_cancelled_by_system CHECK ((status = 'cancelled') = (cancel_reason IS NOT NULL)
        AND (status <> 'cancelled' OR decided_by IS NOT DISTINCT FROM '00000000-0000-0000-0000-000000000000'::uuid)),
    DROP CONSTRAINT resolutions_entry,
    ADD CONSTRAINT resolutions_entry CHECK (
        (status = 'approved') = (entry_id IS NOT NULL) AND (status = 'approved') = (entry_recorded_at IS NOT NULL)),
    DROP CONSTRAINT resolutions_proposed_at_is_id_time,
    ADD CONSTRAINT resolutions_proposed_at_is_id_time CHECK (proposed_at IS NOT DISTINCT FROM uuid_extract_timestamp(id));

ALTER TABLE reconciliation.files
    DROP CONSTRAINT files_readable,
    ADD CONSTRAINT files_readable CHECK (status = 'rejected' OR coalesce(sequence >= 1 AND settlement_date IS NOT NULL
        AND period_to > period_from AND currency = 'COP' AND line_count = credit_count + debit_count
        AND closing_balance = opening_balance + credit_sum - debit_sum, false)),
    DROP CONSTRAINT files_reconciled,
    ADD CONSTRAINT files_reconciled CHECK (
        num_nulls(reconciled_at, ledger_balance, in_transit, open_amount, unexplained, matched_lines, differences)
            = CASE WHEN status = 'reconciled' THEN 0 ELSE 7 END),
    DROP CONSTRAINT files_received_at_is_id_time,
    ADD CONSTRAINT files_received_at_is_id_time CHECK (received_at IS NOT DISTINCT FROM uuid_extract_timestamp(id));

ALTER TABLE reconciliation.differences
    DROP CONSTRAINT differences_late_by,
    ADD CONSTRAINT differences_late_by CHECK (
        coalesce(closed_how IN ('late', 'reversed'), false) = (late_by_ms IS NOT NULL) AND late_by_ms >= 0),
    DROP CONSTRAINT differences_closed,
    ADD CONSTRAINT differences_closed CHECK (
        (status = 'closed') = (closed_at IS NOT NULL) AND (status = 'closed') = (closed_how IS NOT NULL)),
    ADD CONSTRAINT differences_line_whole CHECK ((line_file_id IS NULL) = (line_no IS NULL)),
    DROP CONSTRAINT differences_opened_at_is_id_time,
    ADD CONSTRAINT differences_opened_at_is_id_time CHECK (opened_at IS NOT DISTINCT FROM uuid_extract_timestamp(id));

ALTER TABLE reconciliation.difference_events
    DROP CONSTRAINT difference_events_at_is_id_time,
    ADD CONSTRAINT difference_events_at_is_id_time CHECK (at IS NOT DISTINCT FROM uuid_extract_timestamp(id));

-- 5. A file moves once from step to step (move_file_once), but its photo could be written again once it was reconciled.
--    Now each column of the photo, once set, never changes.
CREATE FUNCTION reconciliation.keep_set_once() RETURNS trigger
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

CREATE TRIGGER files_set_once AFTER UPDATE ON reconciliation.files
    FOR EACH ROW EXECUTE FUNCTION reconciliation.keep_set_once('reconciled_at', 'ledger_balance', 'in_transit',
        'open_amount', 'unexplained', 'matched_lines', 'differences');
