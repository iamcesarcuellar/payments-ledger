# 81. Webhooks: one delivery per event and destination, retried, signed, rotated at once, disabled after failures

[Español](../es/adr/0081-webhooks.md)

- Status: accepted; amended by [ADR 98](0098-the-events-of-reconciliation.md), [ADR 170](0170-webhook-destinations-never-point-inside-a-network.md) and [ADR 173](0173-secrets-the-product-reads-back-are-sealed-by-the-application.md)
- Date: 2026-11-27

## Context

An organization wants the events of its payments, returns, refunds and payouts sent to its own systems. Destinations fail,
answer slowly, or receive the same event twice; a receiver must be able to tell an event from the ledger from a forgery,
and a secret must be replaceable.

## Considered options

1. Send each event from the consumer, inside its transaction.
2. Have the consumer create deliveries, and a job send them outside any transaction, with retries and a signature.

## Decision

Option 2, in the webhooks module.

- **Destinations.** Per organization: URL (http or https; any address on the local stack), description, types (those of
  payments, returns, refunds and payouts; movements and holds are not offered), status and a secret of 32 random bytes,
  shown once, in the answer that created or rotated it. Owners and admins manage them; every member reads them.
- **Deliveries.** The webhooks consumer creates, in its transaction with the inbox (ADR 76), one delivery per event and
  active destination that takes its type, unique per destination and event. A job of the worker takes the due ones with
  `FOR UPDATE SKIP LOCKED` and a lease, sends each on a virtual thread outside any transaction with a 5 s timeout, and
  records each attempt. A 2xx is delivered; anything else is a failed attempt, retried after 5, 10, 20 and 40 s; after
  five attempts the delivery is failed. After three failed deliveries in a row the system disables the destination and
  says so (`consecutive_failures`). All of these are properties (`ledger.webhooks.*`).
- **Signature.** Headers `Ledger-Event-Id`, `Ledger-Timestamp` (Unix seconds) and `Ledger-Signature: v1=<hex>`, the
  HMAC-SHA256 with the secret of `id.timestamp.body`; the body is the event as published, with its version. Receivers
  check a five-minute window and compare in constant time (docs/events/webhooks.md). No trace context goes out.
- **Rotation.** A new secret replaces the old one at once: every delivery signed from then on, retries included, uses
  the new one. A receiver that has not taken the new secret refuses them, and they are retried.
- **States and resends.** Paused: no new deliveries, the waiting ones stay. Disabled: no new deliveries, the waiting ones
  end failed. A resend by hand is one attempt now, for an active destination.

## Consequences

- Webhooks are delivered at least once, signed and in no particular order; receivers must be idempotent by the event's
  identifier.
- What it costs: a rotation without overlap means a window in which the receiver refuses deliveries until it has the new
  secret; secrets are kept as they are in the database, and destinations may point anywhere, both still missing, as the
  README says; events that happen while a destination is paused or disabled are not delivered to it later.
