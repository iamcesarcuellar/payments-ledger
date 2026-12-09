# 82. The webhook test receiver lives in the simulator

[Español](../es/adr/0082-webhook-test-receiver-in-the-simulator.md)

- Status: accepted; amends [ADR 43](0043-simulator-state.md)
- Date: 2026-11-27

## Context

Webhooks need a destination on the local stack that checks signatures the way a real receiver should, and that can fail
on purpose: answer errors, or answer after the ledger's time limit. The stack must not grow by a container.

## Considered options

1. A receiver container of its own.
2. A public request-inspection service.
3. Receivers inside the simulator service, with their state in a schema of their own.

## Decision

Option 3. The simulator serves `POST /webhooks/<name>` (not forwarded by the panel's web server) and, on its own API,
`/api/v1/webhook-receivers`: giving a receiver a secret creates it; its two faults answer 500 to the next N deliveries
and wait longer than the time limit (10 s by default) before answering the next N. It verifies each delivery as
docs/events/webhooks.md says (HMAC-SHA256 over identifier, timestamp and body; a five-minute window; a constant-time
comparison), keeps what it received, whether the signature was valid and what it answered (200, 401 for a bad signature,
400 without the headers, 500 for the fault), and never shows its secret back. Its state is in the schema `receiver`,
migrated with the simulator's own history (V003).

## Consequences

- The whole path, from a payment to a verified delivery, its retries and its failure, runs on the laptop.
- What it costs: the simulator grows by a role, and its API has no authentication, as before (ADR 34): a tool of the
  local stack only. It shares no code with the ledger, so the verification is written twice, as a receiver would.
