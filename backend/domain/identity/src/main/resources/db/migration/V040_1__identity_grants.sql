-- What the services may do in identity (ADR 176): people, organizations, sessions and tokens, written by the API alone
-- (with JPA for the administrative tables, whose updates name every column). The worker only purges old sessions and
-- old counts of sign-ins.
GRANT USAGE ON SCHEMA identity TO ledger_api, ledger_worker;
GRANT SELECT, INSERT, UPDATE ON identity.organizations, identity.users TO ledger_api;
GRANT SELECT, INSERT, UPDATE, DELETE ON identity.memberships, identity.sessions TO ledger_api;
GRANT SELECT, INSERT, UPDATE ON identity.invitations TO ledger_api;
GRANT SELECT, INSERT ON identity.api_tokens TO ledger_api;
GRANT UPDATE (last_used_at, revoked_at, revoked_by) ON identity.api_tokens TO ledger_api;
GRANT SELECT, INSERT, DELETE ON identity.attempts TO ledger_api;
GRANT UPDATE (attempts, last_at, wait_until) ON identity.attempts TO ledger_api;
GRANT SELECT, DELETE ON identity.sessions, identity.attempts TO ledger_worker;
