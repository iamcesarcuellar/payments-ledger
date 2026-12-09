# 227. Every migration leaves the version before working, and a check requires it

[Español](../es/adr/0227-every-migration-leaves-the-version-before-working.md)

- Status: accepted; amends [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md)
- Date: 2026-12-05

## Context

A change of version runs the new version's migration jobs first, while the version before goes on serving; the
version before then serves beside the new one on the new schema until the switch, about six minutes with the
operating windows, and again if the change is undone ([ADR 225](0225-versions-change-blue-green-not-by-percentages.md),
[ADR 234](0234-the-commands-of-the-changes-of-version.md)). Nothing checked that a migration kept the version before
working: on the local cluster an update with a migration that adds a column passed, but one that renamed a column
would have broken the serving version until the switch.

## Considered options

1. A rule written down, with no check.
2. Read each migration for statements that drop or rename: a list of statements is never complete, and a migration
   that changes a constraint or a function's behaviour breaks the old code without either.
3. Run the version before's own tests against the new schema.

## Decision

Every migration leaves the version before working: a schema is first expanded (a column, a table, an index added, a
constraint the old code meets), and contracted only in a later version, once no running version uses what goes.

`make test-previous` (`deploy/test/previous.sh`) checks it. When no file of the migrations changed since the version
before, nothing runs. Otherwise a test database is created, this version's migration jobs bring it to this version's
schema (`ThisVersionSchemaTest`, tagged `previous` and excluded from every other run), and the version before's own
smoke tests run on it with its own code, taken from git: its answers of the API for every operation that moves money,
the chart of accounts, holds, pricing, payments, payouts, webhooks, reconciliation, tokens and reports. Its own
migrations find a history ahead of them and leave it as it is (Flyway's future migrations are ignored).

The version before is `origin/main` on a branch, and on main the commit main was at before the push
(`github.event.before`): the version that served until this change. The CI's job Contracts runs it at every change.

## Consequences

- Tried twice by hand: a migration that adds a column let the version before pass its 141 smoke tests; one that
  renamed `ledger.entries.description` failed 89 of them, and the command said why.
- A version that contracts the schema has to come after one that stopped using what it removes; the check refuses the
  contraction otherwise.
- The check proves the version before's tests pass, not that every future migration is compatible: what those tests do
  not reach is not checked.
- A constraint added to a table that holds many rows is checked against all of them under a lock that stops the
  version before's writes on that table while the migration runs. On such a table the rule asks for two steps: the
  constraint added `NOT VALID`, which checks only the rows written from then on, and `VALIDATE CONSTRAINT` in a
  migration of its own, which reads the table under a lock that lets writes go on. The tables of a local stack are
  small, and no migration of this product has needed it yet; the check does not see a lock's length.
- The rehearsal of the changes of version checks it once more on the cluster, with the version before serving the
  entrance on the new schema under load ([ADR 233](0233-the-rehearsals-fault-and-its-checks.md)).
