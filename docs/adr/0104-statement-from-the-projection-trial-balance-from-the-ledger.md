# 104. The statement from the projection; the trial balance from the ledger, in one snapshot

[Español](../es/adr/0104-statement-from-the-projection-trial-balance-from-the-ledger.md)

- Status: accepted
- Date: 2026-11-27

## Context

Two reports read the ledger's lines. An account's statement lists every movement of a period with the balance after
each; it may be long, it is read often, and the movements projection (ADR 79) exists to answer it without touching the
ledger's tables. The trial balance adds up every account of an organization in one currency, and must balance always,
even while entries are being recorded.

## Considered options

1. Both from the ledger's tables.
2. Both from the projection.
3. The statement from the projection, saying how far it is up to date; the trial balance from the ledger, in one
   snapshot.

## Decision

Option 3.

- **The statement** reads the projection in one REPEATABLE READ snapshot: the balance before `from`, the movements of
  `[from, to)` oldest first with the balance after each, the debits, the credits and the closing balance, on the
  account's normal side, with the equality that ties them. It is complete only when the period has ended
  (`ledger.reports.settle-margin`, 5 seconds, after its end: an entry is numbered by the instant it holds its locks and
  commits a moment later) and the projection holds every line of the account recorded before the end; otherwise it says
  why (`period_not_ended`, `projection_behind`) and until when the projection holds every line. JSON is paged by cursor;
  CSV is the whole period, streamed from the database a few hundred rows at a time, and carries only what never changes
  (identifiers, codes, amounts, instants; not names), so a complete period always gives the same bytes. It is asked for
  by account or by wallet.
- **The trial balance** reads, in one REPEATABLE READ snapshot, the chart (through the accounts module's entry point) and
  one statement over the ledger's lines: per posting account, the debits and credits before the period and within it. It
  shows each account's opening balance, debits, credits and closing balance on its normal side (debit for assets and
  expenses, credit for liabilities, equity and income), negative on the other side; subtotals for every group up to the
  five classes; and totals. Its three equalities (period debits equal credits; debit-side balances equal credit-side
  balances at the start, and at the end) hold because every entry balances per currency (the database checks it) and the
  report is one snapshot; it shows each with its numbers and marks one that does not hold instead of hiding it. With the
  period running until now, it also compares each closing balance with the materialized balance (and pending deltas) in
  the same snapshot. Currencies are never added together: the report is of one.

Both are management reports of this product, made with its example chart: not financial statements, not certificates,
and not reports for any authority.

## Consequences

- The statement never loads the ledger's tables and is honest about what the projection has not received yet.
- The trial balance balances under any load, and says so with numbers.
- What it costs: a statement of a period that has just ended is incomplete for a few seconds; the trial balance scans an
  organization's lines in one statement (no index by organization and currency on the lines yet), which the benchmarks
  are to measure.
