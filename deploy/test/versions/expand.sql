-- The migration of the rehearsal's good version (make test-versions, ADR 227, 233), numbered after the last migration of
-- the repository: it expands the schema with a column that the version before neither reads nor writes, as the rule of
-- the migrations asks. Nullable, with no default, so that no row is rewritten. Only the rehearsal's image carries it,
-- and a single case of the rehearsal takes it away again at its end.
ALTER TABLE ledger.entries ADD COLUMN rehearsal_note text;
