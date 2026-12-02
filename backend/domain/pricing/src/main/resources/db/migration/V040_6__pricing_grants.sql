-- What the services may do in pricing (ADR 176): tariffs, taxes and withholdings are versions, only ever inserted; a
-- payment's charges are undone once.
GRANT USAGE ON SCHEMA pricing TO ledger_api, ledger_worker;
GRANT SELECT, INSERT ON pricing.fee_tariffs, pricing.payment_charge_lines, pricing.payment_charges,
    pricing.release_delays, pricing.vat_rates, pricing.withholding_agents, pricing.withholding_rule_versions,
    pricing.withholding_rules TO ledger_api, ledger_worker;
GRANT UPDATE (undone_at, undone_by) ON pricing.payment_charges TO ledger_api, ledger_worker;
