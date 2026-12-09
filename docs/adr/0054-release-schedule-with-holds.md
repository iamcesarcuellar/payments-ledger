# 54. The release schedule keeps a payment's net apart with a hold that expires on its release date

[Español](../es/adr/0054-release-schedule-with-holds.md)

- Status: accepted; amends [ADR 35](0035-accept-then-credit-on-settlement.md)
- Date: 2026-11-26

## Context

An organization may keep a merchant's money apart for a while after each payment (a day, a week) before the merchant
may spend it, with a default for its merchants and an exception per merchant. The money has arrived and belongs in the
wallet's balance; only its availability waits. Holds already set money aside in a balance and end on their own at
their expiry (ADR 28, 30).

## Considered options

1. Credit an account of money pending release, and move it to the wallet on the date with another entry.
2. Record the payment's entry only on the release date.
3. Credit the wallet at once and set the net apart with a hold that comes from the payment and expires on its date.

## Decision

Option 3.

- **The delay.** A version (ADR 49): the organization's default for merchants, and a merchant's exception that
  replaces it while it is on. Zero (available at once) or from 1 minute to 30 days, the shortest and the longest life of
  a hold; anything else is 422 `release-delay-out-of-range`. Customers have none.
- **The hold.** In the transaction that credits the payment, after its entry: a hold of the net on the wallet, from the
  payment (origin `incoming_payment`), expiring at the credit instant plus the delay. The payment keeps the hold's
  identifier (a composite foreign key checks that it comes from this payment) and the instant the net is available, the
  hold's expiry, or the credit instant when nothing is set apart. A net of zero sets nothing apart: holds of zero do not
  exist.
- **The release.** The worker's expiry job releases it on its date, like any hold; its expiries are counted with the
  hold's origin. Only the payments module, or the expiry, resolves it (ADR 57): a return releases it early (ADR 55).

## Consequences

- The ledger balance shows the money at once and the available balance on its date, with no entry for the release.
- A merchant with many payments has many active holds; ADR 28 already counted on that.
- A delay longer than 30 days needs a new decision, as ADR 30 foresaw.
- A wallet whose money is set apart cannot close until the holds end and its balance is moved, as for any hold.
