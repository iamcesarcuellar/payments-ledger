# 59. A payout's money leaves the wallet when it is requested, with an entry

[Español](../es/adr/0059-payout-leaves-the-wallet-when-requested.md)

- Status: accepted
- Date: 2026-11-26

## Context

A wallet in COP sends money to a bank account. The bank answers a day later, when it closes its business day, and may
reject the payout, or return it after paying it. Meanwhile the money must sit in one place only, nobody may spend it
twice, and the wallet's ledger balance must tell its holder what is really theirs. The chart already has 2300, payouts
in transit, a liability, and 1200, the payout bank, an asset.

## Considered options

1. Keep the money in the wallet with a hold until the bank answers, and record one entry from the wallet to 1200 when it
   pays.
2. Take it out of the wallet at once, with an entry from the wallet to 2300, and move it on with one entry per answer.
3. Record nothing until the bank answers.

## Decision

Option 2. Requesting a payout records, in the request's transaction and under its Idempotency-Key, one entry of kind
`payout_request` from the payout: the wallet is debited (its balance goes down) and 2300 is credited (it goes up). The
ledger refuses the entry when the wallet does not have the amount available, so money set apart by the release schedule
or by any other hold never leaves; no hold is placed and no fee is charged. While the payout waits, its money is in
2300; then the bank's answer moves it on (ADR 60). A cancellation before any batch takes it gives it back.

## Consequences

- The money of a payout is always in exactly one account: the wallet, 2300, 1200 (paid) or back where it came from.
- The wallet's balance shows at once what its holder can no longer spend; 2300 shows, for the organization, what it owes
  but has not paid yet.
- Every later step costs one entry, and a rejection or a return is visible as money coming back, not as a hold released.
- Option 1 would leave money that is already on its way counted in the wallet's balance for a day or more, and would hold
  thousands of holds per busy wallet; option 3 lets the money be spent while the bank pays it.
