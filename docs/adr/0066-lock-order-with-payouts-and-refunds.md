# 66. One lock order for payouts, batches, refunds, payments, prices, charges, returns, entries, holds, closing and reopening

[Español](../es/adr/0066-lock-order-with-payouts-and-refunds.md)

- Status: accepted; amends [ADR 58](0058-lock-order-with-prices-and-charges.md); amended by [ADR 84](0084-lock-order-with-events-and-webhooks.md)
- Date: 2026-11-26

## Context

ADR 58 ordered the locks of payments, prices, charges, returns, entries, holds, closing, reopening and folding. Payouts
add the organization's batch counter, a batch's row and payouts' rows; refunds add a refund's row and lock their
payment's row from a trigger too. A cut locks many payouts at once while payouts are requested and cancelled, and the
bank's answers lock payouts one at a time.

## Considered options

1. Take the new locks wherever each path needs them, and retry deadlocks.
2. ADR 58's order, with the payouts' rows placed where the payments' are, and no transaction that moves the money of two
   payouts.

## Decision

Option 2, in READ COMMITTED. ADR 58's order holds, and its third place grows:

3. **Payment and payout rows.** A payment's row `FOR UPDATE`, then its return's row, then its refund's row (the refunds'
   trigger locks the payment's row again, which the transaction already holds). For payouts: the organization's batch
   counter first, then a batch's row, then payouts' rows in identifier order. A cut takes the counter, then the requested
   payouts it batches (`ORDER BY id ... FOR UPDATE`); the bank's acknowledgement takes the batch, then its payouts; a
   request takes no payout row (its payout is a new row, written after its entry); a cancellation and each of the bank's
   answers take one payout's row; marking a batch answered takes only the batch's row and reads its payouts without a
   lock. No transaction moves the money of two payouts.

The rest is as ADR 58 has it: the idempotency key first, accounts rows, pricing, holds, balances in account order, new
rows last. The rail and the bank are never called while any of these locks, or any transaction, is held. The simulated
bank, in its own schema, locks its calendar before any account, and each account's row while it numbers that client's
outbox.

## Consequences

- No deadlock between payouts, batches, cuts, cancellations, the bank's answers, refunds and everything ADR 58 orders, by
  construction.
- A cut waits for the cancellations of the payouts it would take, and they for it, and nothing else waits for either.
- New code that locks these rows follows the order; concurrency tests should keep it so.
