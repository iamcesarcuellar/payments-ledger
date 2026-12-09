# 32. The migration history stays in the public schema

[Español](../es/adr/0032-migration-history-in-public.md)

- Status: accepted; amended by [ADR 176](0176-each-service-connects-with-a-role-of-its-own.md)
- Date: 2026-11-26

## Context

Flyway keeps its history table in its default schema, and without configuration that schema is the
session's current one. The database user of the local stack is called `ledger`, and PostgreSQL's default
search path is `"$user", public`. The first migrations ran before any schema called `ledger` existed, so
the history landed in `public`; once migration V003 created the `ledger` schema, every new session's
current schema became `ledger`, and the API refused to start: Flyway found a non-empty schema without a
history table.

## Considered options

1. Tell Flyway which schema holds its history (`spring.flyway.default-schema: public`).
2. Pin every connection's search path to `public` in the JDBC URL (`currentSchema=public`).
3. Rename the database user so that it no longer matches a schema.

## Decision

Option 1, in the API's configuration, the only service that migrates. Every statement of the code names its
schema, so the session's search path decides nothing else.

## Consequences

- The API starts again on a database migrated by an earlier version, with no change to the database.
- Sessions still resolve unqualified names in `ledger` first; code keeps qualifying every name.
- Option 3 arrives with the separate, least-privilege roles per service, whose names should not match a
  schema.
