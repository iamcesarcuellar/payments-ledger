# 65. A refund is a partial return through the rail that keeps the charges, and never mixes with a whole return

[Español](../es/adr/0065-refunds-are-partial-returns-that-keep-the-charges.md)

- Status: accepted; amends [ADR 38](0038-returns-with-a-hold.md)
- Date: 2026-11-26

## Context

An organization that received a payment may decide to give part or all of it back to the payer: goods returned, an order
cancelled, an overpayment. It is a commercial decision of whoever received the payment, unlike a return, which undoes the
payment whole (ADR 38, 55). The money must leave from the wallet that received it, go back through the rail to the
payer, never exceed the payment, and leave the ledger and the rail agreeing.

## Considered options

1. A refund undoes the charges in proportion to what it gives back.
2. A refund gives back the amount from the wallet's available balance and leaves the charges as they were.
3. Allow refunds and whole returns of the same payment in any combination.

## Decision

Option 2, and refunds and whole returns exclude each other.

- **What it is.** A refund (`POST /api/v1/payments/{paymentId}/refunds`, `payments.refund`: owner, admin and operator)
  gives back an amount of a completed payment through the rail, as a return of that amount (pacs.004), with a reason of
  this product (`requested_by_payer`, `goods_returned`, `order_cancelled`, `overpayment`, `other`). A payment may have
  several.
- **Where the money comes from.** The wallet's available balance, set apart by a hold that comes from the refund
  (`payment_refund`); the release schedule's hold is left as it is, so money it keeps apart does not count, and without
  enough available the refund is refused for funds with nothing sent. Three steps, as a return's: prepare (the payment's
  row locked, the hold placed, the refund written pending), send with no transaction open, resolve (settled captures the
  hold into 1100; rejected releases it; no answer leaves it pending until the worker asks the rail).
- **The charges stay.** The fee, its VAT and the withholdings are not undone; the withholding summary keeps counting the
  payment. Giving back what was charged is what a whole return does.
- **Never more than the payment.** What a payment's refunds pending and completed add up to never exceeds its amount: a
  trigger of V014 locks the payment's row and adds them up on every write, besides the check under the same lock in the
  service (409 `refund-exceeds-payment`).
- **No mixing.** A payment with a refund pending or completed is not returned whole (409 `payment-has-refunds`); a
  payment returned, or with a return pending, is not refunded, and neither is an unapplied payment, whose money waits in
  2600 for a return (409 `payment-not-refundable`). Triggers of V014 enforce both sides.

## Consequences

- The wallet and 1100 go down by what is refunded; 1100 keeps equal to the organization's position at the rail.
- A merchant that refunds a whole payment keeps the fee and the withholdings of the sale: that is this product's
  decision, not a tax rule, and an organization that wants everything undone returns the payment instead.
- Option 1 would rewrite charges written for good (ADR 50) in fractions that do not round back to the original; option 3
  would let a payment be given back twice.
