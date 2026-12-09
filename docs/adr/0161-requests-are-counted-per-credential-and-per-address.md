# 161. Requests are counted per credential and per address, in each instance

[Español](../es/adr/0161-requests-are-counted-per-credential-and-per-address.md)

- Status: accepted; amends [ADR 101](0101-api-tokens-with-a-fingerprint-and-scopes.md)
- Date: 2026-12-02

## Context

The API answered as many requests as arrived: one session, one API token or one address could take all of an
instance's threads and connections. Sign-ins and registrations have counts of their own in the database (ADR 155,
156), because guessing and registering are what an attacker repeats; every other request needs a limit that costs
nothing on the money path.

## Considered options

1. Count every request in PostgreSQL: one write more per request, on every path.
2. Count in each instance's memory, with a bucket per credential and per address.
3. Count at the panel's web server: systems with an API token may reach the API another way.
4. Count in a shared cache, a service more to run.

## Decision

Option 2. A panel session and an API token each have a bucket of 300 requests that refills at 20 a second; a request
with neither, a wrong API token or a session that ended included, spends its address's bucket, of 60 that refills at 1 a
second. An empty bucket answers `429 too-many-requests` with `Retry-After` and the `retryAfter` member. Each instance
keeps at most 100,000 buckets: when it is full it forgets the buckets that are full again, and new keys share one bucket
of their kind until there is room. The limits are settings (`ledger.identity.rate-limits`); `ledger.identity.requests.
limited` counts the refusals by kind.

## Consequences

- With n instances behind a balancer, a credential may get up to n times the rate. The counts of sign-ins and
  registrations, in the database, are exact whatever the instances.
- Under a flood of new addresses, the newcomers wait together while the known ones keep their own buckets.
- The stack under test, whose tests all come from one address, and the tests, which poll quickly, raise the limits by
  setting; the limits themselves are tried in their own tests. The demo's loader waits as `Retry-After` says.
