# 60. One entry per step of a payout, and account 2700 for what a closed wallet no longer takes

[Español](../es/adr/0060-one-entry-per-payout-step.md)

- Status: accepted
- Date: 2026-11-26

## Context

A payout moves money at up to three steps after its request: the bank pays it, rejects it, or returns it after paying.
Each step must move the money once, whatever the bank repeats, and anyone must see from the payout which entry did what.
A wallet may be closed while its payout travels, and a closed wallet takes no entries (ADR 14), yet the money must go
somewhere and be owed to its holder.

## Considered options

1. One entry per step, each of a kind of its own and from the payout; what a closed wallet no longer takes goes to a new
   system account.
2. One entry for the request and a reversal of it for a rejection or a return.
3. Reopen the closed wallet to take the money back.

## Decision

Option 1.

- **Kinds** (V012): `payout_request` (wallet to 2300), `payout_cancellation` (2300 to the wallet, before any batch),
  `payout_settlement` (2300 to 1200: the bank paid), `payout_rejection` (2300 to the wallet: the bank rejected) and
  `payout_return` (1200 to the wallet: the bank returned it after paying). These five kinds, and only they, come from an
  origin of type `payout`; a unique index keeps one entry per payout and kind, and the entries API never reverses them by
  hand (ADR 57).
- **2700.** The starter chart moves to version 3 with 2700 "Payouts to return to holders", a liability in COP with the
  purpose `payouts_to_return`. When the wallet no longer takes entries, a cancellation, a rejection or a return credits
  2700 instead, and the payout says so (`creditedTo`). What to do with the money in 2700 is outside this decision.
- **In the database** (V013): each step's entry is named through a composite foreign key on its identifier,
  organization, kind and origin, so a payout can only name an entry of that very step that comes from itself; a status
  check ties every step to its entry, its instant and, for a rejection or a return, the bank's reason.

## Consequences

- Every peso of a payout is traceable step by step, and no step can move it twice.
- A rejection is not a reversal: the request stays, and the money comes back as what it is, a rejection.
- 2700 grows only with payouts of closed wallets; the worker measures what is in it.
- The ledger does not check that every payout entry is named by its payout: the payouts module writes both in one
  transaction, and an SQL check over the data confirms it.
