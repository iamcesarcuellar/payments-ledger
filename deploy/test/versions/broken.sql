-- The migration of the rehearsal's version that cannot be applied (make test-versions VERSIONS_HALFWAY=migration, ADR
-- 233, 234): it alters a table that does not exist, so PostgreSQL refuses it and Flyway rolls it back. The change of
-- version ends there: the version before goes on serving, on the schema it had.
ALTER TABLE ledger.no_such_table ADD COLUMN rehearsal_note text;
