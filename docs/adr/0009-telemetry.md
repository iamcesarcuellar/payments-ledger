# 9. Telemetry with Spring Boot's OpenTelemetry support, exported only when a collector runs

[Español](../es/adr/0009-telemetry.md)

- Status: accepted; amended by [ADR 210](0210-sampling-at-the-collector-and-nothing-spent-with-export-off.md)
- Date: 2026-11-26

## Context

Every service must emit traces that follow a request down to the database, service metrics and
JSON logs carrying the trace identifier, all without sensitive data. The collector (a single
Grafana LGTM container) is optional on a laptop: when it is not running, the services must not fill
their logs with export failures.

## Considered options

1. The OpenTelemetry Java agent attached to each JVM.
2. The OpenTelemetry project's Spring Boot starter.
3. Spring Boot's own OpenTelemetry starter (Micrometer observations bridged to the OpenTelemetry
   SDK, OTLP over HTTP), with datasource-micrometer for JDBC spans and the OpenTelemetry Logback
   appender for logs.

## Decision

Option 3. Observations follow the OpenTelemetry semantic conventions; every trace is sampled
locally; JDBC spans carry the SQL text but never bound values; health probes are not traced.
Logs are one ECS JSON object per line with `traceId` and `spanId`. Export of traces, metrics and
logs is a single switch, `TELEMETRY_EXPORT_ENABLED`, which `make obs-up` turns on and
`make obs-down` turns off together with the collector.

## Consequences

- No agent to download or keep compatible with each JVM release; startup stays fast.
- Instrumentation covers what Spring observes (HTTP, JDBC through the proxy, Kafka later);
  anything else needs an explicit observation.
- Turning the collector on or off recreates the Java containers so that they pick up the switch.
- The switch turns the exporters on and off, never the tracing itself: spans are still made, and
  their context still crosses HTTP and Kafka, when nothing collects them. Spring Boot's general
  tracing-export flag also turns propagation off, so it stays on and only the OTLP exporter follows
  the switch.
