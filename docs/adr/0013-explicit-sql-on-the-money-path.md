# 13. Explicit SQL on the money path, Spring Data JPA for administrative data

[Español](../es/adr/0013-explicit-sql-on-the-money-path.md)

- Status: accepted
- Date: 2026-11-26

## Context

Accounts, balances, holds and journal entries will be read and locked by thousands of concurrent
operations. Correctness there depends on knowing exactly which statements run, in which order, with
which locks, and on constraints that only the database can enforce. Identity data (users,
organizations, memberships) is low-volume and benefits from the convenience of an object mapper.

## Considered options

1. Spring Data JPA everywhere, with pessimistic locks and native queries where needed.
2. jOOQ, generating typed SQL from the schema.
3. Plain SQL through Spring's `JdbcClient` on the money path, and Spring Data JPA for administrative
   modules.

## Decision

Option 3. The accounts module, the first on the money path, and every module after it that moves or
holds money (ledger, payments, payouts, pricing, reconciliation) write their SQL by hand with
`JdbcClient`: short transactions, explicit `FOR UPDATE` and `FOR SHARE` locks taken in a fixed order
(a parent before its child), and nothing loaded or flushed behind the code's back. Identity keeps
JPA. Both share one `DataSource` and one transaction manager, so a JPA write and a JDBC write can
commit together; JPA flushes before other modules write in the same transaction.

## Consequences

- Each statement is reviewable as the SQL PostgreSQL runs, and appears as such in the JDBC spans.
- Row mapping is written by hand; a column added to a table needs its mapper updated.
- No code generation step and no extra dependency: `JdbcClient` comes with Spring Framework.
- Where JPA code publishes something that a SQL module reacts to in the same transaction, JPA must
  flush first (see ADR 16).
