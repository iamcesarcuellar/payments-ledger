# 106. Seals by membership, not by ranges

[Español](../es/adr/0106-seals-by-membership-not-by-ranges.md)

- Status: accepted
- Date: 2026-11-27

## Context

The ledger is sealed in lots so that it can be shown later that a sealed entry did not change. Entries are numbered by the
instant they hold their locks (ADR 21) and commit a moment later, in any order: an entry with an older identifier may
commit after one with a newer identifier. A lot defined by a range of identifiers would leave out an entry that commits
after its range was sealed.

## Considered options

1. Seal ranges of identifiers up to an instant some seconds in the past.
2. Seal what each transaction sees and no seal holds yet, whatever the identifiers.

## Decision

Option 2. A seal is one short transaction of the organization: it inserts the organization's chain head if missing and
locks it (`FOR UPDATE`, taken only by sealers), then takes the entries of the organization that no seal holds and that its
statement sees, oldest identifier first, at most `ledger.seals.max-entries` (1000; the database caps a seal at 5000). An
entry that commits later is taken by the next seal. A row per entry in `ledger.sealed_entries`, whose key is the entry,
places it in one seal and only one; a deferred check makes the seal hold exactly the entries it lists, with their lines,
and totals that are what those lines move. Seal numbers are consecutive within the organization: each seal names the one
before it and that seal's fingerprint through a foreign key. Two sealers of one organization take turns on the head, so
they never number two seals alike nor place an entry twice.

The worker's job (`ledger.seals.sealing.interval`, 10 seconds) seals every organization with entries waiting, as the
system actor; owners and admins seal at once through the API. Without new entries no seal is made. Sealing reads entries
and lines without locking them and takes no lock of the money path (ADR 111).

## Consequences

- No entry is left out for committing out of order, and none is sealed twice; the database guarantees the second.
- What waits for a seal, and since when, is measured and shown (`ledger.seals.entries.waiting` and its oldest age, and
  `GET /api/v1/seals/status`).
- What it costs: finding what waits is an anti-join of the organization's entries with the sealed ones, done at every
  run; an entry is sealed some seconds after it commits, never in its own transaction.
