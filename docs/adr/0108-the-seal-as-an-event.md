# 108. Each seal leaves as an event, keyed by its organization, in a topic that never expires

[Español](../es/adr/0108-the-seal-as-an-event.md)

- Status: accepted; amends [ADR 71](0071-event-catalogue-topics-and-keys.md) and [ADR 78](0078-fact-topics-never-expire-projections-rebuilt-by-replay.md)
- Date: 2026-11-27

## Context

A chain of fingerprints kept only in the database can be rewritten whole by whoever controls the database. A copy of the
last fingerprint outside it is what makes such a rewrite visible.

## Considered options

1. Nothing outside the database.
2. A signature or a timestamp from a third party.
3. The seal as an event of the outbox, in a topic of its own that never expires.

## Decision

Option 3. Every seal writes `seal.created`, version 1, through the outbox in the transaction that makes it (ADR 70), into
`ledger.seals.v1` (3 partitions, never expiring like every topic of facts, ADR 78), keyed by the organization: the one key
that is not an account, so that the seals of an organization stay in one partition, in the order of their numbers. The body
carries the number, the previous number, the format version, when and by whom, the counts, the first and last entry, the
totals, `entriesSha256`, `previousSha256` and `sha256`. No consumer of the stack reads it and no webhook takes it; its
schema is in docs/events.

## Consequences

- The last fingerprint of every chain is kept twice, in the database and in Kafka; one seal, one event.
- What it costs: a copy only helps if someone compares it; the verification of this version recomputes the chain from the
  database and does not read the topic.
