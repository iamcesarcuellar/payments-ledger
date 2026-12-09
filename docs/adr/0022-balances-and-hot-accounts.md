# 22. Balances: updated in place where they may not go negative, folded from deltas everywhere else

[Español](../es/adr/0022-balances-and-hot-accounts.md)

- Status: accepted; amended by [ADR 28](0028-holds-set-aside-in-the-balance.md) and [ADR 132](0132-the-turnover-limit-of-accounts-moved-by-deltas.md)
- Date: 2026-11-26

## Context

Reading a balance must never walk the history. Balances that may not go negative (wallets) must be
refused by the database the moment an entry would break them, with entries on the same wallet ordered
and entries on different wallets independent. System accounts such as the rail's clearing account or
fee income take part in almost every entry: if each entry updated their balance row, every entry of an
organization would wait for the previous one.

## Considered options

1. Every balance updated in the transaction of each entry.
2. No stored balance: sum the lines on every read.
3. Constrained balances updated in place; every other balance as folded totals plus pending deltas,
   folded by a background job.
4. Hot balances split into several rows (shards) chosen at random, each updated in place.

## Decision

Option 3. One `ledger.balances` row per posting account holds its running debit and credit totals,
plus what the ledger must know about the account (currency, normal side, parent, constraint, copied when
the account is opened and fixed for ever).

- **May not go negative.** The entry updates the row in its own transaction, and a check constraint on
  the row refuses a negative balance on the normal side: the database, not Java, rejects the entry. The
  row lock orders entries on the same account and nothing else.
- **Everything else.** The entry never touches the row: each line leaves a delta in
  `ledger.balance_deltas`, which entries only insert into. The worker folds deltas in batches, oldest
  first, with `FOR UPDATE SKIP LOCKED`: it deletes a batch, adds it to the rows in account order and
  commits both together, so several workers can fold at once. A read adds the folded totals and the
  pending deltas in one statement: exact whether or not the worker runs, and never ahead of what has
  committed.
- **Reads.** The balance of each posting account and of each wallet (debits, credits and balance, in
  minor units) comes with the accounts and wallets responses. Group totals per currency roll up what each
  group's posting accounts hold, wallets included, and carry the balance only.
- **Telemetry.** The worker reports the deltas waiting and the age of the oldest one.

Option 4 still makes entries on the hot account contend on a few rows and complicates every read;
option 2 makes reads grow with history.

## Consequences

- Entries never wait for one another because of a system account, however busy.
- Wallet balances are exact and checked at once; other balances are exact on read and settle into their
  row within the folding interval.
- A stopped worker only lets pending deltas grow (and reads read more of them); the age gauge shows it.
- Group totals read every balance of the organization; with hundreds of thousands of wallets they need a
  materialized total of their own.
