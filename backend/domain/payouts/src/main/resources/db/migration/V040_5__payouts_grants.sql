-- What the services may do in payouts (ADR 176): destinations, payouts, batches and the bank's files.
GRANT USAGE ON SCHEMA payouts TO ledger_api, ledger_worker;
GRANT SELECT, INSERT ON payouts.bank_answers, payouts.bank_cursors, payouts.bank_files, payouts.batch_counters,
    payouts.batches, payouts.destinations, payouts.payouts, payouts.waiting_returns TO ledger_api, ledger_worker;
GRANT UPDATE (last_sequence, polled_at, updated_at) ON payouts.bank_cursors TO ledger_api, ledger_worker;
GRANT UPDATE (status, applied_at) ON payouts.bank_files TO ledger_api, ledger_worker;
GRANT UPDATE (last_number, updated_at) ON payouts.batch_counters TO ledger_api, ledger_worker;
GRANT UPDATE (status, send_attempts, last_attempt_at, last_error, bank_file_id, sent_at, status_queried_at,
    status_queries, answered_at) ON payouts.batches TO ledger_api, ledger_worker;
GRANT UPDATE (status, deactivated_at, deactivated_by) ON payouts.destinations TO ledger_api, ledger_worker;
GRANT UPDATE (status, reason, credited_to, batch_id, batch_position, batched_at, sent_at, paid_at, rejected_at,
    returned_at, cancelled_at, cancelled_by, answer_message_id, return_message_id, cancellation_entry_id,
    settlement_entry_id, rejection_entry_id, return_entry_id) ON payouts.payouts TO ledger_api, ledger_worker;
GRANT UPDATE (applied_at) ON payouts.waiting_returns TO ledger_api, ledger_worker;
