# 33. A capture takes money out of the held account on the side that lowers it

[Español](../es/adr/0033-capture-by-the-side-that-lowers.md)

- Status: accepted; amends [ADR 29](0029-single-partial-capture.md)
- Date: 2026-11-26

## Context

ADR 29 made a capture debit the held account and credit its destinations, and migration V005 checks exactly
that: the capture's lines must debit the held account by the captured amount. That is right for a wallet, a
liability whose balance grows on the credit side. Any account that may not go negative takes holds, though, and
an organization can create an asset with that constraint (cash it keeps apart, for instance), whose balance grows
on the debit side. Debiting it adds to it: the capture would raise the balance it should lower, and the
destinations would lose what they should receive.

## Considered options

1. Allow holds only on accounts whose balance grows on the credit side.
2. Keep the debit and let callers flip the sign of an asset's capture themselves.
3. Take the captured amount out on the side that lowers the held account (debit when its normal side is credit,
   credit when it is debit) and put it into the destinations on the other side.

## Decision

Option 3. `Holds.capture` reads the held account's type, takes the money out on the side opposite to its normal
side and credits or debits the destinations on the other one. Migration V006 replaces the check of a capture in
`ledger.resolve_hold_once`: the lines of the capture's entry on the held account must take out exactly the
captured amount, counting a line on the account's normal side as adding and one on the other side as taking out.
Everything else ADR 29 decided stays.

## Consequences

- A capture lowers the held account and its available balance whatever the account's type; wallets behave as before.
- The database refuses a capture's entry that adds to the held account, whichever side that is.
- The capture's entry reads like any other entry: for an asset, a credit to it and debits to the destinations.
