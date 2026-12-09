# 186. The system's health stays in sight of every role

[Español](../es/adr/0186-the-systems-health-stays-in-sight-of-every-role.md)

- Status: accepted
- Date: 2026-12-02

## Context

`GET /api/v1/health` and the panel's System health screen show how the whole system is doing: what waits in the outbox,
how far behind each consumer of events is, where each projection stands, and every background job, with when each was
measured and a state (ADR 116). The permission `events.view` gives it; every role holds it, and a token may be granted
it. Those figures are counts and ages over every organization, and they name the system's parts: topics, consumers,
jobs. The invariants beside them are the active organization's own, with `invariants.view`.

## Considered options

1. Keep them in sight of every role, and of a token granted `events.view`.
2. Only owners and admins, and their tokens.
3. Only an operator of the whole system, outside any organization.

## Decision

Option 1.

- They carry no organization's data: no amount, no name, no identifier of anything an organization owns. An outbox
  that waits or a consumer that is behind is what explains to anybody using the panel why a payment, a movement or a
  webhook has not shown yet.
- A client's monitoring may watch them with a token, which holds them only when granted, and never more than its
  creator holds (ADR 101).
- What they tell an outsider to the system is its shape (its topics, consumers and jobs, already public in the
  repository) and its load as a whole: on a stack shared by organizations of different owners, how busy the others
  are, roughly. That is accepted here, where every organization belongs to the same operator.

What would change it: a deployment that serves organizations of different owners, where the load of the whole is
nobody's but the operator's. Then option 3: an operator's permission outside the organizations, and for each
organization only the delays that concern its own data.

## Consequences

- Every role keeps the System health screen; nothing changes in the API or the panel.
- A token with `events.view` can be used for monitoring; one that leaks tells its holder the system's load, not an
  organization's data.
