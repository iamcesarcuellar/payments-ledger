-- What the services may do in payments (ADR 176): keys, incoming payments, returns and refunds, and the enrollment in
-- the rail.
GRANT USAGE ON SCHEMA payments TO ledger_api, ledger_worker;
GRANT SELECT, INSERT ON payments.incoming_payments, payments.payment_refunds, payments.payment_returns,
    payments.rail_participants, payments.wallet_keys TO ledger_api, ledger_worker;
GRANT UPDATE (status, reason, decided_at, settled_at, failed_at, returned_at, entry_id, release_hold_id, available_at)
    ON payments.incoming_payments TO ledger_api, ledger_worker;
GRANT UPDATE (status, rejection_reason, resolved_at, entry_id) ON payments.payment_refunds TO ledger_api, ledger_worker;
GRANT UPDATE (status, rejection_reason, resolved_at, entry_id, charges_entry_id) ON payments.payment_returns
    TO ledger_api, ledger_worker;
GRANT UPDATE (status, activated_at, cancel_requested_at, cancelled_by, cancelled_at, refused_at, refusal)
    ON payments.wallet_keys TO ledger_api, ledger_worker;
