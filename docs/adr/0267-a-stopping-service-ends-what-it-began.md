# 267. A service that stops ends what it began with its events

[Español](../es/adr/0267-a-stopping-service-ends-what-it-began.md)

- Status: accepted; amends [ADR 74](0074-the-relay-keeps-the-order-of-each-key.md) and [ADR 76](0076-consumers-with-an-inbox-and-manual-commits.md)
- Date: 2026-12-07

## Context

Each change of version stops an instance of the API and one of the worker, with an orderly stop, and the rehearsal of the
changes counted events delivered twice around it. Nothing was applied twice: the inbox found them applied already (ADR
76). But an orderly stop should repeat nothing, and two places did:

- **The relay** was interrupted as soon as the stop came. A round waiting for Kafka to confirm what it had sent gave up at
  once, so events Kafka had already written stayed unpublished, and another relay sent them again.
- **A consumer** was woken up as soon as the stop came. The wake-up also made the commit of its offset fail when it arrived
  after the events had been applied, so up to a read of them, 200 at most, were read again by the next instance.

## Considered options

1. Leave it: at least once is what Kafka promises, and the inbox absorbs it.
2. Give each a moment to end what it began, and only then give up.

## Decision

Option 2. A relay told to stop begins no new round, and its round under way has as long as a round may wait for Kafka
(20 s) before it is interrupted. A consumer woken up while it commits commits again once, for five seconds at most, then
stops.

## Consequences

- An orderly stop no longer repeats events for these two causes. One with Kafka away, or a process killed outright, still
  may, and the inbox still absorbs it.
- The relay's part of an orderly stop of the API takes as long as Kafka takes to confirm what was sent, milliseconds when it
  is well and some 25 s at most when it does not answer; the requests under way end after it. A container of the product has
  40 s to stop in compose and 50 in the cluster.
