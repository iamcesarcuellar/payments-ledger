# 281. The CI keeps each long job's summary with every run

[Español](../es/adr/0281-the-ci-keeps-each-long-jobs-summary-with-every-run.md)

- Status: accepted; amends [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md)
- Date: 2026-12-09

## Context

ADR 150 decided that a job keeps its reports for five days, and only when it fails. Since 2026-12-06 the Full stack
and Panel jobs keep their summaries, with each step's time, after every run that is not cancelled, passed or failed
(`stack-summary` and `panel-summary` in `.github/workflows/ci.yml`). ADR 237, of the same day, writes the runner's
speed into those summaries and speaks of them as already kept, but no record decided to keep them. The other jobs that
keep something with every run have their records: the core's summary (ADR 237), the inventories (ADR 189), the
cluster's reports (ADR 203) and the rehearsal of the changes of version (ADR 235).

## Considered options

1. Keep the summaries only when the job fails, as ADR 150 decided.
2. Keep them with every run that is not cancelled.

## Decision

Option 2. The Full stack and Panel jobs keep their summaries for five days after every run that is not cancelled. Their
logs, traces and reports are kept only when the job fails, as ADR 150 decided.

## Consequences

- A run that passed can be compared with the ones before it, step by step, with the runner's speed beside each step.
- Each run keeps two small files more.
