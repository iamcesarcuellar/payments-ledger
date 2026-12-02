-- What the services may do in reconciliation (ADR 176): files, their lines, differences and their resolutions.
GRANT USAGE ON SCHEMA reconciliation TO ledger_api, ledger_worker;
GRANT SELECT, INSERT ON reconciliation.difference_events, reconciliation.difference_ledger_lines,
    reconciliation.differences, reconciliation.element_file_lines, reconciliation.element_lines,
    reconciliation.file_lines, reconciliation.files, reconciliation.ledger_lines, reconciliation.participants,
    reconciliation.receipts, reconciliation.resolutions TO ledger_api, ledger_worker;
GRANT UPDATE (status, closed_at, closed_how, late_by_ms) ON reconciliation.differences TO ledger_api, ledger_worker;
GRANT UPDATE (status, rejection_reason, validated_at, reconciled_at, ledger_balance, in_transit, open_amount,
    unexplained, matched_lines, differences) ON reconciliation.files TO ledger_api, ledger_worker;
GRANT UPDATE (last_sequence, polled_at, updated_at) ON reconciliation.participants TO ledger_api, ledger_worker;
GRANT UPDATE (status, decided_by, decided_at, decision_note, cancel_reason, entry_id, entry_recorded_at)
    ON reconciliation.resolutions TO ledger_api, ledger_worker;
