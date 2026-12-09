# 140. The events say adjustment before their contracts are frozen

[Español](../es/adr/0140-the-events-say-adjustment.md)

- Status: accepted; amends [ADR 80](0080-event-schemas-in-the-repository.md) and [ADR 114](0114-the-names-of-the-api.md)
- Date: 2026-12-01

## Context

ADR 114 gave the API one word for the reconciliation's adjusting entries, adjustment, and left the events' field
`resolutionId` as it was because an event held it. The events of reconciliation still named an adjustment
`resolutionId`, and a closed difference named the proposal it cancelled `cancelledResolutionId`, while their types, the
API, the panel and the guide said adjustment. The contracts of the API and of the events are about to be checked against
what is published: once they are, renaming a field of version 1 would be an incompatible change and need a version 2.
Nobody consumes the events outside this repository yet. A local stack may hold events written with the earlier names, in
its topic and in its outbox, and the rule of events of the invariants reads the outbox by those field names.

Two other names carry the earlier word or an older one and are written where they cannot change: the origin type
`reconciliation_resolution`, inside sealed entries and their fingerprints, and the permission codes `keys.view`,
`keys.manage` and `events.view`, inside the scopes of API tokens.

## Considered options

1. Keep `resolutionId` in version 1 for good, and explain it in the catalogue.
2. Rename the fields now, in version 1, before the contracts are frozen; readers take both names.
3. Publish version 2 of the five types with the new names, side by side with version 1.

## Decision

Option 2. In the bodies of `reconciliation_difference.closed` and of the four `reconciliation_adjustment` types,
`resolutionId` becomes `adjustmentId` and `cancelledResolutionId` becomes `cancelledAdjustmentId`: in the producer, the
schema of version 1 and the catalogue. The readers of this repository take both names: the rule of events counts an
event under either (the outbox's fact fields accept a name and its earlier one, the first present is taken), and the
webhooks consumer never reads the body, it forwards it as it was written. Option 3 would publish a second version of
types no one has consumed, to keep a name that was never released.

The origin type `reconciliation_resolution` and the three permission codes stay; the guide and the catalogue say why in
one line each.

## Consequences

- One word for an adjustment in the API, the panel, the events and their schemas, from the first published version.
- Events written by a local stack before the rename follow the earlier names and do not validate against the schema of
  version 1 as it now is; they are still counted by the rule of events and still delivered by webhooks.
- From here on, the contract checks (ADR 142) treat any rename of a published field as incompatible.
