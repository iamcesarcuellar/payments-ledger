# 171. A webhook's signature is checked within five minutes, either way

[Español](../es/adr/0171-a-webhook-signature-is-checked-within-five-minutes.md)

- Status: accepted
- Date: 2026-12-02

## Context

Each delivery is signed with HMAC-SHA256 over the event's identifier, the instant of the attempt and the body (ADR 81).
A signature alone does not stop a captured request from being sent again later: the receiver must also refuse an
instant too far from its own clock. The guide asked for it, but nothing checked that the guide's own example did so, or
how far either way.

## Considered options

1. Leave the margin to each receiver.
2. Sign a nonce the receiver must remember: more state for every receiver, which deduplicates by the event's identifier
   anyway.
3. A margin of five minutes, behind or ahead, stated in the guide and applied by its examples.

## Decision

Option 3. Five minutes covers ordinary drift between clocks and the attempts' own waits, and leaves a captured request a
short life; within it, a receiver idempotent by `Ledger-Event-Id` makes a replay do nothing. The simulator's test
receiver applies the same margin. `WebhookSignaturesTest` compiles the guide's Java example as it is written and checks
that it takes a fresh signature and refuses one for another instant, one six minutes behind or ahead, and one over
another body.

## Consequences

- A receiver whose clock is more than five minutes off refuses every delivery, which fails and is retried until its
  clock is right.
- A change to the example in the guide is checked by the test, so the guide cannot drift from what it recommends.
