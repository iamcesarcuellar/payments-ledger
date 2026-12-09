# 63. The simulated bank's business day is closed by hand, and its results depend only on the data

[Español](../es/adr/0063-the-simulated-bank-day.md)

- Status: accepted
- Date: 2026-11-26

## Context

A batch rail answers later than an instant one: the simulated bank answers when its business day closes, from Monday to
Friday. The demo, the checks and a person in the panel must be able to make that happen at will, see every outcome a
bank gives (paid, each reason of rejection, a return after paying) and repeat it, without waiting for a clock.

## Considered options

1. A business day that follows the wall clock, closing at a fixed hour.
2. A business date that moves only when someone closes the day, with outcomes decided by the data of each transaction.
3. Random outcomes with configurable rates.

## Decision

Option 2.

- **The date.** One row holds the bank's business date, always a weekday; it starts on the first weekday from the day of
  the migration in Colombia and moves to the next weekday when the day is closed, from the simulator's API or the panel.
  The bank models no holidays. A file arriving while a close runs waits for it and is dated the next business day.
- **The close**, in one transaction: the payouts due to come back are returned (the client's account goes up, one
  camt.054 per client); held reports due at this close are published; the batches received that day are decided in
  order of arrival and, inside each, in the order of the file; the date moves on.
- **The rules**, always the same for the same data: a destination bank outside the directory (9001 "Banco Simulado Uno",
  9002 "Banco Simulado Dos", 9003 "Cooperativa Simulada Tres") is RC01; an account number ending in 0001 is AC01, in 0004
  AC04, in 0006 AC06; a client's account without enough balance is AM04; anything else is paid and leaves the client's
  account, which never goes below zero. A paid payout to an account ending in 0090 comes back at the next close with AC04.
- **Faults**, switched as the rail's (off, next, on): a late report (published one close later), a repeated report
  (published twice, as two files with the same message), a lost report (published only when the client asks about its
  batch) and the return of what was paid (a batch's paid payouts come back at the next close with MS03).
- **Accounts.** Each client has one account in COP with a balance, opened the first time it is needed; deposits carry a
  reference used once per account.

## Consequences

- Every outcome is reachable on purpose, with a bank account number, and the same data always gives the same outcome.
- Nothing happens at the bank until someone closes the day; the demo and the checks close it only when they need to.
- Account numbers that look real mean nothing: their endings are rules of this simulator, and the reason
  codes are external codes of ISO 20022 with the meaning ISO gives them.
