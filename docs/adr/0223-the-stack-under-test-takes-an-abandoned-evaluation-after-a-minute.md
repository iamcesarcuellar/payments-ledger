# 223. The stack under test takes an abandoned evaluation of the invariants after a minute

[Español](../es/adr/0223-the-stack-under-test-takes-an-abandoned-evaluation-after-a-minute.md)

- Status: accepted; amends [ADR 115](0115-invariants.md)
- Date: 2026-12-04

## Context

One evaluation of an organization's invariants runs at a time: it claims the organization's row, releases it when it
ends, and a process that finds the row claimed is told so; a claim older than the lease, five minutes, is taken again,
for a process that died while evaluating ([ADR 115](0115-invariants.md)). Every worker of the stack under test runs the
job that evaluates the organizations with new activity every 30 seconds, and the chaos kills each worker once, under
load ([ADR 143](0143-the-full-stack-under-test-is-a-compose-profile.md)). In two runs of the CI a worker was killed in the middle of an
evaluation of an organization of the chaos: the checks after the chaos asked for that organization's evaluation and
were told it was running until the claim was five minutes old. Both runs ended those checks five minutes after the last
worker was killed, 224 seconds after they began; on the development machine, where an evaluation is short and the kills
rarely meet one, the same check takes a few seconds.

## Considered options

1. Keep the five minutes in the stack under test, and its checks waiting for them.
2. A lease of a minute in the stack under test, as it already shortens the relay's hold of a lane and the waits between
   the retry topics, so that a fault it provokes is checked within the run.
3. Change how a claim ends: a process that starts again releasing the claims it left, or an evaluation renewing a short
   claim while it runs.

## Decision

Option 2. The API and the workers of the stack under test take a claim older than a minute
(`LEDGER_INVARIANTS_LEASE: PT1M` in `compose.yaml`); the product keeps its five minutes, and every evaluation still
reads the whole history and must hold.

Option 3 changes what the product does, which this change does not; it is a decision of its own.

## Consequences

- An evaluation of the stack under test that runs past a minute may be taken by another while it runs: both check the
  same history, each in a read-only snapshot of its own, and each records its outcome.
- Outside the stack under test, a worker killed in the middle of an evaluation still holds that organization's
  evaluation for five minutes: the job and a request are told it runs, and the evaluation comes once the claim is old.
