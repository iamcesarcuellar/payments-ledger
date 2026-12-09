# 14. Chart of accounts: five classes, groups and posting accounts, system purposes, reserved codes

[Español](../es/adr/0014-chart-of-accounts-model.md)

- Status: accepted
- Date: 2026-11-26

## Context

Every movement of money will be a journal entry against accounts of one organization's chart. The
ledger must know each account's normal side, which accounts receive entries and in which currency,
which balances may never go negative, and where the system's own accounts (the rail's clearing
account, fees, taxes) are. Later work adds system accounts to charts that already exist, next to
accounts that each organization created itself.

## Considered options

1. A flat list of accounts with free-form codes and a type.
2. A hierarchy whose rules live in the service layer only.
3. A hierarchy whose rules the database enforces: types, groups and posting accounts, balance
   constraints, purposes for system accounts and a code space reserved to them.

## Decision

Option 3.

- **Types.** Asset, liability, equity, income and expense. The normal side (debit for assets and
  expenses, credit for the rest) is a generated column: it is derived, never stored on its own.
- **Groups and posting accounts.** Only posting accounts will receive entries, and each has exactly
  one currency; groups have none and only gather accounts. A child has its parent's type, belongs to
  its parent's organization, and its parent is a group that accepts it. A composite foreign key enforces all of it,
  matching the child's organization, parent, type and generated `fits` column with the parent's
  organization, identifier, type and generated `accepts` column: wallet accounts fit only wallet
  groups, and every other account only the other groups. The parent never changes.
- **Balance constraint.** `none` or `non_negative` (the balance on the normal side never goes below
  zero). Stored and validated now; the ledger enforces it with journal entries. Groups have none.
- **System accounts.** The five classes and the accounts other modules post to carry a purpose,
  such as `rail_clearing` or `customer_wallets`. Purpose and currency identify a system account in
  its organization; other modules find it through the `SystemAccounts` interface, never by code or
  name. System accounts carry no balance constraint (the busiest ones must never make the ledger
  wait), are always active and cannot be changed through the API. Only they are roots.
- **Codes.** Unique per organization. Four-digit codes (`1100`) are reserved to system accounts by a
  check constraint. Accounts an organization creates take their parent's code, a dot and a segment
  (`5000.TRAVEL`); wallet accounts take their group's code and a number (`2100.0000001`). A system
  account added later can therefore never collide with an existing account.
- **Lifecycle.** Accounts are never deleted: they are closed and may be reopened. A trigger refuses
  deletes and lets only the name and the status change. A group closes only once every account inside
  it is closed, and an account is created or reopened only inside an active group; the parent is
  locked (`FOR SHARE`) before the child (`FOR UPDATE`), so these checks hold under concurrency.

The starter chart is the product's own example (see ADR 16). It is not Colombia's PUC nor any
official catalogue.

## Consequences

- A broken chart cannot be written, by the API or by any later code: the database refuses it.
- Organizations cannot create four-digit codes; their codes grow with the depth of the tree.
- Closing an account that holds a balance must be refused once balances exist.
- The rules live in the migration as much as in Java; changing one means changing both.
