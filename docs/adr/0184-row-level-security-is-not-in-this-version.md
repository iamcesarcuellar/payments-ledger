# 184. Row-level security is not in this version

[Español](../es/adr/0184-row-level-security-is-not-in-this-version.md)

- Status: accepted
- Date: 2026-12-02

## Context

Every organization's data shares the same tables. What keeps one organization from reading or changing another's is the
code: each query carries the active organization (ADR 8), and the membership and the role are read on every request.
PostgreSQL can add a second line under the code: policies on each table that let a session see only the rows of the
organization it declares, so that a query that forgot its organization would still find nothing of another's.

## Considered options

1. Row-level security on every table that has an organization, with the organization set on each transaction.
2. No policies; keep the organization in every query, and test that no operation crosses organizations.

## Decision

Option 2, in this version.

- **What stands in for it today.** Every query of the services names its organization. `IsolationTest` walks every
  operation of the API that takes an identifier with the identifiers of another organization, of every kind: each
  is answered 404 to an owner of this one, and the other organization's rows are the same, table by table, before and
  after each request, and no answer carries their identifiers. The services' roles own nothing (ADR 176), so none can
  switch a policy off later either: that part of the ground is laid.
- **What it would cost.** A policy on each of the tables with an organization, and the organization set as a setting of
  every transaction, on every path: the API's requests, the worker's consumers and jobs (several of which read across
  organizations on purpose: the outbox's relay, the purges, the sealing, the invariants over every organization), the
  migration jobs. The jobs that read across organizations would need a role that bypasses the policies, which is the
  hole the policies are meant to close. Every query plan would carry the policy's condition, and the tests that count
  rows would need to set the organization first.
- **What would make it necessary.** A deployment where people outside the organizations' own staff may run SQL against
  the database (reports, analysts, support tools); a client's or a regulator's demand for isolation enforced by the
  database; or a defect found by the isolation test that the code's discipline did not prevent.

## Consequences

- A query that forgot its organization would be the only line between organizations; the isolation test is what finds
  it, for every operation the API publishes.
- A new operation that takes an identifier is covered by the isolation test on its own, from the API's mapping; a new
  path that is not an operation of the API (a job, a consumer) is not, and must name its organization as the rest do.
