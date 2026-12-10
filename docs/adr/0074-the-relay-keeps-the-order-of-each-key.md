# 74. The relay keeps each key's order: lanes held while published, the confirmed prefix marked

[Español](../es/adr/0074-the-relay-keeps-the-order-of-each-key.md)

- Status: accepted; amended by [ADR 87](0087-the-relays-producer-never-gives-up-a-send-a-round-waits-for.md), [ADR 137](0137-a-lane-stops-at-an-event-refused-for-good.md), [ADR 267](0267-a-stopping-service-ends-what-it-began.md) and [ADR 292](0292-the-relay-no-longer-counts-copies.md)
- Date: 2026-11-27

## Context

Two relays polling with `FOR UPDATE SKIP LOCKED` row by row would each take a different slice of the outbox, and the
later events of an account could reach Kafka before its earlier ones. A send that fails in the middle of a batch, or a
relay that dies between sending and marking, must not reorder an account's events either.

## Considered options

1. One active relay, elected through a database lock; the others wait.
2. Lanes: every event of a key falls in the same lane, and one relay at a time publishes a lane, oldest event first.
3. Kafka transactions around each batch, with the outbox marked afterwards.

## Decision

Option 2.

- **Lanes.** The outbox's lane is a column the database computes from the key (its last byte, of a UUID version 7,
  modulo 8). Each round claims one lane that has pending events with `FOR UPDATE SKIP LOCKED` on `common.outbox_lanes`,
  the longest-unclaimed first, and holds it, with its events, in one transaction while it publishes; no other relay takes
  that lane until the round ends. No other table points at the lanes, so writing an event never waits for a relay.
- **In order.** The round sends the lane's oldest events by position through one idempotent producer (acknowledged by
  every in-sync replica, at most five requests in flight), so Kafka writes each partition in the order sent. It waits
  for every confirmation and marks published the events before the first one not confirmed; the rest stay unpublished and
  go out again, in order, in a later round, after the producer is made anew.
- **Bounded.** The producer's timeouts (5 s per request, 15 s per delivery, 5 s blocked waiting for a topic's metadata)
  and a 20 s wait for confirmations bound a round. A round stops sending at the first event the producer refuses at once,
  so Kafka away costs it one blocked send, not one per event. The round's transaction sets
  `idle_in_transaction_session_timeout` (60 s) so that a relay that hangs lets its lane go.
- **Copies counted.** Before it sends, a round notes the last position it sends (`common.outbox_sent`), in a transaction
  of its own: an event at or below that mark that is still unpublished is being published again, and counts in
  `ledger.events.outbox.republished`.

## Consequences

- The events of a key leave in the order they were written, with any number of relays and after any crash; after a
  crash a consumer may see an event again after the events that followed it, which the inbox absorbs (ADR 76).
- What it costs: a lane is published by one relay at a time, so throughput is bounded by eight lanes; a lane's slow
  round delays every key in it; a round holds a database connection while Kafka confirms. Option 1 would bound it to one
  relay; option 3 would add Kafka transactions and still need the outbox's mark.
- Not checked on a stack of one instance: two relay instances publishing at once, and another relay taking over the lane
  of a round the hold limit cut.
- Amended by ADR 87: the producer's delivery timeout is derived from the round's wait and the producer's close, so the
  producer never gives up a send while a round waits for it. What that rule does not cover is written there as what it
  is: a batch Kafka refuses for good while it takes a later batch of the same partition leaves that key without an order
  guarantee.
