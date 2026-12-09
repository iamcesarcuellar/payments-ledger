# 48. What no person does is recorded by the system actor

[Español](../es/adr/0048-system-actor.md)

- Status: accepted; amended by [ADR 103](0103-the-actor-of-what-a-token-does.md)
- Date: 2026-11-26

## Context

Entries and holds always name who recorded, placed or resolved them, and the database requires it (`recorded_by`,
`resolved_by`). An incoming payment's entry is recorded because the rail settled; a return's hold is captured or
released because the rail answered; the worker does the same for answers that came late. No member did any of it.

## Considered options

1. The member who last touched the operation.
2. A user row for the system in identity.
3. A fixed identifier that no user ever has: the nil UUID, `Actors.SYSTEM`.

## Decision

Option 3. Entries of incoming payments and payment returns, and the capture or release of a return's hold, are
recorded by `00000000-0000-0000-0000-000000000000`. The member who asked for a return is kept as its `requestedBy`
and as the hold's `createdBy`. The panel shows the system actor as "The system (automatic)"; what the operation was is
told by the record's origin.

## Consequences

- Every record keeps a recorder, and people are never credited with what the rail decided.
- Nothing in the database ties recorders to users, so the identifier needs no row anywhere.
