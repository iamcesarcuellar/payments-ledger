# 210. Sampling at the collector, and nothing spent with export off

[Español](../es/adr/0210-sampling-at-the-collector-and-nothing-spent-with-export-off.md)

- Status: accepted; amends [ADR 9](0009-telemetry.md)
- Date: 2026-12-04

## Context

Every span was sampled at the services, all of them kept (ADR 9). Most of what an idle service sends is noise: each
poll of the outbox's relay and each measure of the system's health ran statements outside any operation, and each such
statement opened a trace of one span. Under load, keeping every trace costs the observability container memory and disk
for traces nobody opens, while the ones that matter (an error, a slow operation, a payment) are the same few.

With the observability off, which is how the product runs by default, the services still built an in-memory registry
that recorded every measure, and still recorded every span for an exporter that did not exist.

## Considered options

1. Keep every trace.
2. Sample at the services, a fixed share of the traces at their start.
3. Record every span at the services while something collects them, and decide at the collector, once a trace is whole,
   what to keep: every error, every slow trace, every operation that moves money, and a share of the rest.

## Decision

Option 3.

- **At the services**, while export is on, every span is recorded and sent (`Sampler.parentBased(alwaysOn)`). A
  statement to the database is observed only inside a trace (`statementsInsideATrace`): the relay's polls and the
  health's measures open no trace of their own, and `jdbc.query` times only the statements of requests, jobs and
  consumers. Health probes are not traced, and no span carries an address (ADR 215).
- **At the collector** (`deploy/observability/otelcol.yaml`), tail sampling waits 10 seconds for a trace's spans and
  keeps it whole when any span ended in an error, when it took 500 ms or more, or when it holds a request by POST to one
  of the operations that move money (the routes `MoneyOperations` names, which `ObservabilityAsCodeTest` keeps alike
  in the code, the objectives' rules and this policy); of the rest, one in ten. Its caches remember 100,000 decisions
  each way, so a span that comes after the decision (the relay publishing late, a retry, a consumer behind) follows its
  trace's fate.
- Logs and metrics are not sampled. A log line carries the trace and span identifiers of its moment; a bucket of the
  money path's measurements carries an exemplar, the trace of one of its requests, which is always kept: from a panel of
  the money path, a point leads to its trace, and from a trace, Loki finds its logs by `trace_id`.
- **With export off**, nothing is recorded for an exporter: the sampler records no span, no exporter of spans, metrics or
  logs exists, the in-memory registry is off (`management.simple.metrics.export.enabled: false`, so every meter is a
  no-op), the appender that would hand log records to OpenTelemetry is detached, and the health's gauges are not
  measured. The trace context is still created and carried over HTTP, the outbox and Kafka's headers, so that the logs
  keep their identifiers and a trace can be followed in them. `TelemetryOffTest` checks each of these on the tests'
  application, which runs with export off.

Option 1 spends on noise. Option 2 drops errors and slow traces as often as anything else, and cannot know at a trace's
start whether it will fail.

## Consequences

- A trace that is kept is whole; one that is dropped is dropped whole. Past what the observability container takes in,
  that no longer holds: the collector's memory limiter refuses what the services send, and Tempo refuses spans past its
  own bounds (ADR 216), so under such a load a trace may be kept in part. Every operation that moves money is kept, so
  a load of them is a load of traces, which those bounds cut; they were set on the stack under test's chaos, not against
  a measured load.
- The collector holds up to 20,000 traces in memory while it waits: its memory limiter and the container's limit bound
  it (ADR 216).
- The panel never reads a metric: its health is computed from the database (ADR 218), and it works the same with the
  observability off.
