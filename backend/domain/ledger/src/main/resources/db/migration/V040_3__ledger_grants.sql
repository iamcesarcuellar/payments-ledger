-- What the services may do in ledger (ADR 176): entries, balances, holds, seals and the movements' projection. The
-- entries, their lines and the seals are only ever inserted; a chain's head moves forward with each seal. The folder
-- locks the deltas it takes before deleting them, which PostgreSQL allows only to who may update a column of theirs: one
-- column is granted for that, and the trigger still refuses every update.
GRANT USAGE ON SCHEMA ledger TO ledger_api, ledger_worker;
GRANT SELECT, INSERT ON ledger.entries, ledger.entry_lines, ledger.seals, ledger.sealed_entries, ledger.seal_totals
    TO ledger_api, ledger_worker;
GRANT SELECT, INSERT, DELETE ON ledger.balance_deltas TO ledger_api, ledger_worker;
GRANT UPDATE (created_at) ON ledger.balance_deltas TO ledger_api, ledger_worker;
GRANT SELECT, INSERT ON ledger.balances TO ledger_api, ledger_worker;
GRANT UPDATE (debits, credits, held, updated_at, folding_stopped_at) ON ledger.balances TO ledger_api, ledger_worker;
GRANT SELECT, INSERT ON ledger.holds TO ledger_api, ledger_worker;
GRANT UPDATE (status, resolved_at, resolved_by, capture_entry_id, captured_amount) ON ledger.holds
    TO ledger_api, ledger_worker;
GRANT SELECT, INSERT, DELETE ON ledger.movements TO ledger_api, ledger_worker;
GRANT SELECT ON ledger.movements_projection TO ledger_api, ledger_worker;
GRANT UPDATE (status, generation, rebuild_started_at, rebuild_finished_at, rebuild_targets)
    ON ledger.movements_projection TO ledger_api, ledger_worker;
GRANT SELECT, INSERT ON ledger.seal_chains TO ledger_api, ledger_worker;
GRANT UPDATE (last_number, last_chain_sha256, last_sealed_at) ON ledger.seal_chains TO ledger_api, ledger_worker;
