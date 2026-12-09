# 152. PostgreSQL 19 waits until after the first version

[Español](../es/adr/0152-postgresql-19-waits-until-after-the-first-version.md)

- Status: accepted
- Date: 2026-12-02

## Context

The product runs on PostgreSQL 18, pinned in the compose file and in the images the tests use. PostgreSQL 19, a new
major version, came out while the product was being built. A major version does not read the data files of the one
before: moving to it means dumping and restoring, or an upgrade tool run against stopped data, on every database that
already exists, including each developer's.

## Considered options

1. Move to PostgreSQL 19 before the first version.
2. Stay on PostgreSQL 18, with its minor releases, until the first version is out, and plan the move after it.

## Decision

Option 2. Minor releases of PostgreSQL 18 are taken as they come, as any pinned image is updated. The move to 19 is
considered after version 1.0.0, with its own procedure for existing data.

## Consequences

- The first version ships on a major version with a known record and its security fixes.
- Features new in PostgreSQL 19 are not used.
- When the move happens, it needs a written procedure for existing databases and a run of every test against 19.
