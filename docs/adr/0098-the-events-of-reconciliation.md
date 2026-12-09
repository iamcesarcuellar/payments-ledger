# 98. The facts of reconciliation leave as events of a topic of their own, keyed by the clearing account

[Español](../es/adr/0098-the-events-of-reconciliation.md)

- Status: accepted; amends [ADR 81](0081-webhooks.md)
- Date: 2026-11-27

## Context

Every fact of the ledger leaves as an event (ADR 70, 71). Reconciliation adds facts: files received, rejected and
reconciled; differences opened and closed; adjustments proposed, approved, rejected and withdrawn. Other systems may want
them through webhooks; their order must be stated; notes may name people.

## Considered options

1. Put them in the payments topic.
2. A topic of their own, `ledger.reconciliation.v1`, keyed by the organization's rail clearing account.

## Decision

Option 2, six partitions, kept for good like the other topics of facts. Types (version 1): `settlement_file.received`,
`settlement_file.rejected`, `settlement_file.reconciled`, `reconciliation_difference.opened`,
`reconciliation_difference.closed` (with how: adjusted, late or reversed, and the proposal it cancelled),
`reconciliation_adjustment.proposed`, `.approved`, `.rejected` and `.withdrawn`. Each is written through the outbox in the
transaction of its fact; their bodies carry identifiers, statuses, types, references and amounts, never a note. They are
offered to webhooks. Adjusting entries need nothing of their own: their lines leave as `movement.recorded`, like every
entry's.

- **Order.** Every transaction that writes these events holds the organization's reconciliation row (ADR 99), so the
  events of one organization come out in the order their transactions wrote them, within the topic. There is no order
  between them and the movements or the payments of the same operations, which are other topics.

## Consequences

- A subscriber learns of differences and decisions as they happen, and can follow one organization's reconciliation in
  order.
- What it costs: one more topic, and the webhooks consumer reads it too.
