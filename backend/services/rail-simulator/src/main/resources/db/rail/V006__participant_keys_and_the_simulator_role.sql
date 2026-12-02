-- The simulator's own role and each participant's own key (ADR 174, 176).
--
-- The simulator connects as rail_simulator, created by the ledger's migrations with the other roles: it reads and writes
-- its own schemas only, table by table and, for updates, column by column, and nothing of the ledger's. This migration
-- and every later one run as the owner of the schemas, as the migration job does.
--
-- Each participant enrolled by a ledger now brings the key it and the rail sign their messages with; it is kept here,
-- sealed by the simulator with a key of its own configuration (ADR 173). The participants enrolled before keep the key
-- derived from the old signing root: the migration that follows seals it here, once.
ALTER TABLE rail.participants ADD COLUMN signing_key text;

GRANT USAGE ON SCHEMA rail, bank, receiver TO rail_simulator;
GRANT USAGE ON SEQUENCE rail.participant_numbers TO rail_simulator;

GRANT SELECT ON rail.participants, rail.directory_keys, rail.transfers, rail.returns, rail.positions, rail.faults,
    rail.settlement_day, rail.settlements, rail.statements, rail.statement_lines, rail.statement_requests,
    rail.statement_differences, rail.mailbox, rail.mailbox_faults, rail.settlement_closes,
    bank.calendar, bank.day_closes, bank.destination_banks, bank.accounts, bank.deposits, bank.files, bank.batches,
    bank.transactions, bank.faults, receiver.receivers, receiver.received TO rail_simulator;

GRANT INSERT ON rail.participants, rail.directory_keys, rail.transfers, rail.returns, rail.positions, rail.settlements,
    rail.statements, rail.statement_lines, rail.statement_requests, rail.statement_differences, rail.mailbox,
    rail.settlement_closes, bank.accounts, bank.batches, bank.day_closes, bank.deposits, bank.files, bank.transactions,
    receiver.receivers, receiver.received TO rail_simulator;

GRANT UPDATE (status, cancelled_at) ON rail.directory_keys TO rail_simulator;
GRANT UPDATE (status, reason, creditor_answer, answered_at, delivered_at, notified_at, resolved_at) ON rail.transfers
    TO rail_simulator;
GRANT UPDATE (received, sent, updated_at) ON rail.positions TO rail_simulator;
GRANT UPDATE (mode, seconds, copies, updated_at) ON rail.faults TO rail_simulator;
GRANT UPDATE (settlement_date, closes, updated_at) ON rail.settlement_day TO rail_simulator;
GRANT UPDATE (omitted, phantom, altered, duplicate, late, requested_at) ON rail.statement_requests TO rail_simulator;
GRANT DELETE ON rail.statement_requests TO rail_simulator;
GRANT UPDATE (mode, updated_at) ON rail.mailbox_faults TO rail_simulator;
GRANT UPDATE (business_date, closes, updated_at) ON bank.calendar TO rail_simulator;
GRANT UPDATE (balance, last_sequence, updated_at) ON bank.accounts TO rail_simulator;
GRANT UPDATE (sequence, published_at) ON bank.files TO rail_simulator;
GRANT UPDATE (status, processed_on, processed_at) ON bank.batches TO rail_simulator;
GRANT UPDATE (status, reason, decided_on, return_due_on, return_reason, returned_on) ON bank.transactions
    TO rail_simulator;
GRANT UPDATE (mode, updated_at) ON bank.faults TO rail_simulator;
GRANT UPDATE (secret, secret_updated_at, fail_next, slow_next, slow_seconds) ON receiver.receivers TO rail_simulator;
