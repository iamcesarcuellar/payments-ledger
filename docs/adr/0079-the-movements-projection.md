# 79. The movements projection: keyed rows, balances added up when read, freshness checked against the ledger, and a fingerprint

[Español](../es/adr/0079-the-movements-projection.md)

- Status: accepted
- Date: 2026-11-27

## Context

An account's movements, each with the balance after it, and the summary of a period, are read from a projection that a
consumer builds from the movements topic. Events may arrive twice, late (from a retry topic) or out of order between
partitions; the projection must end the same, must be rebuilt identical byte for byte, and its answers must say how up
to date they are.

## Considered options

1. Store each movement with its running balance, computed as it arrives.
2. Store each movement as the event said, keyed by entry and line, and add balances up when they are read.

## Decision

Option 2, in `ledger.movements` (the ledger module's schema; derived data, with no foreign key to the ledger's tables).

- **Rows.** Entry, line, organization, account, side, amount, currency, entry kind, origin, reversed entry, instant and the
  event's identifier: nothing the consumer computes, so the rows are a function of the set of events.
- **Reads.** Newest first by entry and line, paged by cursor; the balance after the page's newest movement is the sum of
  every movement up to it, and each one below subtracts its own. A period's summary adds the movements before it and
  within it. Who may see entries may see movements.
- **Freshness.** Each answer reads, in one snapshot, the projection's debits and credits of the account and the account's
  turnover in the ledger: the projection only holds movements of committed entries, so when they are equal it shows
  every movement the ledger had (`complete`, at `checkedAt`); otherwise it shows every movement recorded before the oldest
  line it lacks (`upToDate`). It also says whether it is being rebuilt.
- **Seeded.** The migration that brought events wrote the movements of every entry recorded until then into the outbox,
  in order, so the projection is complete from the first day.
- **Fingerprint.** One line of text per movement, in the order of entries and lines and with fixed formats, joined by
  line feeds, and the SHA-256 of that; optionally only the movements of entries recorded before an instant, so that a
  rebuild with payments arriving can be compared on its past.

## Consequences

- Repeated, late and reordered events leave the projection as if each had come once, in order; a rebuild gives the same
  fingerprint.
- What it costs: every page and summary adds up the account's history (an index scan of its movements), and freshness
  reads the account's ledger balance; for accounts with very many movements a checkpointed running balance will be
  needed. The worker measures, every few seconds, how many ledger lines the projection lacks, over the whole
  ledger.
