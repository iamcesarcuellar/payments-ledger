# 94. The adjusting entry: fixed by the difference, on two accounts, and a surplus is not income

[Español](../es/adr/0094-the-adjusting-entry-and-its-two-accounts.md)

- Status: accepted
- Date: 2026-11-27

## Context

A difference is resolved by an entry that makes the ledger say what the file says of that element. Nobody should type
accounts or amounts, and the entry must mean something: money the rail says the organization holds and the ledger has not
identified is someone's money, not the organization's gain; money the rail says is not there is a loss the organization
bears until it recovers it.

## Considered options

1. A member writes the adjusting entry by hand.
2. The entry is fixed by the difference, on accounts of the product's example chart.
3. A surplus goes to income and a shortfall to expenses.

## Decision

Option 2. The accounts, of the product's example chart (not the PUC nor any official catalogue): 1100 "Instant-payment
rail clearing" (an asset in COP, up with debits); 5300 "Reconciliation adjustments" (an expense in COP, up with debits);
and 2800 "Unidentified rail funds", a liability in COP, up with credits, purpose `unidentified_rail_funds`, under
Liabilities, added to the starter chart in its version 4 (existing charts get it when the API starts).

- **Positive** (the rail says there is more): debit 1100, credit 2800, the amount of the difference. Not income: someone's
  money the ledger has not identified.
- **Negative** (the rail says there is less): debit 5300, credit 1100. The organization bears the shortfall until it
  recovers it.
- **Late** (it undoes an approved adjustment): the inverse of that adjustment's entry, with its same two accounts.
- **Recording.** Approving records the entry in the same transaction, through the ledger's public entry point, with a kind
  of its own, `reconciliation_adjustment`, and the resolution as its origin (`reconciliation_resolution`); the ledger keeps
  one entry per resolution (V019), and the resolution names its entry through a composite foreign key on its organization
  and origin. If the ledger refuses the entry, nothing is approved.
- **Never by hand.** An adjusting entry comes from an operation: it is never reversed by hand (ADR 57); reconciliation
  undoes it, with a late difference, when what was missing arrives.

## Consequences

- After the entry, the ledger and the file say the same of that element; 2800 holds what waits to be identified, 5300
  what was lost.
- What it costs: recovering a shortfall from a wallet or giving back what waits in 2800 needs a decision of its own,
  later. Option 1 invites mistakes; option 3 would report someone's money as the organization's income.
- The entry is an internal record of this product, not a tax or regulatory treatment.
