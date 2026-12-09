# 97. The differences the simulator puts in a file on purpose, chosen by the data alone

[Español](../es/adr/0097-differences-the-simulator-puts-on-purpose.md)

- Status: accepted
- Date: 2026-11-27

## Context

Reconciliation must be shown to find every difference a rail's file can bring. The simulator must put them at will, in
one click, always the same way for the same data, and keep a list of what it put to compare with what reconciliation
found; the file must still add up on its own, or the ledger would reject it instead of reconciling it.

## Considered options

1. Random faults with rates.
2. A count of each kind asked for a participant's next file, applied by fixed rules, and every difference recorded.

## Decision

Option 2, in the simulator's API and panel, for the next file of one participant: a count of each of five kinds.

- **omitted**: a transfer settled does not appear in that file nor in any later one.
- **phantom**: a transfer the participant never received appears: COP 10,000 plus COP 1,000 for each phantom before it in
  the file, with a transaction identifier derived from the participant, the date and its place.
- **altered**: a line carries another amount than the one settled: a tenth more for the first, third, ... line altered,
  a tenth less for the second, fourth, ... (at least one centavo; more when less would leave nothing).
- **duplicate**: a line appears twice, the copy right after it.
- **late**: a transfer settled does not appear in the file of its day and appears in the next one, with its original
  settlement date.

The rule of choice: the file's settlements in ascending order of their reference (the rail's transaction identifier, or
the participant's identifier of a return); the kinds served in the order omitted, late (transfers only), altered,
duplicate (any line), each taking the first lines not taken yet; no line takes two. What finds no line left is not
applied and is recorded as such. The file still adds up with itself: its sums and its closing balance are those of the
lines it carries, and the next file opens at that closing. Every difference put is kept (file, kind, reference, what was
settled and what the file says) and listed by the simulator's API and panel.

The mailbox has one fault, switched off, for the next close, or on: a repeated file, published twice as two entries with
the same message and the same content.

## Consequences

- The check compares the simulator's list with reconciliation's differences, one by one.
- What it costs: the choice favours the earliest lines of a day, and a day with few lines may not take every kind asked.
- These kinds are this simulator's, not a description of how any real rail fails.
