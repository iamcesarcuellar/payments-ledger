# 123. How the backend is tested, and what is tested later

[Español](../es/adr/0123-how-the-backend-is-tested.md)

- Status: accepted
- Date: 2026-11-28

## Context

The ledger's promises are about money that must not appear or vanish, under retries, races and failures. Each promise
needs a test that can fail, run the same way on any machine, and say what it showed and what it did not.

## Considered options

1. Tests inside each module, next to its code.
2. One test module, `backend/tests`, built only by the Maven profile `tests`, that runs the API and the worker's jobs
   against a database of its own, with one command per set of tests.

## Decision

Option 2. The services' images never compile it. Its sets, each with its own command and its own summary:

- **Without the database** (`make test-unit`): pure rules, such as charge arithmetic, file formats and signatures.
- **Guarantees** (`make test-guarantees`): every rule the database keeps, read from the migrated database itself, is
  broken on purpose once and refused (ADR 128).
- **Properties** (`make test-properties`): operations generated at random from a seed are compared with a model or with
  an identity that must hold (ADR 125).
- **Concurrency** (`make test-concurrency`): many requests at once over the same rows, rounds after rounds (ADR 126).
- **Edge cases** (`make test-edge-cases`): one test per case: a double submit, a lost answer, a timeout and its retry,
  what arrives twice or out of order, the instant of an expiry, the edges of sizes and texts.

`make test` runs them all on a new test database. What each set can claim, and nothing more: property tests explore
randomly generated cases and are not exhaustive; concurrency tests show that the defect did not appear in the runs made,
not that it is impossible; guarantee tests show that the database refuses every violation that was tried.

## Consequences

- A failing test is a finding: either the test or the product is wrong, and the product is fixed when it is. A test is
  never weakened, switched off or run again until it passes; a test that fails only sometimes is a defect whose cause is
  looked for.
- No test waits a fixed time: each waits for a condition, with a limit (ADR 129 for the product's clock).
- Tested later, each with its own decision: Kafka, the simulator and the panel in real containers, the API's and the
  events' contracts, end-to-end flows, the panel's own tests and its mechanical check, the modules' architecture rules,
  static analysis, coverage and CI; then security; then load and chaos.
