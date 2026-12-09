# 70. Every fact leaves through a transactional outbox, published by polling

[Español](../es/adr/0070-transactional-outbox-by-polling.md)

- Status: accepted
- Date: 2026-11-27

## Context

Every fact of the ledger (each line of an entry, each change of a hold, each step of a payment, a return, a refund or a
payout) must leave as an event to Apache Kafka. No fact may commit without its event, and no event may exist without its
fact; a transaction that fails must leave nothing. No transaction that moves money may wait for Kafka.

## Considered options

1. Publish to Kafka from the request, after the commit (or before it).
2. Change data capture: read PostgreSQL's write-ahead log and turn row changes into events.
3. A transactional outbox: write the event into a table in the transaction of its fact, and let a relay publish the
   table by polling, `FOR UPDATE SKIP LOCKED`.

## Decision

Option 3. A piece of the common module, `Outbox`, writes each event in the caller's transaction, which must exist and be
a writing one; it is the only way a module publishes anything, and no module talks to Kafka: only the relay does. The
event is stored whole (envelope and body, ADR 71) as it is published, with its position (the order it was written), its
lane (ADR 74), its trace context and a published mark. The table is insert-only except for that mark, set once; the
purge deletes what was published longer ago than a week (`ledger.events.outbox.retention`). A migration may write events
through `common.append_event`, the same row the code writes.

## Consequences

- An event and its fact commit or roll back together: a refused request leaves no event, and a committed fact always
  has one. Delivery is at least once, never exactly once: a relay that dies between publishing and marking publishes
  again (ADR 74), and consumers absorb copies (ADR 76).
- What it costs: every fact writes one more row (one per line for entries), the relay polls the table every 200 ms when
  idle, and events reach Kafka a little after their commit, never before. Change data capture would avoid the extra
  rows but needs a connector, replication slots and a decoder outside the code, and would publish row changes rather
  than facts with their meaning.
- The outbox grows while Kafka is away (ADR 75) and shrinks with the purge.
