# 80. Event schemas are versioned JSON Schema files in the repository

[Español](../es/adr/0080-event-schemas-in-the-repository.md)

- Status: accepted; amended by [ADR 140](0140-the-events-say-adjustment.md) and [ADR 142](0142-contracts-live-in-the-repository-and-are-compared-with-main.md)
- Date: 2026-11-27

## Context

Consumers inside and outside the repository (webhook receivers among them) need each event's contract, and a change that
breaks a reader must be visible and never silent. Nothing may cost money or need an account.

## Considered options

1. An external schema registry service, with binary formats.
2. Schemas inferred from the code, undocumented.
3. JSON Schema files in the repository, one per type and version, with a document that describes the catalogue.

## Decision

Option 3. `docs/events/schemas` holds the envelope, the shared bodies and one file per type and version
(`payment.completed.v1.json`, ...); `docs/events/README.md` describes every type, its topic, key, body and order. Bodies
are JSON. Adding an optional field is compatible and keeps the version; removing or renaming a field, changing its type
or meaning, or making it required is a new version of the type, published side by side; a change of key or of what order
means is a new topic version. Consumers ignore fields they do not know.

## Consequences

- The contract is reviewed with the code that changes it, and readers outside need nothing but the repository.
- What it costs: nothing checks yet that the code writes what the schemas say, or that a change is compatible; that check
  is still to be added to CI. JSON is larger than a binary format.
