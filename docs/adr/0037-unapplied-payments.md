# 37. Unapplied payments wait in account 2600 until they are returned

[Español](../es/adr/0037-unapplied-payments.md)

- Status: accepted
- Date: 2026-11-26

## Context

Between the ledger's acceptance and the rail's settlement, the wallet can close. When the confirmation comes,
the money has settled: it belongs to the organization, the payer's bank no longer has it, and the wallet refuses
entries. Rejecting the confirmation would leave settled money without an entry; crediting a closed wallet is
impossible by design.

## Considered options

1. Reopen the wallet, credit it and let someone sort it out.
2. Credit a suspense account of the organization and return the money to the payer through the rail.
3. Keep the payment accepted until the wallet reopens.

## Decision

Option 2. A new system account, 2600 "Incoming payments to return" (a liability in COP under 2000, purpose
`incoming_payments_to_return`), joins the starter chart; its catalogue version rises to 2, so the API adds it to
every existing organization when it starts (ADR 16). When the confirmation finds the wallet closed, the payment's
entry debits 1100 and credits 2600, and the payment is unapplied. The wallet's status is read before the ledger
locks its balance; if it closes in between, the ledger refuses the entry, the transaction rolls back and the
worker applies the confirmation again later, into 2600. An unapplied payment is returned whole (ADR 38): when the
rail settles the return, an entry of kind `payment_return`, from the return, debits 2600 and credits 1100.

## Consequences

- Settled money always has its entry, even when its wallet is gone.
- 2600 is zero when every unapplied payment has gone back; anything left there is money owed to payers.
- Like every system account, 2600 takes no balance constraint and is never locked by entries (ADR 22).
