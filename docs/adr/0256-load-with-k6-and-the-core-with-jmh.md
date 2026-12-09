# 256. Load with k6, and the core with JMH

[Español](../es/adr/0256-load-with-k6-and-the-core-with-jmh.md)

- Status: accepted; amended by [ADR 275](0275-the-code-analysis-compiles-the-java-it-reads.md)
- Date: 2026-12-07

## Context

The product says that no balance goes below what it may be and that each event has one effect, whatever the load. The
rehearsals put it under load to check that, and none of them said how fast it answers, how much it takes or what gives
way first. That asks for a tool that sends each request when its time comes, whether or not the ones before have been
answered, notes every one, and fails a run against the product's own objectives; and, for the code inside the process, one
that measures calls of a few microseconds without measuring its own loop.

## Considered options

1. The loads the rehearsals already have: they check the product, keep no latencies, and wait for each answer before the
   next request, so a slow answer lowers the load that would have shown it.
2. A load tool written here, in Node.
3. k6 for the load, scripted in JavaScript, and JMH for the code, the tool OpenJDK measures itself with.
4. A load service on the web: an account, and results that leave this machine.

## Decision

Option 3.

- **k6 2.4.0**, from its image, pinned like every other (`compose.yaml`, `x-base-images`), in a container of the stack
  under test; its scripts are in `deploy/load`. It is under the AGPL 3.0 and runs beside the product, never in it; its
  anonymous usage report, on by default, is off (`K6_NO_USAGE_REPORT`).
- **Arrivals that wait for no answer** (k6's arrival-rate executors): a slow answer shows as a slow answer.
- **JMH 1.37**, a library of a module that only `make benchmarks` and `make lint` compile (ADR 259), under the GPL 2.0 with
  the Classpath Exception: in no image.
- **Everything else in what the repository already has**: shell, and Node without packages, in its pinned images.

## Consequences

- No account, no service and no data that leaves the machine.
- A load measures the machine it runs on: its figures are of one laptop, on one day, with what else it was running
  (ADR 258).
- The CI runs a small load to show that the commands run, and measures nothing (ADR 268).
