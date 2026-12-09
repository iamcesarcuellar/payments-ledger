# 102. What only a person does

[Español](../es/adr/0102-what-only-a-person-does.md)

- Status: accepted; amended by [ADR 181](0181-security-events-are-kept-in-a-trail-that-only-grows.md)
- Date: 2026-11-27

## Context

An API token holds permissions as scopes (ADR 101). Some actions must stay with people whatever a token's creator wants:
the organization's membership and ownership, the tokens themselves (a token that makes tokens escapes the person who
answers for it), and the second approval of a reconciliation adjustment, which exists so that two people agree (ADR 95).

## Considered options

1. Let the creator decide, and warn.
2. Mark, in the one table of permissions, the permissions only a person may hold, and refuse them to every token.
3. A separate list of operations, outside the permissions.

## Decision

Option 2. `RolePermissions` keeps, next to the roles, the one list of permissions only a person holds: `members.manage`,
`ownership.manage`, `tokens.view`, `tokens.manage` and `reconciliation.approve`. Asking for one as a scope is refused with
422 `token-scope-people-only`, which names them; a token calling an operation that asks for one is answered 403
`permission-denied`, whose detail says that only a person holds it. `GET /api/v1/organization/tokens/scopes` lists both
sets. The operations a person does for themselves, which ask for no permission (`/me`, the list of their organizations,
creating an organization), answer a token 403 `person-required`.

A token may propose an adjustment (`reconciliation.resolve`). The proposal is in the token's name (ADR 103); the person
who created that token does not approve or reject it either: the dual approval is by two people. The database refuses the
same actor proposing and deciding; the creator's case is checked by the API.

## Consequences

- No owner can hand the membership, the tokens or the second approval to a system.
- The list is code in one place; the OpenAPI document shows, in each operation, whether a token may call it (ADR 112).
- What it costs: a system cannot onboard members or approve adjustments, and an integration that needs either goes through
  a person in the panel.
