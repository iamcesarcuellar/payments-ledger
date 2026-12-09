# 216. The observability configured from the repository, and in the stack under test

[Español](../es/adr/0216-the-observability-configured-from-the-repository-and-in-the-stack-under-test.md)

- Status: accepted; amends [ADR 143](0143-the-full-stack-under-test-is-a-compose-profile.md) and [ADR 177](0177-containers-run-without-privileges-on-read-only-file-systems.md)
- Date: 2026-12-04

## Context

The observability container (`grafana/otel-lgtm`: an OpenTelemetry collector, Prometheus, Tempo, Loki and Grafana in
one image) ran with its image's own settings, behind its own profile, and was never part of a stack under test (ADR
177). The objectives, the dashboards and the alerts now live as code (ADR 209, 211, 212); they mean something only if
the container runs them as the repository writes them, keeps its data within a bound, and if the checks that prove them
run against the stack under test, where the tests drive the product.

## Considered options

1. Keep the image's defaults, and add the repository's files by hand when needed.
2. Mount the repository's settings into the same image, add an Alertmanager beside it, keep its data in a volume of the
   project with a retention, and give the stack under test a container of its own with the same settings.
3. Separate containers for each program (collector, Prometheus, Tempo, Loki, Grafana).

## Decision

Option 2.

- **Settings from the repository**, mounted read-only (`deploy/observability`): the collector's (its receivers, its
  memory limiter, its tail sampling, ADR 210, and the webhook receiver of the alerts, ADR 214), Prometheus's (its rules
  and the objectives' windows), Tempo's and Loki's (their retention, their folders inside the volume, Tempo's bounds),
  and Grafana's provisioning and dashboards. Grafana lets anyone look and explore and saves nothing; it asks nothing of
  the internet (no plugin, no update, no news, no usage report).
- **No program reports its use.** Tempo, Loki and Pyroscope (which the image always starts, and nothing here uses) each
  send an anonymous report of their use to their maker unless told not to: Tempo and Loki by their settings, Pyroscope
  by its switch in the container's environment. A test reads the three and Grafana's, and `make test-alert-rules` starts
  Tempo with its settings and reads back what it runs with.
- **Its data** in the project's volume `observability-data`, bounded by each program's retention: metrics 30 days and
  never more than 1 GB, traces 3 days, logs 7. Pyroscope keeps nothing: it profiled itself into the volume, 73 MB in a
  day of sessions, and a second switch stops it (its own retention, 31 days, stays). `make obs-down` stops the
  container and keeps the volume; `make clean` removes it with the project's other volumes.
- **Its memory** limited to 2 GB, like every container of the project (ADR 177), shared by six programs. At 1.5 GB,
  under the load of the stack under test's chaos, Tempo with its own defaults (up to 250 MB of open traces and 30 MB a
  second taken in, its heap free to double) took the container to its limit, and was killed. Each program is bounded
  instead, so that it refuses data before the container would be killed: the collector by its memory limiter; Tempo by
  its heap kept near a fifth of the container's limit, at most 64 MB of open traces and 15 MB a second taken in; Loki by
  its default limits of what it takes in; Prometheus by the cap on series (ADR 207). So bounded, under the same chaos
  the container came to 1.41 GB of its former 1.5 GB, with Tempo refusing what it could not hold: too near its limit.
  With 2 GB it came to 1.68 GB, as Docker counts it, the files its programs read kept in the kernel's cache.
- **An Alertmanager** beside it (`prom/alertmanager`), hardened as the product's services are (no root, a read-only
  root, no capability), routing every notification to the local test receiver (ADR 214).
- **In the stack under test**, `stack-observability` and `stack-alertmanager`: the same images and settings, plus the
  collector's copy of everything it receives for the check of the telemetry (ADR 215). Every service of the stack
  exports to it, the tests read it (the trace, the series, the dashboards), and it keeps nothing after the run. `make
  test-alerts` gives it the rehearsal's windows (ADR 213).
- `make up` still starts no observability: `make obs-up` starts it and turns the services' export on, `make obs-down`
  turns both off.

This amends ADR 177's exception: the observability container is still a tool behind its own profile that keeps its
image's user, but it is now part of the stack under test, where it receives the stack's telemetry.

Option 1 leaves the dashboards and rules outside what runs. Option 3 multiplies the containers and the images to pin for
a local tool.

## Consequences

- The development stack's observability shows the same dashboards and alerts the CI's stack under test checks.
- The stack under test needs the observability image too: its first run on a machine pulls it.
- The CI's job of the full stack runs it, and its time is reported with each change.
- Every service of the stack under test now exports its telemetry, and so carries it in its memory. Under the chaos,
  the simulator, with 512 MB, reached its limit and was killed by it: it has 768 MB, as the API and the workers, on
  compose and in the chart.
