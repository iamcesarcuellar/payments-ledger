# 88. The rail's settlement day is closed by hand, and each close leaves every participant the file of its position

[Español](../es/adr/0088-the-rail-settlement-day-and-its-file.md)

- Status: accepted
- Date: 2026-11-27

## Context

Nothing compared what the ledger says it holds at the rail (the rail clearing account, 1100) with what the rail says.
The simulated rail settles each transfer and each return one by one and at once (ADR 34); it needs a settlement date
and, at the end of each date, a file per participant that tells what it settled, which the ledger can compare with its
account. The demo, the checks and a person in the panel must be able to make a day end at will, as with the simulated
bank's business day (ADR 63).

## Considered options

1. A settlement date that follows the wall clock, closing at a fixed hour.
2. A settlement date that moves only when someone closes the day, one calendar day per close; each close writes every
   participant's file of that date.
3. No dates: a file built on demand from any period asked for.

## Decision

Option 2, in the simulator (V004 of its own history), independent of the simulated bank's business day.

- **The date.** One row holds it; it starts on the day of the migration in Colombia, and moves one calendar day each
  time the day is closed, from the simulator's API or the panel. It models no hours and no holidays.
- **Each settlement keeps its date.** A transfer or a return a ledger participant settles writes a row of
  `rail.settlements` with the date in force, in the transaction that settles it, reading the date under a shared lock that
  the close holds exclusively: what settles while the day closes lands in that day or the next, never in both and never
  in neither. The tables of transfers and returns keep their triggers untouched; what was settled before the migration
  got the first date there.
- **The close**, in one transaction: for every ledger participant, the file of the date is built and published in its
  mailbox, even when it settled nothing, so its numbers have no gaps; then the date moves on. The cut is an instant in
  milliseconds, as the ledger's entries carry theirs.
- **The file** is a camt.053.001.08 (BankToCustomerStatement) written by this repository's code from the public
  definitions, not validated against the official schemas: the statement of the participant's position for that date,
  with its message identifier, its number (from 1, without gaps), the date, its period as instants (from the end of its
  file before, or its enrollment, to this close), its opening balance (the closing of its file before, zero for the
  first) and its closing balance (the opening plus its credits minus its debits), the count and the sums of its lines,
  and one line per transfer it received (a credit: the rail's transaction identifier and the end-to-end identifier) and
  per return it sent (a debit: the identifier the participant gave it and that of the transfer returned), each with its
  amount, its settlement date and when it was booked. It carries no name, document, payment key or account number. COP
  only. It is written once with its SHA-256: downloading it gives the same bytes every time.
- **What it is not.** The rail still settles gross and at once; the file is the statement of the day's position of a
  participant, not a deferred net settlement.

## Consequences

- The demo and the checks decide when a day ends; nothing happens to the files until someone closes the day.
- What it costs: every settlement takes one more row and a shared lock on one row, and settlements wait the short while a
  close runs. Option 1 would make every check wait for a clock; option 3 would let two files cover the same settlement.
- The format and the rules are this simulator's; nothing here describes how any real system reports or settles.
