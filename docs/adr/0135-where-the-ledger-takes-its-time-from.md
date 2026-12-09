# 135. Where the ledger takes its time from

[Español](../es/adr/0135-where-the-ledger-takes-its-time-from.md)

- Status: accepted
- Date: 2026-11-28

## Context

Several rules compare instants: a hold's expiry (the API refuses a capture by its clock, the worker expires by its own),
the price version in force when a payment is credited, the reconciliation's watermark (the worker's clock minus five
seconds against instants the API recorded), the cut-offs. Each service takes its instants from its own `Clock`; the
simulator, which stands for the rail, decides its deadlines with the database's clock.

## Considered options

1. The database's clock for every decision.
2. Each process's own clock, one `Clock` per process, with the hosts' clocks kept in step.

## Decision

Option 2 for the ledger's services. Every rule that decides on time takes its instants from the process's `Clock`, not
from the database's `now()`, and so do the instants that entries, holds, payments and their identifiers record. The
services run on hosts whose clocks are kept in step (NTP), and every rule that compares instants of two services allows
for a small skew:

- A hold is captured or expired under its row's lock and its state, so one of the two wins and the other sees it; skew
  only moves which one wins near the instant, by at most the skew, and never both.
- A payment is charged the price version in force at its credit instant, read under the organization's price lock
  (ADR 49): near a change, skew can move a payment to the version on either side of it, never to a mix of both.
- The watermark stays five seconds behind the worker's clock, far more than the skew of synchronized hosts.

The simulator keeps the database's clock: it stands for a party outside the ledger, whose time is its own.

## Consequences

- The tests can move the ledger's time (ADR 129); they could not move the database's.
- The ledger's correctness does not depend on the clocks agreeing: what is decided under a lock is decided once. What
  depends on them is only which side of an instant a race near it falls on.
