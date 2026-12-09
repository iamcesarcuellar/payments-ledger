# 218. The panel and the dashboards read one computation of health

[Español](../es/adr/0218-the-panel-and-the-dashboards-read-one-computation-of-health.md)

- Status: accepted
- Date: 2026-12-04

## Context

The panel's health screen shows the state of the outbox, of each consumer, of the movements projection and of each
background job: ok, attention or bad, by thresholds (ADR 116, 186). The controller of the health endpoint computed
those states itself, from what the worker and the relay keep in the database.

The dashboards and two of the objectives (ADR 209) need the same states. Written again in PromQL, from the raw gauges,
the thresholds would live in two places, and the screen and the dashboards would disagree as soon as one changed, or at
the edge of a threshold, or on a value measured a few seconds apart.

## Considered options

1. Compute the states again in Prometheus's rules from the raw gauges.
2. Move the computation out of the controller into one component, `SystemHealth`, which the endpoint reads for the
   panel and a gauge reads for the dashboards.

## Decision

Option 2. `SystemHealth.measure(now)` computes every part's state with the thresholds of the configuration; the health
endpoint answers from it, and `HealthMetrics`, only while telemetry is exported, publishes each part's state as
`ledger.health.state{part, name}` (0 ok, 1 attention, 2 bad) every 15 seconds. The dashboards' states, the objectives
`event-backlog` and `background-work`, and the alerts `SealsNotAdvancing` and `ReconciliationNotRunning` read that
gauge. `HealthMetricsTest` requires the gauge's rows to be exactly the screen's parts, each in the screen's state.

The computation in the API rules. The raw numbers the dashboards show beside the states (a consumer's lag, the events
waiting in the outbox) come from the same measurements the database keeps (the worker's lag monitor writes its table
and its gauges at once; the relay measures the outbox it reads), taken at their own moments: a dashboard may show them
a few seconds apart from the screen, never with another judgement.

The panel never reads a metric: with the observability off, its health screen is the same.

Option 1 keeps two copies of every threshold.

## Consequences

- A threshold changes in one place, the configuration the computation reads, and the screen, the dashboards, the
  objectives and the alerts follow it.
- The gauge is measured by the API, which reads the database; when the API is down, the states stop, and the objectives
  do not judge the moments nobody measured (ADR 209).
