# 28. Holds set money aside in the balance; they are not entries

[Español](../es/adr/0028-holds-set-aside-in-the-balance.md)

- Status: accepted; amends [ADR 22](0022-balances-and-hot-accounts.md) and [ADR 25](0025-money-in-integers.md); amended by [ADR 57](0057-operations-resolve-their-own-holds-and-entries.md)
- Date: 2026-11-26

## Context

A wallet needs two balances: what it holds (the ledger balance) and what it may spend (the available
balance). A payment waiting for its confirmation, a payout waiting for the bank's answer the next day,
or a merchant's sales waiting for their release date must not be spent, yet that money has not moved.
Three things must hold even under thousands of concurrent operations: nobody spends held money, a hold is
resolved once and only once, and nothing breaks the lock order of the ledger. Payments, payouts and the release
schedule will all place holds from their own transactions.

## Considered options

1. Move the money with entries: a hold debits the wallet and credits an account of held funds; a release
   moves it back and a capture moves it on.
2. Pending entries: an entry that counts against the available balance until it is posted.
3. A hold row per hold, and what each balance holds materialized next to its running totals, changed in
   the same transaction as the hold; the database's check moves from the balance to the available balance.

## Decision

Option 3, in migration V005.

- **What is held.** `ledger.balances.held`, never below zero and only on accounts that may not go
  negative. The check that kept those balances from going negative now keeps `balance - held` from it
  (`balances_available_non_negative`): an entry that needs held money is refused by the database exactly
  like an overdraft, and keeps answering `insufficient-funds`. A zero balance holds nothing, so closing an
  account at zero still means nothing is held.
- **The hold.** `ledger.holds`: account, currency, amount (1 to 10^15 - 1, ADR 25), description, who placed
  it, its expiry, an optional origin (as entries have, for the modules that will place holds on behalf of a
  payment, a payout or a release date), and its resolution. A composite foreign key to the balance row on
  account, organization, currency and constraint, with the constraint generated as `non_negative`, makes
  a hold on any other account impossible. Its identifier is a UUID version 7 whose timestamp is the instant
  it was placed.
- **Resolved once.** Statuses `active`, `captured`, `released`, `expired`. A trigger lets a hold be born
  active only, change once from active to one of the others with nothing but its resolution columns, and
  never be deleted or truncated; checks tie each status to its columns (a captured hold has an amount and
  an entry, an expired one no resolver).
- **Reads.** Every balance in the accounts and wallets responses carries `held` and `available` (zero and
  the whole balance on accounts that take no holds); group totals carry both per currency. Holds have
  their own list, newest first by cursor, filtered by account and status.
- **Entry point.** `Holds.place`, `capture` and `release`, in the module's public package, work inside the
  caller's transaction (propagation `MANDATORY`), as `Ledger` does.

Option 1 turns every hold into two entries that never were movements of money, lowers the ledger balance
before anything moved, and makes the account of held funds a hot row of every hold. Option 2 makes entries
change after they are written, which ADR 21 rules out.

## Consequences

- Held money is protected by the same database check as the balance, whatever module records the entry.
- A hold costs one in-place update of its balance row and one insert; resolving it, one more update of
  each. Holds on the same wallet wait for each other and for its entries, as entries already do.
- `held` is kept by the code that places and resolves holds, in their transaction. That it equals the sum
  of the account's active holds is not checked at commit: a merchant under a release schedule may have
  thousands of active holds, and summing them on every hold would cost more than it guards.
- The journal shows only what moved. Statements and reconciliation will read holds on their own.
- System accounts never take holds: they are never updated in place (ADR 22).
