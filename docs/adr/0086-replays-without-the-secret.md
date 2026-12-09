# 86. An idempotent replay leaves out a secret shown once

[Español](../es/adr/0086-replays-without-the-secret.md)

- Status: accepted; amends [ADR 24](0024-idempotency-by-header-and-fingerprint.md)
- Date: 2026-11-27

## Context

Creating a webhook destination and rotating its secret answer the secret, which must be shown only once. Both are writes
that take an Idempotency-Key (ADR 24), whose store keeps the response and answers it again, byte for byte, to a retry
with the same key: the secret would be kept in the store and shown again.

## Considered options

1. No Idempotency-Key for those two writes.
2. Keep the response with the secret, and show it again on a replay.
3. Keep, and replay, the response without the secret.

## Decision

Option 3. The common idempotency piece takes, for these writes, what to keep of the first answer: the destination
without its secret. The first answer carries the secret; a replay answers the same destination without it, marked
`Idempotent-Replayed`, and nothing is executed twice (no second destination, no second rotation).

## Consequences

- A retried creation or rotation never duplicates anything, and the secret is never kept outside the destination.
- What it costs: a client that lost the first answer has a destination whose secret it never saw, and must rotate it.
