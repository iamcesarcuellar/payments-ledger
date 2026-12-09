# 122. The customer-funds indicator: what is owed to customers against the money at the rail and at the bank

[Español](../es/adr/0122-the-customer-funds-indicator.md)

- Status: accepted
- Date: 2026-11-27

## Context

A wallet or marketplace holds money that belongs to its customers. Whoever runs it wants to see, at a glance, whether the
money it has where it can pay from covers what it owes them.

## Considered options

1. Leave it to the trial balance.
2. One indicator on the dashboard, from the same balances, with its parts.

## Decision

Option 2, by currency. What is owed to customers: the balances of customers' and merchants' wallets, payouts in transit,
incoming payments and payouts to return, and unidentified rail funds (someone's money, owed until it is identified). What
there is to pay it: the balances of the rail clearing and the payout bank accounts. The difference is what there is minus
what is owed. Every part is a line of the position, the ledger balance of its purpose (ADR 117). Taxes and withholdings
payable are owed to the tax authority, not to customers, and are left out.

## Consequences

- One figure says whether the money at the rail and at the bank covers what customers are owed, with its parts.
- What it costs: it is an indicator of this product. It does not tell whether any rule of safeguarding, of reserves or of
  any authority is met, and the panel says so beside it.
