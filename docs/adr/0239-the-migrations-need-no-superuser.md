# 239. The migrations need no superuser

[Español](../es/adr/0239-the-migrations-need-no-superuser.md)

- Status: accepted; amends [ADR 176](0176-each-service-connects-with-a-role-of-its-own.md)
- Date: 2026-12-06

## Context

The migration jobs log in as the database's administrator, which was a superuser wherever they had run. The
administrator of a managed database is not: it owns its database and creates roles, and PostgreSQL keeps the rest from
it. Tried on PostgreSQL 18.7 with such an administrator, the ledger's job stopped at its fortieth migration, the one that
creates the roles, with `permission denied to alter role`: that migration says every attribute of every role, and only a
superuser may say three of them (`NOSUPERUSER`, `NOREPLICATION`, `NOBYPASSRLS`), even to deny them. The migration has run
on every database there is, so its text cannot change.

## Considered options

1. Ask for a superuser: no managed database.
2. Edit the migration, and repair the history of every database that has run it.
3. A second version of that migration for managed databases: two histories that differ for ever.
4. The job runs the same text without those three attributes when its administrator is not a superuser, checks that the
   roles have none of them, and records the migration as anywhere else.

## Decision

Option 4. With an administrator that is not a superuser, and only until the owner of the schemas is prepared, the job
runs the migrations before that one, has Flyway record it without running it, with its own version and checksum, and
then, in one transaction, runs its text without the three attributes, hands the history to the owner and checks that no
role of the product has what the attributes deny. A role that was already there with more stops the job. If the job dies
in between, the owner is not prepared and the next job does it again.

## Consequences

- With a superuser nothing changes: the same statements, in the same order.
- The database that results is the same: a test migrates one with each kind of administrator and compares every
  migration's checksum, every object's owner and every role's rights (`ManagedDatabaseTest`).
- The administrator must own the database and be allowed to create roles, as a managed database's is.
