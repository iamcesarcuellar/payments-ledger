# 175. Personal data is not encrypted field by field

[Español](../es/adr/0175-personal-data-is-not-encrypted-field-by-field.md)

- Status: accepted
- Date: 2026-12-02

## Context

The product keeps personal data: the names and identity documents of wallet holders, the bank accounts and documents
of the holders that payouts go to, the payment keys of wallets (a mobile number, an e-mail address or a document), the
names and accounts of payers as the rail's messages bring them, and the names and e-mail addresses of members
(`docs/security/data.md` lists every table). Whoever reads the database, or a copy of it, reads all of it. The secrets
the product must read are sealed by the application since ADR 173; the same could be done to each personal field.

## Considered options

1. Encrypt each personal field with the application's key, as the secrets are.
2. Encrypt each person's fields with a key of that person's, so that destroying the key erases the person, in backups
   too.
3. Keep the fields as they are, rely on the encryption of the storage that whoever operates the product provides, and
   show them masked at the API and in the panel.

## Decision

Option 3, in this version, for three reasons.

- The product looks these values up and keeps them unique: a payment key is resolved by its exact value, a payout
  destination is one per wallet, bank and account, and the batch files and the rail's messages must carry them whole.
  Encrypted fields would need a blind index for every lookup and every unique rule, and a change to every query that
  reads them.
- The key would live where the database's password lives, in the configuration of the same services: who reads one
  reads the other. Field encryption is worth its cost when the key is kept apart, in a key service with its own access
  rules and audit, which belongs to the infrastructure and is not part of this version.
- What lowers the exposure today is cheaper and covers more: the fields leave masked at the API and in the panel,
  whole only with a permission of their own (ADR 180); no log carries them (ADR 179); the simulator's database role
  cannot read them (ADR 176); and the entries of the ledger carry none, so the ledger never has to change to correct or
  erase a person (`docs/security/data.md`).

What would change the decision: a database or backups handled by people who must not see the data; a client's or a
regulator's demand for encryption of the fields themselves; or a key service at hand. With a key service, option 2
would also give a way to erase a person from backups that cannot be edited.

## Consequences

- Encryption at rest of the database, its volumes and its backups is the operator's to provide, with the rest of what
  a real operator must add (`docs/security/threat-model.md`).
- Who can read the database or a backup can read the personal data; who can only use the API or the panel sees it
  masked, unless given the permission to see it whole.
