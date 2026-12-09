# 103. What a token does is recorded in its name, and the kind travels in the identifier

[Español](../es/adr/0103-the-actor-of-what-a-token-does.md)

- Status: accepted; amends [ADR 5](0005-identifiers.md) and [ADR 48](0048-system-actor.md)
- Date: 2026-11-27

## Context

Entries, holds, payouts, refunds, prices, webhooks and reconciliation record who did each thing (`recorded_by`,
`created_by`, `requested_by`, `proposed_by`...), always a person's user or the system actor (ADR 48). What a token does
must be recorded in the token's name, not its creator's: the creator did not do it, and may leave. Readers must tell a
person, a token and the system apart, and nothing already written may change.

## Considered options

1. Record the token's creator.
2. A kind column next to every actor column, filled for the past by migrations.
3. The token's own identifier as the actor, a UUID version 8 laid out like a version 7, so that the identifier tells the
   kind: the nil UUID is the system, version 8 a token, anything else a person.

## Decision

Option 3. A token's identifier is a UUID version 8 whose first 48 bits are its creation time in milliseconds, like every
other identifier; the database checks the version on the tokens' table. What a token does carries its identifier as the
actor in every such column, which no foreign key ties to users (ADR 48), so nothing is migrated. The API adds, next to
every actor field of its answers, a `...Kind` field (`person`, `token` or `system`); the panel names a token by its name
where the reader may see tokens, and as "An API token" otherwise.

The idempotency piece compares keys within the organization and for the caller: for a token, the token (ADR 24). Where
the scope was the user (creating an organization), a token cannot act at all (ADR 102).

## Consequences

- Every record says truthfully who did it, past and future, with no column added and no row rewritten.
- Any module, and any reader of the events, tells the kind of an actor without reading identity's tables.
- What it costs: the meaning of a UUID's version becomes part of the contract, documented in the API guide; a token's
  name is looked up in identity, so a viewer who may not see tokens sees only that it was a token.
