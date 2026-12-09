# 17. Demo data: people by SQL, everything with ledger rules through the API

[Español](../es/adr/0017-demo-data-through-the-api.md)

- Status: superseded by [ADR 20](0020-demo-data-loader-in-a-container.md); supersedes [ADR 12](0012-demo-data.md)
- Date: 2026-11-26

## Context

ADR 12 loaded the demo users, organizations and memberships with an idempotent SQL script, and
foresaw that data with ledger rules would go through the API. Organizations now have such rules: each
one gets its chart of accounts in the transaction that creates it, and wallets create ledger accounts.
An organization inserted by SQL would have no chart.

## Considered options

1. Keep inserting organizations by SQL and write their charts and wallets by SQL too.
2. Create everything through the API, users included.
3. Keep SQL for the people only, and create organizations, members and wallets through the API.

## Decision

Option 3. `deploy/local/demo-data.sql` inserts the four demo users with fixed identifiers and the
precomputed hash of the demo password, as before. `deploy/local/demo-data.sh` then signs in as the
demo owner and, through the panel's address, creates the two organizations, adds the members and
creates the wallets. Users stay in SQL because registering through the API would give each of them
an organization of their own. Every step is safe to repeat: organizations are found by name, and the
API's own conflicts (`already-a-member`, `wallet-already-exists`) mean the record exists already.

## Consequences

- Demo organizations and wallets obey exactly the rules every client obeys.
- `make demo` needs `curl` and `jq` next to Docker.
- Demo organizations created on a fresh database have random identifiers instead of fixed ones.
