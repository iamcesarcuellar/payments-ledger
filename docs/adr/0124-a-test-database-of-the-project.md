# 124. A test database of the project, not containers started by the tests

[Español](../es/adr/0124-a-test-database-of-the-project.md)

- Status: accepted
- Date: 2026-11-28

## Context

The tests need PostgreSQL 18 with every migration, and the machine that runs them also keeps the development database,
whose data must never be touched. Starting containers from inside the tests needs the Docker socket inside a container.

## Considered options

1. Containers started by the tests through a library that drives Docker.
2. A test database declared in `compose.yaml`, behind its own profile, started fresh by `make` for every run.

## Decision

Option 2. The `test` profile adds `test-database` (the project's pinned PostgreSQL image, data in memory, deleted with
its container at the end of each run) and `tests` (the pinned JDK image that runs Maven, with the dependencies in a
volume of the project). Both live on a network of their own, separate from the development stack's; no port is
published; neither restarts; each has a memory limit, and the JVMs are sized to them. The Docker socket is never mounted.

A guard runs before the first test and refuses to go on unless the database is named `ledger_test` and its server says
`ledger.environment = test`. Every connection of the tests names itself `payments-ledger-tests`, so a look at the
development database's connections shows that none came from them.

## Consequences

- The development database cannot be reached from the tests: another network, another name, another setting, and the
  guard stops the run before anything is written.
- Every run starts from an empty database: the migrations are applied from the first one each time.
- What it costs: the tests run only through `make` (or the same compose services), and the profile's two containers
  must stay within the machine's memory with the development stack stopped or running.
- Data in memory bound what one run may keep: the soak run keeps many more rows than the normal one, so it gives the
  test database a larger memory limit and more room for its data (`make test-soak`).
