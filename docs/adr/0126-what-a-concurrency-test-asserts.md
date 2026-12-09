# 126. What a concurrency test asserts

[Español](../es/adr/0126-what-a-concurrency-test-asserts.md)

- Status: accepted
- Date: 2026-11-28

## Context

A race shows up only when requests really overlap, and an overlap that happened once may not happen again. A concurrency
test has to make overlaps likely, repeat them, and check what must be true whatever the interleaving was.

## Considered options

1. Count the answers only (so many 201, so many 409).
2. Release all the requests of a round at once, repeat the round, and after each round check the answers, the rows and
   the invariants of the money.

## Decision

Option 2. Each round starts its threads behind one gate and opens it once they are all waiting. Every scenario asserts,
after every round: no answer 5xx unless a connection was cut on purpose (ADR 127); no deadlock (PostgreSQL counts them for
the test database, and the summary prints that count); the outcome the scenario promises (one winner, an exact balance,
no payout in two batches, one effect per key); and the invariants of the organization (ADR 115) still hold. The summary
prints, per scenario, its threads, operations and rounds.

## Consequences

- Concurrency tests show that the defect did not appear in the runs made, not that it is impossible.
- More rounds find more: the soak size runs more of them (ADR 129).
