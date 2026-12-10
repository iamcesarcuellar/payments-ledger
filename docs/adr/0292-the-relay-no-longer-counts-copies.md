# 292. The relay no longer counts the copies it sends

[Español](../es/adr/0292-the-relay-no-longer-counts-copies.md)

- Status: accepted; amends [ADR 74](0074-the-relay-keeps-the-order-of-each-key.md) and [ADR 84](0084-lock-order-with-events-and-webhooks.md)
- Date: 2026-12-10

## Context

Before sending a round, the relay wrote down, in a transaction of its own, the last position it was about to send of the
lane (`common.outbox_sent`); an unpublished event at or below that mark was counted in
`ledger.events.outbox.republished` as a copy sent again ([ADR 74](0074-the-relay-keeps-the-order-of-each-key.md)).

The mark says how far a lane was sent, not which events were. Positions are taken when an event is written and become
visible when its transaction commits, so an event can commit after a later one of its lane was already sent: it was
never sent, and the relay counted it as a copy. No dashboard, alert or experiment read the counter; the experiments that
show each event has one effect count the records in the topics.

## Considered options

1. Count the copies exactly: a column on each event with the times it was sent, written before every send.
2. Keep the mark and say in the catalogue that the counter overcounts.
3. Take the counter away, and with it the mark the relay wrote for it.

## Decision

Option 3. The relay counts what Kafka confirmed (`ledger.events.outbox.published`), and no longer writes
`common.outbox_sent`. The table stays, read by nobody: the version that came before writes it while a change of version
runs both, and a migration does not take a table from under a version still running
([ADR 227](0227-every-migration-leaves-the-version-before-working.md)). Option 1 would add a write to every event of the
money path for a figure nobody reads.

## Consequences

- One write fewer, in its own transaction, before every round of the relay.
- A copy sent again is still absorbed by the consumers' inboxes, and still shows in the topics, where the experiments count
  it.
- The signals' catalogue no longer lists the counter.
