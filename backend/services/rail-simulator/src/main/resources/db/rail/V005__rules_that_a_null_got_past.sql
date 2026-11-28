-- Rules of the simulated rail and bank that a NULL got past, and a direction that was not restricted.
--
-- A CHECK passes when its expression is NULL:
-- 1. A return's settlement with no original transaction passed settlements_return_shape (the comparison was NULL).
-- 2. A rule of the form (state) = (a IS NOT NULL AND b IS NOT NULL) let a row outside that state carry one of the two:
--    an external participant with a reference and no delivery address, a received batch with a processing date.
ALTER TABLE rail.settlements
    DROP CONSTRAINT settlements_return_shape,
    ADD CONSTRAINT settlements_return_shape CHECK (kind <> 'return' OR (direction = 'debit' AND return_id IS NOT NULL
        AND original_transaction_id IS NOT DISTINCT FROM transfer_id::text));

ALTER TABLE rail.participants
    DROP CONSTRAINT participants_delivery,
    ADD CONSTRAINT participants_delivery CHECK (
        (kind = 'ledger') = (delivery_url IS NOT NULL) AND (kind = 'ledger') = (reference IS NOT NULL));

ALTER TABLE bank.batches
    DROP CONSTRAINT batches_processed,
    ADD CONSTRAINT batches_processed CHECK (
        (status = 'processed') = (processed_on IS NOT NULL) AND (status = 'processed') = (processed_at IS NOT NULL)
        AND (processed_on IS NULL OR processed_on >= business_date));

-- 3. A line of a settlement file goes one way or the other.
ALTER TABLE rail.statement_lines
    ADD CONSTRAINT statement_lines_direction_known CHECK (direction IN ('credit', 'debit'));
