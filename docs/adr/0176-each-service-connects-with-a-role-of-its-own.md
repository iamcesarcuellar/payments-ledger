# 176. Each service connects with a role of its own, and the migrations run apart

[Español](../es/adr/0176-each-service-connects-with-a-role-of-its-own.md)

- Status: accepted; amends [ADR 6](0006-plain-sql-migrations.md), [ADR 32](0032-migration-history-in-public.md), [ADR 43](0043-simulator-state.md) and
  [ADR 143](0143-the-full-stack-under-test-is-a-compose-profile.md); amended by [ADR 239](0239-the-migrations-need-no-superuser.md)
- Date: 2026-12-02

## Context

Every service connected as the database's administrator, the role that owns every object and may do anything: switch
the triggers that keep the entries off, truncate a table, read the other side's schemas. The API ran the ledger's
migrations at its start and the simulator its own, so both needed that role. SQL slipped into any service, by a defect
the checks missed, would have had every power over the past.

## Considered options

1. Keep one role, and trust the code and its checks.
2. One role per service, with what its code needs, and the migrations run by a job of their own, as the owner of the
   schemas.
3. Row-level security as well, per organization (ADR 184).

## Decision

Option 2.

- **Roles.** `ledger_owner` owns every schema of the product and everything in it, and cannot log in. `ledger_api`,
  `ledger_worker` and `rail_simulator` log in, own nothing, may create nothing (no schema, no table, no temporary
  table, nothing in `public`), and are members of no role. Each gets, table by table, what its code reads and writes,
  and for updates column by column: the columns the tables' triggers let change, and nothing they keep. No role may
  delete what a trigger keeps, truncate, add triggers or references, or maintain a table. The simulator's role reaches
  only the simulator's schemas, and the ledger's roles none of them. The migration that creates the roles grants only in
  `common`; each module grants in its own schema, in a migration of its own right after it, so no module's SQL names
  another's schema (ADR 26).
- **One column for a lock.** PostgreSQL lets lock a row with `FOR UPDATE` only who may update a column of it: the
  folder of balance deltas locks the deltas it takes before deleting them, so both ledger roles hold `UPDATE` on
  `ledger.balance_deltas.created_at`, and the table's trigger still refuses every update.
- **Migration jobs.** Two one-off containers, from the API's and the simulator's images, run before their services:
  the ledger's first, which creates the roles, then the simulator's. Each logs in as the administrator and runs its
  migrations as the owner; on a database where the owner is not prepared yet, the ledger's runs up to the migration
  that creates it as the administrator (that migration passes every existing object to the owner) and the rest as the
  owner. The history of each set passes to the owner from the job, between the two, because Flyway holds it locked
  while a migration runs. Each job sets its services' passwords from its configuration, as SCRAM verifiers that the
  driver computes, and seals again what a rotation left under an old key (ADR 173). The services no longer migrate.
- **Who holds what.** Only the jobs hold the administrator's password; each service holds its own role's password.

## Consequences

- With its role, a service cannot switch a trigger off, change or delete what the triggers keep, truncate a table,
  become the owner or the administrator, end other sessions, read the server's files or run programs, even if SQL is
  slipped into it: a test tries each of these with each role and expects the refusal for want of the right.
- The tests' application connects as a role of the tests that is a member of the API's role and the worker's, so every
  test runs the product's code with the services' rights; what a test sets up or checks goes through the administrator.
- A new table or column must be granted in the migration that adds it, or the service that needs it fails at once: the
  tests show it on the first run.
- `make up`, the stack under test and the CI run the jobs before the services; a job that fails stops the services
  that depend on it.
- Roles belong to the whole server, so another database on it reuses them; whether the owner is prepared is asked of
  each database.
