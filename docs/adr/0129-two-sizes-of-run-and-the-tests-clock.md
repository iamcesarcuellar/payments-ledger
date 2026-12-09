# 129. Two sizes of run, and the product's clock in the tests' hands

[Español](../es/adr/0129-two-sizes-of-run-and-the-tests-clock.md)

- Status: accepted
- Date: 2026-11-28

## Context

A run that a developer waits for must stay short; finding rare races needs many more cases and rounds. And tests of
expiries, cut-offs and month ends must not wait for real time to pass.

## Considered options

1. One size, and real time.
2. Two sizes (normal and soak) chosen by a property, and a clock of the product that tests can move.

## Decision

Option 2. `make test` runs the normal size; `make test-soak` the soak size, with more generated cases per property and
more rounds per concurrency scenario. The size, like the seed, is printed in the summary.

The product takes every instant from one `Clock` (ADR 135). In the test application that clock is the tests': it runs
with real time, and a test can move it forward, freeze it, or set it to an exact instant (a millisecond before an expiry,
the first instant of a month in Colombia), then let it run again. It never moves backwards, so identifiers and instants
keep their order.

## Consequences

- No test sleeps to let time pass.
- The soak size is for a separate run, not for every change.
