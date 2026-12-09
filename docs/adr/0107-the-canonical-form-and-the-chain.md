# 107. A fixed canonical form, versioned, and one chain per organization

[Español](../es/adr/0107-the-canonical-form-and-the-chain.md)

- Status: accepted
- Date: 2026-11-27

## Context

A seal must cover every field of every entry and line it holds, so that any change is visible, and the fingerprints must
be computed the same way for good. Organizations seal at different rates and must never wait for one another.

## Considered options

1. The JSON of the entry as the API answers it.
2. A fixed text form, with a version, computed by the ledger.
3. One chain for the whole database.

## Decision

Option 2, with one chain per organization.

- **An entry's canonical form, version 1**: UTF-8 text, one field per line, ended by a line feed, in this order:
  `ledger-entry/1`, then `id`, `organization`, `kind`, `description` (as a JSON string literal), `line_count`,
  `recorded_at` (UTC, milliseconds), `recorded_by`, `origin_type`, `origin_id`, `reverses` (empty when absent), and one
  `line=number|account|currency|side|amount` per line, by line number. Its SHA-256 is the entry's digest.
- **A seal** keeps the digests of its entries in identifier order, their SHA-256 (`entries_sha256`), its number, when and
  by whom it was made, how many entries and lines it covers, its first and last entry and its totals per currency. Its
  chained fingerprint is the SHA-256 of its own canonical form: `ledger-seal/1`, `organization`, `number`, `previous` (the
  fingerprint of the seal before, empty for the first), `sealed_at`, `sealed_by`, `entry_count`, `line_count`,
  `first_entry`, `last_entry`, one `total=currency|debits|credits` per currency in order, and `entries_sha256`.
- The database checks what it can: the length of the digests, that `entries_sha256` is the SHA-256 of the digests, that
  numbers follow from 1 and that each seal names the fingerprint of the one before; seals, their totals and their
  members are only ever inserted.
- A change of form is a new version, never an edit: each seal says the version it was made with.

## Consequences

- Any change to a sealed entry, a line, or a seal's own fields changes a digest the chain depends on.
- Organizations never wait for one another, and a chain is verified alone.
- What it costs: the canonical form is code that must never change for version 1; seals keep every entry's digest (32
  bytes each), which is what lets a verification name the entry that changed.
