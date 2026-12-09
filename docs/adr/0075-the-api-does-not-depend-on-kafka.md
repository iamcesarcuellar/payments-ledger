# 75. The API does not depend on Kafka

[Español](../es/adr/0075-the-api-does-not-depend-on-kafka.md)

- Status: accepted
- Date: 2026-11-27

## Context

Money must keep moving while Kafka is away: an incoming payment must be credited, a payout requested, an entry
recorded. The API starts with the rest of the stack, and Kafka may start later or stop.

## Considered options

1. The API's readiness includes Kafka, and it starts only once Kafka answers.
2. The API writes events to the outbox only; the relay runs on threads of its own, creates its producer and declares its
   topics when it can, and the API's health leaves Kafka out.

## Decision

Option 2. Nothing on a request's path touches Kafka: requests write the outbox in their transaction (ADR 70) and answer.
The relay starts with the API, makes its producer and declares the topics on its first round (ADR 78), and when Kafka is
away it logs that once, backs off up to 30 s and keeps trying; the events wait in the outbox, which the gauges
`ledger.events.outbox.pending` and `.oldest.age` show growing, and the relay empties it when Kafka is back. The API's
readiness includes only its database; compose starts it without waiting for Kafka. The worker, which consumes, keeps
Kafka in its readiness.

## Consequences

- Payments, payouts and entries go on while Kafka is down, and their events reach the consumers once it is back.
- What it costs: projections and webhooks fall behind while Kafka is away (the movements' answers say how far, ADR 79),
  and the outbox must hold everything written meanwhile.
