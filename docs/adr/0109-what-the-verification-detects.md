# 109. What the verification detects, and what it does not

[Español](../es/adr/0109-what-the-verification-detects.md)

- Status: accepted
- Date: 2026-11-27

## Context

A seal is worth what its verification checks, and its limits must be stated plainly.

## Considered options

1. Check only the last fingerprint.
2. Recompute everything from the entries as they are now, seal by seal, and name each finding.

## Decision

Option 2. A verification reads one organization in one snapshot and, for each seal in order, recomputes: that its number
follows the one before and that it names that seal's fingerprint (`chain_broken`); its digest of digests and its chained
fingerprint from its own fields (`seal_altered`); each entry's digest from the entry and its lines as they are now
(`entry_changed`, or `entry_missing` when the entry is gone); its totals (`totals_changed`); the entries the database places
in it against those it lists (`entry_extra`, `entry_unplaced`); and that the chain's head names the last seal
(`head_mismatch`). It answers the first seal that does not match and every finding (up to 100). An entry sealed after the
seal before its own was made by more than `ledger.seals.late-entry-margin` (a minute) is a warning, not a mismatch.

`make seals-verify` runs it in the worker's container over every organization (or one, `ORGANIZATION=<id>`), prints the
result and ends with an error when anything does not match (ADR 83); `GET /api/v1/seals/verification` verifies the active
organization for owners and admins.

What it is: evidence of alteration. It shows later that a sealed entry did not change. It does not prevent changing it, it
is not a digital signature, it carries no third party's timestamp nor any external anchor, and it does not detect someone
who controls the database, rewrites the whole chain and is not faced with a copy of the last fingerprint (the copy of ADR
108 is what faces them).

## Consequences

- A changed amount, account, description or actor, a deleted or added entry, or an edited seal is named with its seal and
  its entry.
- What it costs: verifying reads every sealed entry of the organization; entries not sealed yet are reported as waiting,
  not verified.
