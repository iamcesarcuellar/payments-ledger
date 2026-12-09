# 71. One topic per kind of fact, keyed by account, and what order holds

[Español](../es/adr/0071-event-catalogue-topics-and-keys.md)

- Status: accepted; amended by [ADR 108](0108-the-seal-as-an-event.md)
- Date: 2026-11-27

## Context

Consumers need each fact once, with enough to act on it and nothing that names a person. Kafka keeps order only within a
partition, and a partition is chosen by the record's key. Which order a consumer may rely on must be written down, and
nothing more may be claimed.

## Considered options

1. One topic for every event, keyed by organization.
2. One topic per type of event.
3. One topic per kind of fact (movements, holds, payments with their returns and refunds, payouts), each with a name
   and a version, keyed by account.

## Decision

Option 3. Topics `ledger.movements.v1`, `ledger.holds.v1`, `ledger.payments.v1` and `ledger.payouts.v1`, six partitions
each. Each type of event has a name (`movement.recorded`, `hold.captured`, `payment.completed`, `payout.paid`, ...) and a
schema version; `docs/events` describes all of them.

- **Envelope.** Identifier (a UUID version 7 of the instant it was written), type, schema version, instant,
  organization, key and the trace context of whoever produced it; the body carries identifiers, statuses, reasons and
  amounts in minor units, never a person's name, an identity document or a bank account number (descriptions are left
  out, as they may name people).
- **Key.** Movements and holds by the account they touch; payments, returns, refunds and payouts by the account of their
  wallet; a payment rejected before any wallet was found by its own identifier.
- **Order.** Order is guaranteed per key (the account) within a topic. It is not guaranteed between topics or between
  accounts. For the system accounts that entries do not lock, it is not guaranteed between simultaneous entries either;
  nor for the organization's own accounts that may go negative, which entries do not lock exclusively either. The events
  of a key come out in the order their transactions wrote them when a lock orders those transactions: every entry and
  hold of an account that may not go negative locks its balance (ADR 66), and every step of a payment, return, refund or
  payout locks that operation's row. Two different operations of the same wallet at the same time have no order between
  them.

## Consequences

- A consumer of one account's movements or holds sees them in the order of that account's entries and holds, and the
  steps of each operation in order.
- Hot accounts stay unlocked (ADR 22), so their movements carry no order between simultaneous entries; consumers must not
  need it (ADR 76 makes them independent of order).
- What it costs: a change of the key or of what order means needs a new topic version, and six partitions bound the
  consumers of a group to six; changing the count later moves keys between partitions.
- Holds, payments and payouts that happened before events existed were not published; the movements of every entry
  were (ADR 79).
