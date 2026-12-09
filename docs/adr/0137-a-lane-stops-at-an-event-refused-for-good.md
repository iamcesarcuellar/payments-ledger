# 137. A lane of the outbox stops at an event Kafka refuses for good

[Español](../es/adr/0137-a-lane-stops-at-an-event-refused-for-good.md)

- Status: accepted; amends [ADR 74](0074-the-relay-keeps-the-order-of-each-key.md) and [ADR 87](0087-the-relays-producer-never-gives-up-a-send-a-round-waits-for.md)
- Date: 2026-11-28

## Context

The relay marks published only the prefix of a lane that Kafka confirmed (ADR 74), and a round stops at the first event
the producer refuses at once (ADR 87). An event that Kafka refuses for good (a record too large, or not a valid record)
was sent again in every round, and everything after it in its lane with it: the lane never moved again, and the events
after the refused one reached the topic again and again, ahead of it.

## Considered options

1. Keep sending the lane in every round.
2. Skip the refused event and go on with the lane.
3. Stop the lane at the refused event, say so, and wait for someone to fix the cause.

## Decision

Option 3. When the first event of a round that failed was refused for good (`RecordTooLargeException`,
`RecordBatchTooLargeException`, `InvalidRecordException`, `SerializationException`), the relay stops its lane in the
round's transaction: `common.outbox_lanes` keeps when, which event and why (V038). No relay claims a stopped lane; the
other lanes go on. The relay logs the stop once as an error and the gauge `ledger.events.outbox.lanes.stopped` counts
the stopped lanes; the outbox's oldest pending event keeps ageing, which the system's health shows. Once the cause is
fixed, an operator clears the stop (the three columns back to NULL) and the lane goes on from the refused event, in
order. Errors that may pass (retriable ones, timeouts) and errors of a whole topic or connection (authorization, an
unknown topic) do not stop a lane: they hold back every later event as well, so the lane's order is not at stake.

Option 2 would lose a fact for every consumer, and the projections would no longer match the ledger.

## Consequences

- A refused event costs one lane, an alert and an operator's action, never a fact or an endless stream of copies.
- What is not shown without a broker: with Kafka's real producer, whether a later event of the same key, sent in the
  same round before the refusal came back, reaches the topic ahead of the refused one. The tests show the relay's side
  only; the real producer and broker are tested in real containers.
