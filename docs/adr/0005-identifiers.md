# 5. Identifiers: UUID version 7, assigned by the application

[Español](../es/adr/0005-identifiers.md)

- Status: accepted; amended by [ADR 103](0103-the-actor-of-what-a-token-does.md) and [ADR 293](0293-identifiers-of-one-millisecond-keep-their-order.md)
- Date: 2026-11-26

## Context

Every resource needs an identifier that is safe to expose in the API, does not reveal how many
records exist, can be created before the row is written (for idempotency and events), and keeps
B-tree indexes compact under heavy inserts.

## Considered options

1. Database sequences (`bigint`).
2. Random UUIDs (version 4).
3. Time-ordered UUIDs (version 7, RFC 9562), generated in Java; PostgreSQL 18's `uuidv7()` as the
   column default for manual inserts.

## Decision

Option 3. `Ids.newId()` builds a version 7 UUID from the current millisecond and 74 random bits.
The API shows identifiers in their canonical lowercase form, without prefixes.

## Consequences

- Inserts land at the right edge of the index, like a sequence, with no coordination.
- Identifiers do not leak volumes and can be generated anywhere, including before a transaction.
- Creation time can be read back from an identifier; nothing secret may depend on it.
- 16 bytes per key instead of 8.
