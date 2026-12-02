-- What the services may do in accounts (ADR 176): charts, accounts, wallets and holders.
GRANT USAGE ON SCHEMA accounts TO ledger_api, ledger_worker;
GRANT SELECT, INSERT ON accounts.accounts, accounts.charts, accounts.holders, accounts.wallets
    TO ledger_api, ledger_worker;
GRANT SELECT ON accounts.currencies TO ledger_api, ledger_worker;
GRANT UPDATE (name, status, closed_at, updated_at) ON accounts.accounts TO ledger_api, ledger_worker;
GRANT UPDATE (catalogue_version, last_wallet_number, updated_at) ON accounts.charts TO ledger_api, ledger_worker;
GRANT UPDATE (document_type, document_number, updated_at) ON accounts.holders TO ledger_api, ledger_worker;
