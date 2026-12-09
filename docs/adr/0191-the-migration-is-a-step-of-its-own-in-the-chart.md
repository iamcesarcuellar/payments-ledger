# 191. The migration is a step of its own in the chart

[Español](../es/adr/0191-the-migration-is-a-step-of-its-own-in-the-chart.md)

- Status: accepted; amends [ADR 6](0006-plain-sql-migrations.md)
- Date: 2026-12-03

## Context

On the local stack, two jobs migrate the database before any service starts: the ledger's, from the API's image, and
the simulator's, from its own, after the ledger's, which creates the roles (ADR 176). They are the only containers that
take the administrator's password: they migrate as the owner of the schemas, set each service's role's password, and
seal again what a rotation of keys left under an old key (ADR 173, 174). The services connect with their own roles,
which own nothing. In a cluster the same order has to hold on every install and upgrade, and a failed migration must
keep the new version from starting.

## Considered options

1. Helm's hooks: the two jobs run before the release's other objects are applied, on install and on upgrade.
2. An init container in each service's pod.
3. A job outside the chart, run by whoever deploys before the chart.

## Decision

Option 1.

- **The jobs.** `migrate`, from the API's image, and, only with `simulator.enabled`, `simulator-migrate`, from the
  simulator's, as compose runs them: the same class, the same options of the JVM, the same settings. Hooks of
  `pre-install` and `pre-upgrade` with their weights: first the jobs' service account and network policy (which open
  only the DNS service and the database), then the ledger's job, then the simulator's. Helm waits for each job to end
  before the next, and applies the services only after the last.
- **Only they take the administrator's password**, and each service's role's password, to set it; the services take
  their own role's password only (ADR 192).
- **A failure stops the release.** A job does not try again by default (`migrations.backoffLimit: 0`; the schema
  allows up to six) and has a deadline (`migrations.activeDeadlineSeconds`, thirty minutes). If it fails or runs out of
  time, the install or the upgrade fails there: the new Deployments are not applied, so no new service starts, and on
  an upgrade the pods of the version before keep running. Flyway applies each migration in a transaction of its own
  (ADR 6): a failed one leaves the database as the migration before it left it.
- **What stays.** Each job stays after it ends, with its logs, until the next install or upgrade replaces it (`hook-
  delete-policy: before-hook-creation`).

An init container would migrate once per pod, in parallel, and would give every service's pod the administrator's
password. A job outside the chart could be forgotten, or run after the services.

## Consequences

- Helm waits for the hooks as long as its `--timeout` (five minutes by default): an install or upgrade whose
  migration may take longer is run with a timeout above `migrations.activeDeadlineSeconds`.
- `helm uninstall` leaves the last jobs, their service account and their network policy: hooks are not part of the
  release's objects. They are removed by their labels.
- A migration of a newer version has to leave a database that the version before can run on, if both are to run at
  once (ADR 190).
- Nothing of this has run in a cluster yet.
