# 78. Topics of facts never expire, and projections are rebuilt by reading them again

[Español](../es/adr/0078-fact-topics-never-expire-projections-rebuilt-by-replay.md)

- Status: accepted; amended by [ADR 108](0108-the-seal-as-an-event.md)
- Date: 2026-11-27

## Context

A projection is derived data: a bug in it, or a new projection, must be fixed or built from the facts themselves. The
broker creates no topic on its own (`auto.create.topics.enable` is off), so topics are declared by code.

## Considered options

1. Expire topics after some days and rebuild projections from the ledger's tables.
2. Compact topics by key.
3. Keep topics of facts for good, and rebuild a projection by reading its topic from the start.

## Decision

Option 3. The relay declares the topics of facts before it publishes (six partitions, one replica on the local stack,
`min.insync.replicas` as configured) with `retention.ms` and `retention.bytes` at -1 and `cleanup.policy=delete`: nothing
is removed by time or size, and compaction would drop all but the last event of an account. The worker declares its
retry topics (kept a week) and its failed topics (kept for good). Rebuilding the movements projection
(`make projection-rebuild`, ADR 83) runs on its consumer's own thread once it holds every partition: it commits the start
of the topic, then deletes the projection and forgets its inbox in one transaction, then reads the topic again; the
projection reads as rebuilding until the consumer reaches the end offsets the topic had when it went back, which are kept
in the projection's state so that a restart goes on with them. Answers keep coming meanwhile, saying the projection is
rebuilding and how up to date it is (ADR 79).

## Consequences

- A projection can be deleted and rebuilt at any time, with the same result (its fingerprint, ADR 79).
- What it costs: disk grows with every fact for good — about one record of 0.5 to 1 KB per movement, hold change or step,
  times the replicas — and a rebuild reads all of it; during a rebuild the projection shows only part of the past.
- A rebuild needs every partition in one worker; with several workers it waits until one holds them all.
