# 15. Wallets are ledger accounts: one per holder and currency, numbered by a per-organization counter

[Español](../es/adr/0015-wallets-are-ledger-accounts.md)

- Status: accepted; amended by [ADR 134](0134-rules-the-database-takes-over.md)
- Date: 2026-11-26

## Context

Customers and merchants of an organization hold money in wallets. Their balances must obey the same
rules as any other balance (never below zero, every entry balanced) and appear in the same trial
balance. There may be hundreds of thousands of wallets per organization, created concurrently by the
organization's own systems, which identify each holder by a reference of their own.

## Considered options

1. Wallets as a separate balance store, mirrored into the ledger by a summary account.
2. One ledger account per wallet, coded with a global sequence or with random characters.
3. One ledger account per wallet, coded from a counter that belongs to the organization's chart.

## Decision

Option 3. A holder is a customer or a merchant with a name and an external reference that is unique
inside the organization. A wallet joins one holder to one posting liability account in one currency
(at most one per holder and currency), placed in the customer or merchant wallet group, with the
`non_negative` constraint. The wallet's status is its account's status: closing the wallet closes
the account, and wallet accounts are changed only through their wallet. Wallet, holder and account
are written in one transaction; composite foreign keys make the wallet's account a wallet account of
the same organization and currency.

The account code is the group's code and the next number of the organization's chart counter
(`2100.0000001`). The counter row is taken first, so wallet creations of one organization run one
after another: they never collide on a code, and a repeated request for the same holder and
currency always finds the first one and answers 409 `wallet-already-exists` with its identifier.
The idempotency header of the API will cover these writes as well.

## Consequences

- Wallet balances are ledger balances: no reconciliation between two stores is ever needed.
- A global sequence would have revealed how many wallets all organizations hold together; the
  per-organization counter reveals nothing outside the organization, and leaves no gaps on rollback.
- Wallet creation is serialized per organization for the length of a short transaction. Bulk
  onboarding of one organization is bounded by that; payments never take the counter.
- Every wallet account has a wallet only because both are created together; the database does not
  yet check that no wallet account lacks its wallet.
