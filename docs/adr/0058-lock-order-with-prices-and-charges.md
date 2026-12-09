# 58. One lock order for payments, prices, charges, returns, entries, holds, closing and reopening

[Español](../es/adr/0058-lock-order-with-prices-and-charges.md)

- Status: accepted; supersedes [ADR 44](0044-lock-order-with-payments.md); amended by [ADR 66](0066-lock-order-with-payouts-and-refunds.md)
- Date: 2026-11-26

## Context

ADR 44 ordered the locks of payments, returns, entries, holds, closing, reopening and folding. Pricing adds two locks:
the organization's price lock (ADR 49), shared by each merchant payment that is priced and exclusive for each change of
a price, and the row of a payment's charges, locked when a return undoes them (ADR 55). A return now also releases the
payment's release-schedule hold before placing its own (ADR 54).

## Considered options

1. Take the new locks wherever each path needs them, and retry deadlocks.
2. Serializable isolation and retries.
3. ADR 44's order, with the price lock and the charges' row placed between the payment's rows and the holds.

## Decision

Option 3, in READ COMMITTED.

1. **The idempotency key** (ADR 24) is claimed first.
2. **Accounts rows**, as in ADR 44: a parent `FOR SHARE` before its child `FOR UPDATE`; a holder's row alone.
3. **Payment rows**: a payment's row `FOR UPDATE`, then its return's row, as in ADR 44.
4. **Pricing**: the organization's price lock, shared when a payment is priced (after its payment's row), exclusive
   when a price changes (after the idempotency key; a change takes nothing else); then a payment's charges row
   `FOR UPDATE` when a return undoes them. The versions of prices are read without a lock.
5. **Hold rows**: a capture or a release takes its hold's row `FOR UPDATE` before any balance; a return releases the
   payment's schedule hold, then places its own; the expiry job takes due holds with `FOR UPDATE SKIP LOCKED`.
6. **Balance rows**, in account-identifier order, every one a transaction needs taken before any of them moves; system
   accounts are never locked.
7. **New rows** last: entries, lines, deltas, holds, returns, versions and charges. A payment's charges are written as
   soon as they are computed, before its entry's balances are locked: inserting them only key-shares the wallet and the
   versions they name, which no path here locks in a way that conflicts with that.

The rail is never called while any of these locks, or any transaction, is held.

## Consequences

- No deadlock between payments, price changes, charges, returns, entries, holds, closing, reopening and folding, by
  construction.
- A change of prices waits for the organization's payments being priced, and they for it (ADR 49); nothing else waits
  for either.
- New code that locks these rows follows the order; tests of the order should keep it so.
