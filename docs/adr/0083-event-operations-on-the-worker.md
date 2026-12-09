# 83. The operations of the events run on the worker's management endpoint, through make

[Español](../es/adr/0083-event-operations-on-the-worker.md)

- Status: accepted; amended by [ADR 178](0178-the-workers-operations-ask-for-a-token.md)
- Date: 2026-11-27

## Context

Rebuilding a projection, reprocessing a failed topic and reading a projection's fingerprint act on the consumers, which
run in the worker. A drill must make a consumer fail on purpose, to see retries and the failed topic work. The worker
serves no API (ADR 45), and its port is not published.

## Considered options

1. A second process in the worker's container for each operation.
2. Commands written into a table for the worker to pick up.
3. A management endpoint of the worker, called from inside its container by make targets.

## Decision

Option 3. `/actuator/events` on the worker: its status, the fingerprint of the movements projection (all of it, or the
movements of entries before an instant), a rebuild, a reprocess of a consumer's failed topic, and drills. make runs them
in the worker's container (`make events`, `projection-rebuild`, `projection-fingerprint`, `reprocess-failed`,
`drill-on`, `drill-off`). A drill makes a consumer refuse every event, or those of one organization, as an effect that
cannot be applied, until it is switched off; drills exist only where `ledger.events.consumers.drills` is true, which
compose sets for the local stack.

## Consequences

- Operations act where the consumers are, on their own threads, without a second JVM in a container with a memory limit.
- What it costs: the endpoint has no authentication, reachable by anything inside the stack's network; it must be
  protected or moved before any other environment.
