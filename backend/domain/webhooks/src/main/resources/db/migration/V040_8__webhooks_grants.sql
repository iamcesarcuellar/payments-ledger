-- What the services may do in webhooks (ADR 176): destinations, deliveries and their attempts.
GRANT USAGE ON SCHEMA webhooks TO ledger_api, ledger_worker;
GRANT SELECT, INSERT ON webhooks.attempts, webhooks.deliveries, webhooks.endpoints TO ledger_api, ledger_worker;
GRANT UPDATE (status, attempts, next_attempt_at, last_attempt_at, delivered_at, failed_at, resend_requested_at,
    resend_requested_by) ON webhooks.deliveries TO ledger_api, ledger_worker;
GRANT UPDATE (status, status_changed_at, status_changed_by, disabled_reason, consecutive_failures, secret,
    secret_rotated_at) ON webhooks.endpoints TO ledger_api, ledger_worker;
