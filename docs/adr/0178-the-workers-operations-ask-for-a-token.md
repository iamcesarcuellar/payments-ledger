# 178. The worker's operations ask for a token

[Español](../es/adr/0178-the-workers-operations-ask-for-a-token.md)

- Status: accepted; amends [ADR 83](0083-event-operations-on-the-worker.md) and
  [ADR 160](0160-example-secrets-stop-the-start-outside-the-local-stack.md)
- Date: 2026-12-02

## Context

The worker's management endpoint carries operations that change state or cost a great deal: rebuilding the movements
projection, reprocessing failed events, switching the drills' faults, sealing and verifying the ledger, evaluating the
invariants of every organization. Its port is not published, but the endpoint asked for nothing, so anything on the
stack's network could call them, the simulator and the panel's web server included.

## Considered options

1. Keep them open on the network, which no one outside the stack reaches.
2. Ask for a token the worker's configuration holds, in the `Authorization` header, compared in constant time.
3. Move the operations to the API, behind its sessions and roles.

## Decision

Option 2. Every path of the management endpoint but the health asks for `Authorization: Bearer <token>`, the token of
`LEDGER_WORKER_OPERATIONSTOKEN`, at least 16 characters; without it, or with another, the request is answered 401
`authentication-required` before it reaches the operation, and the answer never says which. The make targets read the
token inside the worker's container, from its own environment, so it never passes through the host's command line; the
stack's tests send theirs. Outside a local stack, the repository's example token stops the worker's start (ADR 160).

Option 3 would put the operations' long work in the API's requests and its roles, which ADR 83 kept apart.

## Consequences

- A container of the stack that is not the worker, or a person without the worker's configuration, runs none of them.
- Who holds the worker's configuration holds the token: rotating it is changing the setting and starting the worker.
- The health stays open, because Docker and an orchestrator ask it with nothing.
