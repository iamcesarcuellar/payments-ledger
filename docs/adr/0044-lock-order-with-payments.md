# 44. One lock order for payments, returns, entries, holds, closing and reopening

[Español](../es/adr/0044-lock-order-with-payments.md)

- Status: superseded by [ADR 58](0058-lock-order-with-prices-and-charges.md); supersedes [ADR 31](0031-lock-order-with-holds.md)
- Date: 2026-11-26

## Context

ADR 31 ordered the locks of entries, holds, closing, reopening and folding. Payments add rows of their own that
are locked together with the ledger's: a settlement notice locks its payment and then records an entry; a return
locks its payment and its return, then places, captures or releases a hold. Keys and holders' documents add rows
that are locked alone.

## Considered options

1. Lock as each path goes, and retry deadlocks.
2. Serializable isolation and retries.
3. ADR 31's order, extended: a payment's row and its return's before any hold or balance.

## Decision

Option 3, in READ COMMITTED.

1. **The idempotency key** (ADR 24) is claimed first.
2. **Accounts rows** (accounts module): a parent `FOR SHARE` before its child `FOR UPDATE`, when an account or a wallet
   is created, closed or reopened. Entries, holds and payments never lock accounts rows. A holder's row is locked
   alone, to give its document.
3. **Payment rows** (payments module): a payment's row `FOR UPDATE`, then its return's row. A settlement notice and the
   worker's applying of a query's answer lock the payment first; resolving a return reads which payment it returns
   without a lock, then locks the payment, then the return. A key's row is locked alone.
4. **Hold rows**: a capture or a release takes its hold's row `FOR UPDATE` before any balance; the expiry job takes due
   holds with `FOR UPDATE SKIP LOCKED`.
5. **Balance rows**, in account-identifier order, every one a transaction needs taken before any of them moves (ADR 31,
   unchanged): entries lock the balances they update in place and key-share the closable ones; system accounts (1100,
   2600) are never locked.
6. **New rows** last: entries, lines, deltas, holds, returns.

The rail is never called while any of these locks, or any transaction, is held.

## Consequences

- No deadlock between payments, returns, entries, holds, closing, reopening and folding, by construction.
- A payment's row orders its notices, the worker and its returns; two returns of one payment queue on it.
- New code that locks these rows follows the order; tests of the order should keep it so.
