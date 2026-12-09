# 31. One lock order for entries, holds, closing and reopening

[Español](../es/adr/0031-lock-order-with-holds.md)

- Status: superseded by [ADR 44](0044-lock-order-with-payments.md); supersedes [ADR 23](0023-lock-order.md)
- Date: 2026-11-26

## Context

ADR 23 ordered the locks of entries, closing, reopening and folding. Holds add rows of their own and
transactions that touch several balances: a capture releases a hold and records an entry at once, and an
expiry run may resolve holds of many accounts. If a capture moved the held account's balance before
taking the other balances of its entry in their order, two crossed captures (one from wallet A to B, one
from B to A) would each hold one balance and wait for the other.

## Considered options

1. Lock as each code path goes, and retry deadlocks.
2. Serializable isolation and retries on serialization failures.
3. ADR 23's single order, extended: a hold's row before any balance, and every balance a transaction needs
   locked in account order before any of them moves.

## Decision

Option 3, in READ COMMITTED.

1. **The idempotency key** (ADR 24) is claimed first: a duplicate request waits there and touches nothing
   else.
2. **Accounts rows** (accounts module): a parent `FOR SHARE` before its child `FOR UPDATE`, when an account
   or a wallet is created, closed or reopened. Entries and holds never lock accounts rows.
3. **Hold rows**: a capture or a release takes its hold's row `FOR UPDATE` before any balance. The expiry
   job takes due holds with `FOR UPDATE SKIP LOCKED`, so it never waits for a hold row.
4. **Balance rows**, always in account-identifier order, every one a transaction needs taken before any of
   them moves:
   - an entry takes `FOR NO KEY UPDATE` on the balances it updates in place (accounts that may not go
     negative), then `FOR KEY SHARE` on the balances of closable accounts that only receive deltas. System
     accounts are never locked: they never close.
   - placing a hold takes `FOR NO KEY UPDATE` on its account's balance, only if the account may not go
     negative, and reads the account after it.
   - a capture takes every balance of its entry, the held account's included, as an entry does; the held
     account's debit and the release of its hold are then one statement.
   - a release takes the held account's balance.
   - an expiry batch takes the balances of all the accounts whose holds it expires.
   - closing a posting account or a wallet takes its accounts row `FOR UPDATE`, then its balance row
     `FOR UPDATE`, which waits for the entries and holds already holding it (a new hold key-shares the row
     through its foreign key) and holds back new ones, and only then reads the balance.
   - the folding job deletes a batch of deltas (`SKIP LOCKED`), then updates balance rows.
5. **New rows** last: the entry, its lines and its deltas; the hold, after its balance moved. A second
   reversal of the same entry waits only on the unique index of the first.

Every status an operation depends on is read after the locks it takes. Nobody waits for a hold row while
holding a balance, and everyone takes balances in the same order, so no cycle can form: two crossed captures
queue on the first balance they share; a capture and a release of the same hold queue on the hold's row,
holding nothing else but their keys; the expiry job skips holds that others hold and waits only on balances,
in order.

## Consequences

- No deadlock between entries, holds (placed, captured, released, expired), closes, reopens and folding,
  by construction rather than by retry.
- A capture keeps its hold's row locked while it waits for balances; other operations on that hold wait,
  and then find it resolved.
- The order is part of the design: new code that locks ledger rows follows it, and tests of the order
  should keep it so.
