# 132. The turnover limit of the accounts moved by deltas

[Español](../es/adr/0132-the-turnover-limit-of-accounts-moved-by-deltas.md)

- Status: accepted; amends [ADR 22](0022-balances-and-hot-accounts.md) and [ADR 25](0025-money-in-integers.md)
- Date: 2026-11-28

## Context

ADR 25 caps an account's running totals of debits and of credits at 2^53 - 1 minor units, so that every total the API
returns is exact in JavaScript. An account that may go negative (every system account, the busiest included, and custom
accounts without a balance constraint) is never locked by the entries that move it: each entry leaves a delta and the
folder adds the deltas up later (ADR 22). Its totals therefore met the limit only in the folder. An entry could take such
an account past the limit, the entry was accepted, and the folder then failed on that batch over and over: no balance of
any account was folded any more.

## Considered options

1. Lock the account's balance on every entry, as for accounts that may not go negative.
2. Turn the totals into totals of a period that the folder starts again (a period close).
3. Check every delta in the database when it arrives, and keep the folder going when one account cannot be folded.

## Decision

Option 3 (migration V026).

- A trigger on `ledger.balance_deltas` refuses a delta that takes its side of the account past the limit: it compares
  the folded total plus the delta and, once that passes half the range, adds every delta still pending on that side.
  The entry is answered `amount-out-of-range`, naming the account, as an account updated in place is.
- The pending deltas are added up only past half the range, so the busiest accounts pay one indexed read per delta while
  far from the limit. Entries that race each other at the limit, or that arrive while nothing folds and add up more than
  half the range, can still leave deltas that do not fit.
- The folder never stops for one account. When a batch's total would take an account past the limit, it leaves that
  account's deltas pending, marks the account (`folding_stopped_at`, once and for good), and folds every other one. Reads
  still add the pending deltas up, so balances stay exact; a marked account takes no more entries; the gauge
  `ledger.balances.folding.stopped` counts the marked accounts, and the oldest pending delta keeps ageing.

## Consequences

- One account at its limit can no longer stop the folding of the others, and an entry past the limit is refused with the
  same answer whatever the account.
- In the races above, a marked account's totals can pass 2^53 - 1 by what was in flight: the database keeps them exact,
  but a client that reads them as JavaScript numbers no longer does (the one exception to ADR 25's consequence).
- An account that reaches its limit stops taking entries for good. For the rail's clearing account that would stop
  payments; the period close of the roadmap (option 2) is the remedy, and an alert well before the limit belongs with the
  dashboards.
