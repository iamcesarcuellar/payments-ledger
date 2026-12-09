# 144. A worker may run some of the consumers only

[Español](../es/adr/0144-a-worker-may-run-some-consumers-only.md)

- Status: accepted
- Date: 2026-12-01

## Context

One worker process ran every consumer of events: the movements projection, the webhooks and the reconciliation's
movements. Killing the worker killed all three at once, so no test could show that one consumer stopping, and starting
again, leaves the others untouched and its own effects applied once.

## Considered options

1. One worker image per consumer.
2. One image, and a setting that names the consumers an instance runs.

## Decision

Option 2. `ledger.events.consumers.names` lists the consumers a worker runs; empty, it runs every one, as before. A
name the worker does not have stops it at start with the names it has. The full stack under test (ADR 143) runs three
workers, one per consumer; the development stack keeps one worker that runs all of them.

## Consequences

- Each consumer can be killed alone under load, and the chaos test does so.
- The worker's jobs (sealing, expiries, invariants) and its make targets run in every instance as they did; only the
  consumers are split.
- A deployment may split the consumers the same way without a new image.
