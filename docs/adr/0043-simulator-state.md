# 43. The simulator keeps its state in a schema of its own in the stack's PostgreSQL

[Español](../es/adr/0043-simulator-state.md)

- Status: accepted; amended by [ADR 67](0067-the-simulated-bank.md), [ADR 69](0069-partial-returns-in-the-simulated-rail.md), [ADR 82](0082-webhook-test-receiver-in-the-simulator.md) and
  [ADR 176](0176-each-service-connects-with-a-role-of-its-own.md)
- Date: 2026-11-26

## Context

The simulator holds participants, the key directory, transfers, returns, positions and the fault switches, and
all of it must survive a restart of the stack. The stack gets no new container or base image, publishes no new
port, and the simulator must share no table with the ledger.

## Considered options

1. Memory only.
2. A database of its own in the same PostgreSQL, created at start.
3. A schema of its own (`rail`) in the stack's database, migrated by the simulator with its own history in it.

## Decision

Option 3. The simulator migrates the `rail` schema with Flyway (`classpath:db/rail`, history table inside `rail`),
independently of the ledger's migrations and numbering. Its code names only `rail.` tables, and the ledger's code
never names one. The database enforces what it can: a key active once in the whole directory; a transfer that
settles only before its deadline, by the database's clock in the statement that settles it; a rejection for time
only after the deadline; a transfer resolved once; a return written once, at most one settled per transfer and
never for more than it settled; positions never negative on either side.

## Consequences

- The simulator's state survives `make down` and `make up`, with the ledger's.
- The local database role reaches both schemas; separate least-privilege roles per service would keep each to its own.
- A separate database would isolate the two more strongly, at the cost of creating it outside the migrations.
