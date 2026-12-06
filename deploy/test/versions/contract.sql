-- The migration that breaks the rule (make test-versions with VERSIONS_BITE=migration, ADR 227, 233): it renames a
-- column that the version before writes with every entry, as a change that does not first expand would. The rehearsal
-- must then find that the version before stopped working on the new schema. The rehearsal renames it back at its end.
ALTER TABLE ledger.entries RENAME COLUMN description TO summary;
