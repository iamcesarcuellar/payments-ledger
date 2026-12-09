# 76. Consumers apply each event once: an inbox in the effect's transaction, offsets committed by hand

[Español](../es/adr/0076-consumers-with-an-inbox-and-manual-commits.md)

- Status: accepted; amended by [ADR 260](0260-a-reads-events-are-applied-in-one-transaction.md), [ADR 267](0267-a-stopping-service-ends-what-it-began.md) and [ADR 270](0270-a-consumer-that-dies-gives-up-its-partitions-after-15-seconds.md)
- Date: 2026-11-27

## Context

Kafka delivers at least once: the relay may publish an event again (ADR 74), a consumer may die after its effect and
before its commit, and a rebalance may hand a partition over mid-batch. Each event must still have one effect in each
consumer, and a late or repeated event must not damage what a consumer built.

## Considered options

1. Commit offsets automatically and make every effect idempotent on its own.
2. Kafka's transactions, with the effect written to Kafka as well.
3. An inbox per consumer in the database: the effect and the event's mark in one transaction, the offset committed by
   hand after it.

## Decision

Option 3. Each consumer is a group (`ledger.<consumer>`) with its inbox in `common.inbox` (consumer, event). The worker
reads a record, continues the trace the record carries (ADR 70), and in one transaction marks the event and applies its
effect; an event already marked has no effect. Offsets are committed by hand once the partition's records of a poll are
done; a worker that dies before the commit reads them again, and the inbox absorbs them. What a consumer does is a
function of the set of events it has received, not of their order: the movements projection keys each movement by its
entry and line and adds balances up when they are read (ADR 79); webhooks create one delivery per event and destination
(ADR 81). So a retry that arrives late changes nothing that came after it.

## Consequences

- Each event has one effect in each consumer, whatever Kafka repeats; delivery remains at least once.
- What it costs: one more row per event and consumer; the inbox of a projection is forgotten when it is rebuilt (ADR 78),
  and nothing prunes the others yet; one thread per group in each worker.
