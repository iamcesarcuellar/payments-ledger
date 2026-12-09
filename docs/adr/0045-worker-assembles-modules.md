# 45. The worker assembles the modules whose entry points its jobs use

[Español](../es/adr/0045-worker-assembles-modules.md)

- Status: accepted; supersedes [ADR 27](0027-worker-runs-module-jobs.md)
- Date: 2026-11-26

## Context

ADR 27 kept the worker's jobs self-contained: each `jobs` package owned its SQL and never reached into `internal`.
The payments jobs cannot be: completing a payment whose confirmation was lost records an entry through `Ledger`,
resolving a return captures or releases a hold through `Holds`, and both read wallets through `WalletDirectory`. The
same rules must apply whether the API or the worker records the entry.

## Considered options

1. Copy the posting logic into the jobs.
2. Have the jobs call the API over HTTP.
3. Let the worker assemble the `internal` packages of the modules whose entry points its jobs use, never their `web`
   packages.

## Decision

Option 3. The worker scans `common`, its own package, `ledger.jobs`, `payments.jobs`, and the `internal` packages of
accounts, ledger and payments. Web security and JPA stay off, so nothing it assembles may need identity's JPA (the
payments module reads organization names through an optional `OrganizationNames`). Jobs may use their own module's
internal services. Each job is still switched on by a property only the worker sets
(`ledger.payments.jobs.enabled`).

## Consequences

- One code path records each kind of entry, from the API and from the worker alike.
- The worker carries more beans than it runs; none of them serves HTTP.
- A module that adds an internal bean needing identity's JPA would stop the worker at start, loudly.
