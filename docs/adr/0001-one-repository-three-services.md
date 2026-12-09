# 1. One repository, three Java services and a separate panel

[Español](../es/adr/0001-one-repository-three-services.md)

- Status: accepted
- Date: 2026-11-26

## Context

The product needs a write-and-read core, background consumers, a simulated payment rail and an
operations panel. The pieces evolve together: an event contract, a migration and the screen that
shows it usually change in the same commit. The whole system has to run on one laptop.

## Considered options

1. One repository with a Maven multi-module backend (three deployable services) and a React panel.
2. One microservice per domain (accounts, ledger, payments, payouts, pricing, reconciliation,
   webhooks), each with its own repository or folder, database and pipeline.
3. A single deployable that does everything, including consumers and the simulator.

## Decision

Option 1. `ledger-api` holds the write and read core (and, later, the outbox relay);
`ledger-worker` runs the consumers; `rail-simulator` plays the rail and the bank. Domain code lives
in plain Maven modules that the services assemble. The panel is a separate application in `web/`
with its own Dockerfile, and it talks to the backend only over the HTTP API.

## Consequences

- One build, one version and one review for a change that crosses modules.
- The services scale and fail independently where it matters: consumers and the simulator can be
  killed without taking the API down.
- Domain modules stay separable: splitting one into its own service later means moving a module,
  not untangling a monolith. Their boundaries must be enforced explicitly (see ADR 2).
- The three Java services share one Dockerfile, so their images are built from the same layers.
