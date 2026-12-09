# 259. The benchmarks of the core

[Español](../es/adr/0259-the-benchmarks-of-the-core.md)

- Status: accepted; amends [ADR 148](0148-static-analysis-every-warning-is-an-error.md); amended by
  [ADR 275](0275-the-code-analysis-compiles-the-java-it-reads.md)
- Date: 2026-12-07

## Context

Most of what an operation that moves money costs is outside the process: the network, the database and its disk, Kafka.
What is inside runs for every request all the same, and a change that made one of those steps ten times dearer would pass
every test.

## Considered options

1. Benchmarks of whole operations, database included: the load measures those already, end to end.
2. Benchmarks of the steps that stay in the process and that the load repeats most.
3. Benchmarks of everything that can be called.

## Decision

Option 2, in a module of its own, `backend/benchmarks`, which only `make benchmarks` and `make lint` compile and no image
carries:

| What | How often | Why it |
| --- | --- | --- |
| The digest of an API token | each request | every request pays it |
| The fingerprint of a write | each write with a key | reads and orders the whole body |
| A new identifier, with one thread and with eight | each entry and each event | every thread asks the same source of randomness |
| The event of a movement, written and read | twice for each transfer written, and once for each consumer read | all the JSON of the events' path |
| The charges of a payment | each payment | the product's arithmetic of money |
| The charges of a payment that does not cover them | seldom | searches for the fee that fits |
| The signature of a message of the rail, and its XML | twice for each incoming payment | cryptography and XML |
| The digest an entry is sealed with | each entry, and again when it is verified | the ledger's seal |

- Each is the mean time of one call, with JMH's error (the half of a 99.9 % confidence interval) and what a call
  allocates: three processes, each with five seconds of warm-up and five measurements of one second, in JVMs with the
  services' options and heap, inside the tests' container and its 3 GB.
- A benchmark of something that is not public lives in that thing's package: the product opens nothing for it.

## Consequences

- JMH comes to the developer's machine and the CI's lint, never to an image. The lint judges the benchmarks as the rest of
  the code; the code that JMH writes to measure them, which is not this project's, it leaves out.
- The figures are the laptop's: they say how the steps compare, and how one changes with the code, not how fast another
  machine would be.
- Nothing fails on them: a threshold would fail on the machine's bad minutes.
