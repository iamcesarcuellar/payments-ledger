# 26. Accounts and the ledger meet through what accounts declares

[Español](../es/adr/0026-accounts-and-ledger-seams.md)

- Status: accepted
- Date: 2026-11-26

## Context

The ledger depends on accounts and identity; accounts must not depend on the ledger. Yet accounts needs
the ledger's balances (to show them, and to refuse closing an account that holds money), and the ledger
needs a balance row for every posting account from the moment it exists. Each module reads and writes
only the tables of its own schema; a foreign key into another schema is allowed.

## Considered options

1. Accounts depends on the ledger, or the two modules read each other's tables.
2. Copies kept in sync after commit (events handled in their own transactions).
3. Interfaces and a fact declared by accounts, implemented and answered by the ledger inside the same
   transaction, as in ADR 16.

## Decision

Option 3.

- `AccountDirectory` (accounts implements it): the ledger reads the status, kind and currency of the
  accounts an entry names, and their names for its answers.
- `AccountBalances` (the ledger implements it): balances of posting accounts, totals per group, and
  `lockForClosing`, which accounts calls after locking an account and before closing it.
- `PostingAccountOpened` (accounts publishes it in the transaction that writes any posting account: of
  the starter chart, of the organization's own or of a wallet): the ledger opens the account's balance
  row there. Accounts are written in one place, `AccountOpener`. Migration V003 opened the rows of the
  accounts that existed before it.
- The balance row refers to its account with a composite foreign key on organization, account, currency
  and origin, so its copy of those can never disagree.

## Consequences

- No module reads another's tables, and the dependency between them goes one way.
- Accounts compiles without the ledger, but runs only where an `AccountBalances` exists (the API).
- The normal side, parent and constraint copied into the balance row are checked by code when the row
  is written, not by a foreign key.
