# 21. Journal entries: balanced, numbered lines that the database checks and never lets change

[Español](../es/adr/0021-journal-entry-model.md)

- Status: accepted; amended by [ADR 57](0057-operations-resolve-their-own-holds-and-entries.md)
- Date: 2026-11-26

## Context

Every movement of money becomes a journal entry. An entry that does not balance, has a single line,
puts a line in another currency than its account's, or changes after the fact must not be possible,
not even through a bug in the code above the database. Payments, payouts, fees and reconciliation will
record entries from their own transactions, and nothing in recording one may serialize a whole
organization.

## Considered options

1. Entries and lines as plain tables, with every rule checked in Java.
2. An entry stored as one row with its lines in a JSON column, checked by a trigger.
3. An entry row and line rows, with constraints, composite foreign keys and a check deferred to commit,
   and no UPDATE, DELETE or TRUNCATE.

## Decision

Option 3, in the `ledger` schema.

- **Entry.** Organization, kind (`manual`, `reversal`; later modules add theirs), description, who
  recorded it, an optional origin (type and identifier of the operation it comes from, for the modules
  that will record on behalf of a payment, a payout or an adjustment) and the number of its lines, 2 to
  100. Its identifier is a UUID version 7 whose timestamp is the instant the server recorded it, its only
  date (a check constraint ties both): entries are ordered by identifier and a date range is a range of
  identifiers. There is no counter, sequence or shared row per organization.
- **Lines.** Numbered 1 to the entry's count; the number is part of the key and may not exceed the count.
  A composite foreign key ties each line to its entry's organization and count, and another to the
  account's balance row on account, organization and currency: a line can only name a posting account of
  its organization, in that account's currency. Amounts are positive integers within the limits of ADR 25.
- **Checked at commit.** A deferred constraint trigger checks each entry when its transaction commits:
  all its lines are there, debits equal credits in each currency, each total is within the limit, and a
  reversal mirrors its original line by line. Once the entry commits with every line, every number is
  taken, so no line can be added later.
- **Append-only.** Triggers refuse UPDATE and DELETE on entries and lines, and TRUNCATE on every ledger
  table.
- **Reversal.** A new entry of kind `reversal` with the same lines on the opposite sides, linked to the
  original. A unique index makes it once per entry; a reversal is never reversed; it obeys every rule of
  an entry, so a reversal that would take an account below zero is refused.
- **Entry point.** `Ledger.record` and `Ledger.reverse`, in the module's public package, record inside
  the caller's transaction (propagation `MANDATORY`). Manual entries use the same entry point.

## Consequences

- A broken or altered entry cannot be committed by any code path; the Java checks only give better errors.
- Each entry costs one deferred check at commit (an indexed read of its lines).
- Mistakes are undone, never edited; history stays exactly as it was recorded.
- The database role can still disable triggers; separate least-privilege roles per service would close that.
