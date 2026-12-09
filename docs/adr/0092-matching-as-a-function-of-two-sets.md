# 92. Matching is a function of two sets, by elements, and waits for the ledger's copy

[Español](../es/adr/0092-matching-as-a-function-of-two-sets.md)

- Status: accepted
- Date: 2026-11-27

## Context

The result of reconciling must depend on two sets, the lines of the files and the lines of the clearing account, not on
the order they arrived in: reconciling with the file first or with the movements first must give the same, and doing it
again must change nothing. A consumer that lags must not make differences up; a ledger that records late must show it as
late. A return of a payment with charges reaches 1100 in two lines (its hold's capture and the entry that gives the
charges back, ADR 55) while the rail settles it as one.

## Considered options

1. Match each line of a file against one line of the ledger, in the order they come.
2. Group both sides by element and keep, for every element, one open difference of exactly what the two sides lack to
   say the same.

## Decision

Option 2.

- **Elements.** An operation of the rail by its reference and direction (`ref:credit:<reference>` for a transfer
  received, a debit of 1100; `ref:debit:<reference>` for a return sent, a credit of 1100), whatever number of lines of the
  ledger it has; a line of a file whose reference and direction an earlier line of a file carries (`dup:<file>:<line>`);
  and a line of the ledger without a reference (`line:<entry>:<line>`), which its reversal joins, so that the two explain
  each other. Lines of adjusting entries belong to their difference, never to an element. Every line belongs to one
  element at most, once (the database keeps it so), so nothing is matched twice.
- **What an element lacks**: what its lines of files say minus what its lines of the ledger say minus what approved
  adjustments added, as effects on the organization's position at the rail. An element that lacks something has exactly
  one open difference of that amount; one that lacks nothing has none (ADR 93).
- **When.** A file is reconciled once it is validated, the file before it is reconciled, and the ledger's copy is
  complete up to the file's cut (ADR 91); meanwhile its reconciliation waits and says so. Reconciling, in one transaction
  with the organization's row locked: the file's lines join their elements, the ledger's lines recorded before the cut
  join theirs, and every element touched is evaluated as of the cut. Then, and on every later run of the worker (every
  `ledger.reconciliation.jobs.interval`, 2 s), the lines recorded after the cut whose element is due join it, up to the
  instant the copy is complete (`watermark-margin`, 5 s, before now): what was missing and arrives then closes its
  difference as late, with how long it took. Lines whose element is not due stay in transit until the next cut.
- **Data time.** Whether a line of the ledger was late is decided by its instant against the cut, never by when the
  consumer kept it, so the history comes out the same whatever arrived first.

## Consequences

- The same two sets give the same matches and the same differences, whether the file or the movements came first; a
  second run finds nothing new.
- What it costs: every evaluation reads the element's sides and adjustments; the check that the copy is complete reads the
  account's lines before the cut each time; and two entries of one transaction that fall on both sides of the watermark
  can show, for a few seconds, a difference that the next run closes. Option 1 would make the result depend on arrival
  and break on the two lines of a return.
