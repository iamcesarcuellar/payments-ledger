# 53. Every withholding is credited to one account, 2500; its tax is told by the charge

[Español](../es/adr/0053-one-account-for-every-withholding.md)

- Status: accepted
- Date: 2026-11-26

## Context

Withholding rules carry a tax (income, VAT or ICA) as the label they show on the withholding summary, and an organization may
have up to ten of them on. Their money is owed to the tax authorities until it is paid, which this product does not do.
The starter chart has one system account for withholdings payable (2500) and adds system accounts only through its
catalogue (ADR 16).

## Considered options

1. One system account per tax (income, VAT, ICA), added to the starter chart.
2. One account per rule, created when the rule is.
3. One account for every withholding, 2500, with the tax and the rule of each written in the payment's charges.

## Decision

Option 3. Each withholding is a line that credits 2500; the charge that produced it says its tax, its rule, its rate
and its base (ADR 50), and that is where withholding summaries and any report by tax read from.

## Consequences

- No new system account and no chart upgrade; the balance of 2500 is everything withheld and not given back.
- What is owed per tax comes from the charges, not from a balance.
- Splitting 2500 by tax later is a catalogue upgrade and a transfer entry, if paying the authorities ever needs it.
