# 128. The inventory of guarantees, and one test for each

[Español](../es/adr/0128-the-inventory-of-guarantees.md)

- Status: accepted
- Date: 2026-11-28

## Context

The database keeps hundreds of rules: checks, unique keys, foreign keys and triggers, written over many migrations. A
rule that no test breaks can be lost in a later migration without anyone noticing.

## Considered options

1. A hand-written list of rules to test.
2. The list read from the migrated test database itself, and a test that fails when a rule has no test.

## Decision

Option 2. The inventory reads every constraint and every trigger of the project's schemas from the catalogue. Each one
is a guarantee with an identifier (`schema.table.name`), and each has at least one case that breaks it, inside a
transaction that is rolled back, and checks that the refusal came from that rule (its constraint, or its trigger's
function) and from no other. Where an edge is meaningful (a limit, a state that is allowed), a case also shows that the
database accepts it. The inventory test fails for a guarantee without a case and for a case whose guarantee no longer
exists.

NOT NULL columns, primary keys and simple foreign keys are tested by table instead of one case each: for every table, a
row with each NOT NULL column emptied, its primary key repeated, and each simple foreign key pointing nowhere, built from
a row the scenario left there. A few keys that this generic way cannot reach on its own have their case written out.

`make guarantees-doc` writes docs/guarantees.md from the inventory: every guarantee, by schema and table, with its kind.

## Consequences

- A new rule cannot be added without a case: the inventory test names it.
- Guarantee tests show that the database refuses every violation that was tried.
- Rules that only the services keep are listed apart, each with its reason (ADR 134).
