# 8. One active organization per request, chosen by header

[Español](../es/adr/0008-active-organization.md)

- Status: accepted
- Date: 2026-11-26

## Context

A person may belong to several organizations with a different role in each. Every request that
touches organization data must act on exactly one of them, and nothing of an organization may leak
to someone outside it, not even its existence.

## Considered options

1. The organization in every path (`/organizations/{id}/payments`).
2. An active organization stored in the server-side session.
3. An `Organization-Id` header on each request, resolved and checked before the handler runs.

## Decision

Option 3. Handlers that act on an organization declare an `ActiveOrganization` parameter; it is
resolved from the header, after checking that the caller is a member, and carries the caller's role.
A missing header is a 400; a malformed identifier, an unknown organization and one the caller does
not belong to are the same 404. Queries take the organization identifier as a mandatory argument.
`/organizations` lists the caller's organizations; `/organization` is the active one. API tokens
will belong to a single organization, which then is the active one.

## Consequences

- Resource paths stay short and identical for panel sessions and API tokens.
- The panel switches organization by changing one header; two tabs can work on two organizations.
- Scoping is explicit in every query; row-level security in PostgreSQL remains a possible second
  line of defense.
