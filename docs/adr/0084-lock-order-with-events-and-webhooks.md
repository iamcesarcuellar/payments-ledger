# 84. One lock order with the outbox, the inbox and webhooks

[Español](../es/adr/0084-lock-order-with-events-and-webhooks.md)

- Status: accepted; amends [ADR 66](0066-lock-order-with-payouts-and-refunds.md); amended by [ADR 99](0099-lock-order-with-reconciliation.md) and [ADR 292](0292-the-relay-no-longer-counts-copies.md)
- Date: 2026-11-27

## Context

Every transaction that records a fact now writes the outbox; the relay holds a lane while it publishes; consumers write
the inbox with their effect; webhooks lock destinations and deliveries from the API, the consumer and the sender.

## Considered options

1. Take the new locks wherever each path needs them, and retry deadlocks.
2. ADR 66's order, with the new rows placed so that no money path ever waits for them.

## Decision

Option 2, in READ COMMITTED.

- **Outbox rows are new rows** (the last place of ADR 66): an event is inserted after its fact's locks, and nothing on a
  money path locks an outbox row or a lane. The relay locks one lane (`FOR UPDATE SKIP LOCKED`), then that lane's
  pending events; its note of what it sent (`common.outbox_sent`) is written in a transaction of its own; the purge
  deletes published events with `SKIP LOCKED`. No table points at the lanes, so writing an event never waits for a relay.
- **Inbox rows** are written first in a consumer's transaction, before its effect; two copies of an event meet on the
  inbox's key, and the second waits for the first.
- **Webhooks.** A destination's row is locked `FOR NO KEY UPDATE`, then its deliveries `FOR UPDATE`: by pausing, resuming,
  disabling, rotating, resending and recording an attempt. The consumer only inserts deliveries (key-sharing the
  destination, which that lock never blocks); the sender takes due deliveries with `FOR UPDATE SKIP LOCKED` and reads
  their destinations without a lock. No webhook path takes a lock of the money path.

## Consequences

- No deadlock between events, consumers, webhooks and everything ADR 66 orders, by construction.
- Kafka, a relay or a destination that is slow never makes a money transaction wait.
- New code that locks these rows follows the order.
