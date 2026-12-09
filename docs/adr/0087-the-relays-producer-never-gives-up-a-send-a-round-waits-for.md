# 87. The relay's producer never gives up a send while a round waits for it

[Español](../es/adr/0087-the-relays-producer-never-gives-up-a-send-a-round-waits-for.md)

- Status: accepted; amends [ADR 74](0074-the-relay-keeps-the-order-of-each-key.md); amended by [ADR 137](0137-a-lane-stops-at-an-event-refused-for-good.md)
- Date: 2026-11-27

## Context

A round of the relay (ADR 74) sends a lane's oldest events, waits for Kafka's confirmations and marks published the
prefix confirmed; the rest is sent again, in order, in a later round. The producer gave up a send after 15 s (its
delivery timeout) while the round waited 20 s for confirmations. In that gap an idempotent producer may give up a batch
of a partition and then have a later batch of the same partition confirmed: the round marks nothing after the first
event not confirmed, sends it again later, and a consumer sees an event of a key for the first time after a later event
of the same key, which ADR 74 says does not happen.

## Considered options

1. Leave the timeouts as properties and document that the delivery timeout must exceed the round's wait.
2. Derive the producer's delivery timeout from the round's wait and from how long closing the producer may take, so the
   relation holds whatever property someone changes, and check the properties it is derived from at start.
3. Wait for every send to be confirmed or given up by the producer, however long that takes.

## Decision

Option 2. While a round waits for confirmations, the producer gives up no send.

- **The rule.** The producer's delivery timeout is not a property: it is `confirm-limit + close-limit + 1 s` (23 s with
  the defaults of 20 s and 2 s). A round counts its wait from its first send, the earliest instant any of its sends can
  time out from; a round that stops waiting without every confirmation ends its producer within `close-limit`, before
  any send could expire, and the next round, with a new producer, sends again from the first event not confirmed.
- **At start.** `confirm-limit` must be at least the producer's request timeout (5 s) and `close-limit` positive, or the
  API does not start; the relay logs the two times and the delivery timeout derived from them.
- **What the rule does not cover.** A batch Kafka refuses for good (a record too large, a record Kafka cannot take) while
  it takes a later batch of the same partition: the round marks the prefix before the refused event, and the later
  events of that key are already in the topic when the refused one is sent again. For that key there is no order
  guarantee: its first appearances may come out of order.

## Consequences

- With Kafka slow or away, the first appearance of each key's events in its topic follows the order they were written.
- What it costs: a round whose Kafka is slow holds its lane up to the wait plus the close before its events go out again
  with a new producer; copies of events in flight when the producer closed may still reach the topic, after the events
  before them, and the inboxes absorb them (ADR 76). Option 1 leaves the order to whoever edits a property; option 3
  would hold a lane for as long as the producer keeps retrying.
