# 149. Coverage is measured on every test run, and only the money core has thresholds

[Español](../es/adr/0149-coverage-is-measured-on-every-run-and-gates-the-money-core.md)

- Status: accepted; amended by [ADR 272](0272-a-short-front-page-that-leads-to-its-proofs.md)
- Date: 2026-12-01

## Context

Coverage is measured on the backend and on the panel and written into the README by a command, with no outside
service. Only the money core (ledger, payments, payouts, pricing and reconciliation) has thresholds, of lines and of
branches. The backend's tests live in a module of their own (ADR 123) and run in one JVM, so each product module has no
tests of its own to measure.

## Considered options

1. JaCoCo's report per module, from each module's own tests: empty, since the modules have none.
2. JaCoCo's agent in the one JVM of the tests, and its aggregate report over every module the tests' module depends on.
3. An outside coverage service: left out, as the repository uses none.

## Decision

Option 2, with JaCoCo 0.8.16; and Vitest's V8 coverage for the panel.

- `make coverage` runs every set of `make test` with JaCoCo's agent (the profile `coverage` of the tests' module), then
  the panel's unit tests with their coverage, then `deploy/test/coverage.sh`, which writes the table into the README
  between its two markers and fails when a module of the money core is below one of its thresholds. The CI runs it on
  every change (ADR 150).
- The tests' module depends on the product's modules in the compile scope, although it holds only tests: JaCoCo's
  aggregate report covers the modules a module depends on in that scope, never in the test scope.
- The thresholds are in `deploy/test/coverage-thresholds.txt`, one line per module of the core: lines and branches. Each
  is the value the module measured when the threshold was set, rounded down to a multiple of five, and never below 80 %
  of lines and 70 % of branches; the script refuses a module outside the core, a missing module of the core, and a
  threshold below that floor or not a multiple of five. A threshold is raised by hand when the coverage grows; it is
  never lowered so that a change passes.
- Measured: every set of `make test`, against the test database. Not measured: the tests of the full stack and the
  panel's tests in a browser, which run the services in containers of their own. The panel's row counts its unit tests
  only.
- When the payouts module first measured below the floor of branches, tests were written for what no test reached (the
  merchant's settlement through every step of a payout, the payouts' settings), and a method that nothing called was
  removed.

## Consequences

- The worker's and the simulator's own code runs only in the full stack (the consumers of Kafka, the simulated rail and
  bank as services), so their figures are low; they are published as they are, with no threshold.
- Coverage counts the lines and branches the tests ran, not whether the tests checked them: it shows what the tests
  never reach, not that what they reach is right.
- A change that brings the core below a threshold brings its tests with it.
- Some branches run only in some runs (a race goes one way or the other), so a measure can move a little between runs;
  the thresholds are rounded down to leave that room.
