# 85. The consumers' lag is measured by the worker and read by the API from the database

[Español](../es/adr/0085-consumer-lag-measured-by-the-worker.md)

- Status: accepted; amended by [ADR 114](0114-the-names-of-the-api.md) and [ADR 116](0116-the-health-of-the-system.md)
- Date: 2026-11-27

## Context

How far behind each consumer is must be visible as a metric and through an operation of the API, and the API must not
wait for Kafka to answer (ADR 75).

## Considered options

1. The API asks Kafka's admin interface on each request.
2. The worker measures every few seconds, exports the gauges and keeps the measurement in a table the API reads.

## Decision

Option 2. Every 10 s the worker reads, for each consumer, the offsets its group committed and the end of every partition
of its topics of facts, its retry topics and its failed topic (against what the reprocess group has read), keeps them in
`common.consumer_lag` and in the gauges `ledger.events.consumer.lag`, `.retrying` and `.failed`. The API's
`GET /api/v1/events/status` reads that table, says when it was measured, and reads what waits in the outbox now. These
figures belong to the system, not to one organization: neither the outbox's backlog nor Kafka's offsets are kept per
organization.

## Consequences

- The status answers without Kafka; a worker that stops measuring leaves an old `measuredAt` that says so.
- What it costs: the figures are up to 10 s old, and every member of every organization sees the system's backlog.
