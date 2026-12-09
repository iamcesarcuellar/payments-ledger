# 143. The full stack under test is a profile of the compose file

[Español](../es/adr/0143-the-full-stack-under-test-is-a-compose-profile.md)

- Status: accepted; amended by [ADR 176](0176-each-service-connects-with-a-role-of-its-own.md),
  [ADR 179](0179-no-log-carries-a-secret-or-a-persons-data.md), [ADR 207](0207-the-model-of-the-signals-names-units-labels-and-a-cap-on-series.md),
  [ADR 211](0211-dashboards-as-code.md), [ADR 212](0212-alerts-by-the-spending-of-the-budget-and-a-few-by-cause.md),
  [ADR 213](0213-a-rehearsal-of-the-alerts-against-the-real-stack.md), [ADR 215](0215-telemetry-without-personal-data.md) and
  [ADR 216](0216-the-observability-configured-from-the-repository-and-in-the-stack-under-test.md)
- Date: 2026-12-01

## Context

The tests of the core (ADR 123) run the services' pieces in one test application over a test database, with Kafka
replaced by the outbox's own reading. What only the real pieces together show was not tested: events through a real
broker, two API instances relaying one outbox, each consumer in its own process, the simulated rail and bank over HTTP,
the panel's server in front of the API, and all of it surviving a process killed at any moment.

## Considered options

1. Testcontainers: each test class starts the containers it needs from the JVM. It needs the Docker socket inside the
   tests' container, which gives that container control of every container on the machine.
2. A second compose project with its own file.
3. A profile of the same compose file, with its own services, network and volume, driven by a shell script.

## Decision

Option 3, run by `make test-stack`.

- The stack under test is the development stack's images run again as other containers: a database in memory, one
  Kafka node with a volume of its own, the simulator, two API instances, three workers (one per consumer, ADR 144) and
  the panel's server. They live on a network of their own where they answer to the development names, so the services
  need no configuration of their own for it. Nothing is published on the host, every container has a memory limit, and
  none restarts.
- The runners of the tests (the same JDK and Maven as the core's tests) and of the API guide's examples join that
  network. The script drives the phases in order: the demo data loaded twice, the guide's examples, the stack's tests,
  the chaos under load, the invariants, the simulator away, and last the records the broker refuses.
- The script and the tests that run beside it coordinate through files in the run's folder, never through fixed
  waits. On its way out the script keeps every service's log in that folder and removes the containers and the volume.
- The development stack must be down: one stack at a time, and the development database never receives a connection
  from a test.
- A seed names each run, so that the chaos's timings can be repeated.

## Consequences

- The tests never get the Docker socket; only the script, run by the person or the CI, starts and kills containers.
- The stack under test is the same images that run in development, so what it proves holds for them.
- A run takes minutes and needs the development stack down; it is a make target and a CI job of its own, not part of
  `make test`.
- A phase can be run alone to look into it (`STACK_ONLY=chaos`); the CI always runs them all.
