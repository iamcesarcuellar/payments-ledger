# Testing the backend

The backend's tests live in `backend/tests`, a Maven module of their own that only the profile `tests` builds; the
services' images never compile it (ADR 123). They drive the API and run the worker's jobs in one JVM, against a test
database that `make` creates empty for every run and removes at the end (ADR 124, 130). Nothing runs on the host: Maven
and the JDK run in the project's pinned JDK image, as the host's user, with the dependencies kept in a volume of the
project.

## Running them

| Command | What it runs |
| --- | --- |
| `make test` | every set below, on one test database |
| `make test-unit` | the tests that need no database (no test database is started) |
| `make test-guarantees` | every rule the database keeps, broken on purpose and refused |
| `make test-properties` | the rules of the money for generated cases |
| `make test-concurrency` | many operations at once on the same rows, in rounds |
| `make test-edge-cases` | the backend's edge cases, one test per case |
| `make test-soak` | every set at the soak size: more generated cases, threads and rounds |
| `make guarantees-doc` | writes [guarantees.md](guarantees.md) from the inventory of the test database |

`SEED=<number>` repeats a run's random choices; `TEST_ONLY=<class>` runs one test class. Every run ends with its
summary, written by the tests themselves: the size and the seed; how many tests ran and how they ended, by set; how many
properties were checked and how many cases each generated, valid and invalid; and each concurrency scenario with its
threads, operations and rounds. Its last line is the count of deadlocks that PostgreSQL recorded for the test database
during the run; any deadlock fails the run.

## What each set can claim

- Property tests explore randomly generated cases and are not exhaustive.
- Concurrency tests show that the defect did not appear in the runs made, not that it is impossible.
- Guarantee tests show that the database refuses every violation that was tried.

Edge-case tests show the one case each was written for.

## The test database

`test-database` is the project's pinned PostgreSQL image behind the compose profile `test`, with its data in memory, a
memory limit, no restart and no published port, on a network of its own that the development stack does not join. The
runner, `tests`, is on that network only. Before the first test, a guard refuses to go on unless the database is called
`ledger_test` and its server says `ledger.environment = test`; every connection of the tests calls itself
`payments-ledger-tests` (ADR 124). The memory limits of both containers are in `compose.yaml`, and the JVMs are sized to
them. The database's data count against its own limit, so `make test-soak`, whose run keeps many more rows, gives it a
larger one and more room for its data.

## How the sets are built

- **One application** (ADR 130). The API and the worker's jobs share one Spring context. A test runs a worker job when
  it wants it (`Jobs`), and decides what the rail, the bank and the settlement files answer (`TestRail`, `TestBank`,
  `TestSettlementFiles`). Kafka is replaced by a publisher that hands each event of the outbox to the worker's own
  processors (`TestEvents`).
- **Each test makes its own data** through the API (`TestOrg`): an organization, its members, wallets and keys, with
  values that cannot meet another test's.
- **The product's clock** (ADR 129). A test moves it forward, freezes it or sets it to an exact instant, so expiries,
  cut-offs and month ends are tested without waiting. No test sleeps a fixed time; waits are for a condition, with a
  limit (`Await`).
- **Seeds** (ADR 125). One seed per run, one per property derived from it and its name, one per case: a failure prints
  them, and the counterexample becomes a fixed case of its property.
- **Guarantees** (ADR 128). The inventory reads every constraint and trigger from the migrated test database. Each one
  has at least one case that breaks it in a transaction rolled back afterwards, and checks that the refusal came from
  that rule and from no other; edges that must be accepted are tried too. Required columns, primary keys and foreign keys
  of one column are tried for every table. The inventory test fails when a rule has no case.
- **Concurrency** (ADR 126). Each round releases its threads behind one gate; after each round the scenario checks its
  outcome, that no answer was a 5xx, and the organization's invariants.
- **A point of failure** (ADR 127). A request can ask for its database connection to be cut at a chosen statement or at
  its commit, as if the process had died there.

## Adding a test

- A rule of the database: add its case to the schema's class in `tests/guarantees` (`IdentityCases`, `LedgerCases` and
  so on); the inventory test names any rule that has none.
- A property: a method with `Property.of(name, generator).cases(normal, soak).check(...)`, whose generator draws from
  the case's random.
- A concurrency scenario: `Concurrency.round(name, threads, operations, operation)` inside a loop of
  `Concurrency.rounds()`.
- An edge case: one test method in `tests/edgecases`, tagged `edge-cases`.

## What is tested later

Kafka, the simulator and the panel in real containers; the API's and the events' contracts; end-to-end flows; the
panel's own tests and the mechanical check of its screens; the architecture rules of the modules; static analysis and
coverage; CI; security; load and chaos.

## Test dependencies

JUnit and AssertJ, in the versions Spring Boot's parent manages, used only by the tests; they are listed with their
licences in [NOTICE](../NOTICE).
