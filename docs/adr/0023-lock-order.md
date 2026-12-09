# 23. One lock order for entries, closing and reopening

[Español](../es/adr/0023-lock-order.md)

- Status: superseded by [ADR 31](0031-lock-order-with-holds.md)
- Date: 2026-11-26

## Context

An entry locks the balances it changes; closing an account must see a final balance while entries
arrive; creating, closing and reopening accounts already lock a parent before its child (ADR 14). Two
transactions that take the same rows in different orders can deadlock, and a status read before a lock
can be stale by the time the entry writes.

## Considered options

1. Lock whatever each code path needs, as it goes, and retry deadlocks.
2. Serializable isolation and retries on serialization failures.
3. A single documented order for every path, with each status read after the locks it depends on.

## Decision

Option 3, in READ COMMITTED.

1. **The idempotency key** (ADR 24) is claimed first: a duplicate request waits there and touches nothing
   else.
2. **Accounts rows** (accounts module): a parent `FOR SHARE` before its child `FOR UPDATE`, when an
   account or wallet is created, closed or reopened. Entries never lock accounts rows.
3. **Balance rows** (ledger), always in account-identifier order:
   - an entry takes `FOR NO KEY UPDATE` on the balances it updates in place (accounts that may not go
     negative), then `FOR KEY SHARE` on the balances of closable accounts that only receive deltas.
     Key-share locks never conflict with one another nor with the folding job, so no entry waits for
     another because of them. System accounts are never locked: they never close (a check constraint).
   - closing a posting account or a wallet takes its accounts row `FOR UPDATE` and then its balance row
     `FOR UPDATE`, which waits for the entries already holding it and holds back new ones, and only then
     reads the balance, in a statement of its own.
   - the folding job deletes a batch of deltas (`SKIP LOCKED`), then updates balance rows in account
     order.
4. **New rows**: the entry, its lines and its deltas. A second reversal of the same entry waits only on
   the unique index of the first.

An entry reads its accounts' status, kind and currency after taking its locks, so a close that
committed while it waited is seen. A closer holds one accounts row and waits only for one balance row,
which entries take without ever waiting for accounts rows: no cycle can form.

## Consequences

- No deadlock between entries, closes, reopens and folding, by construction rather than by retry.
- Closing a busy wallet waits for its in-flight entries, briefly.
- The order is part of the design: new code that locks ledger rows follows it, and tests of the order
  should keep it so.
