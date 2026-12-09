# 12. Synthetic demo data loaded by an idempotent SQL script

[Español](../es/adr/0012-demo-data.md)

- Status: superseded by [ADR 17](0017-demo-data-through-the-api.md)
- Date: 2026-11-26

## Context

A local stack needs people and organizations to sign in with. Loading them must be repeatable
without duplicates, must not ship inside the services, and every piece of it must be visibly
synthetic.

## Considered options

1. A start-up hook in the API that creates the data when a flag is set.
2. Calls to the public API from a script.
3. A SQL script with fixed identifiers and `ON CONFLICT DO NOTHING`, run by `make demo`.

## Decision

Option 3: `deploy/local/demo-data.sql`, run through `psql` in the PostgreSQL container after the
API has applied its migrations. Users have a precomputed bcrypt hash of the demo password.
Data that must respect ledger invariants (entries, balances) will be created through the API
instead, so that the same rules apply to it as to everything else.

## Consequences

- `make demo` can run any number of times and never duplicates a row.
- The script depends on the schema and changes with it.
- The demo password is public by design; the panel says that the environment holds synthetic data.
