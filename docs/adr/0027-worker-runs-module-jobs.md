# 27. The worker runs the modules' background jobs and serves no API

[Español](../es/adr/0027-worker-runs-module-jobs.md)

- Status: superseded by [ADR 45](0045-worker-assembles-modules.md)
- Date: 2026-11-26

## Context

Folding balance deltas and deleting expired idempotency keys must run outside the API, in
`ledger-worker`. The jobs live in their modules, which bring the API's machinery with them on the
classpath (controllers, web security, JPA), and the worker must not expose any of it.

## Considered options

1. Run the jobs inside the API.
2. Move the jobs' code into the worker service.
3. Keep each job in its module, in a `jobs` package, switched on by a property that only the worker sets;
   the worker scans only those packages and leaves web security and JPA off.

## Decision

Option 3. A module's top-level package is its public API, `internal` its implementation, `web` its HTTP
adapters and `jobs` its background jobs, self-contained (they do not reach into `internal`). The ledger's
jobs configuration is active only with `ledger.balances.folding.enabled`; the purge of expired keys only
with `ledger.idempotency.purge.enabled`. The worker scans `common`, its own package and
`ledger.jobs`, enables scheduling, and excludes the Spring Security and JPA auto-configurations that the
modules' dependencies would otherwise switch on.

## Consequences

- The API never folds or purges, and the worker answers only its health endpoints.
- A job's SQL lives with the tables it touches, in the module that owns them.
- Each new job package is added to the worker's scan explicitly.
