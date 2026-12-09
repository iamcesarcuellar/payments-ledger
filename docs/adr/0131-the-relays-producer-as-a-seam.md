# 131. The relay's producer is given to it, not built by it

[Español](../es/adr/0131-the-relays-producer-as-a-seam.md)

- Status: accepted
- Date: 2026-11-28

## Context

The outbox relay (ADR 74) built its Kafka producer and created its topics itself. Its rules (lanes, marking the prefix
that Kafka confirmed, stopping a round at the first refusal) could then be tested only against a real broker, and a
refusal or a late confirmation could not be produced on demand.

## Considered options

1. Test the relay only against a real broker.
2. Give the relay a supplier of producers and an action that ensures the topics.

## Decision

Option 2. The relay receives a `Supplier<Producer<byte[], byte[]>>` and a `Consumer<List<Topic>>`; the API's
configuration passes the real ones, built from its settings, so the service behaves as before. The tests pass a producer
that refuses some sends at once and confirms others late, and check the relay's order and marking with several relays at
once.

## Consequences

- The relay's rules are tested without a broker, with failures chosen by the test.
- The real producer's own behaviour (idempotence, acknowledgement by all replicas) is still tested against a broker.
