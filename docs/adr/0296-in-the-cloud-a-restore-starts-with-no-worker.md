# 296. In the cloud, a restored database starts with no worker

[Español](../es/adr/0296-in-the-cloud-a-restore-starts-with-no-worker.md)

- Status: accepted; amends [ADR 250](0250-the-copies-and-the-goals-of-a-recovery.md)
- Date: 2026-12-10

## Context

[The procedure for after the database goes back](../operations/restore.md#what-to-do)
([ADR 269](0269-after-the-database-goes-back.md)) starts with the API running and no worker: the consumers must not apply
anything before their offsets are moved back, and the payouts' jobs must not send the bank what it was already sent. On
the laptop the worker is simply not started. In the cloud, the procedure told to apply the release again, which started
the workers at once, before the step that asks for none: the chart and the cloud's module required at least one worker.

## Considered options

1. Scale the workers to zero by hand with `kubectl` after the release starts them.
2. Let the release run with no worker: the chart and the module take zero workers, and the procedure applies the release
   with `services.worker = 0`, then with the workers again, their payouts' jobs off, at the step that asks for them.

## Decision

Option 2. The chart's values take `worker.replicas` from zero; the module `aws-workloads` takes a worker count of zero
or more, while the API and the panel's web server keep one at least. The cloud's guide follows the procedure step by step
with those values. A worker started by hand between two steps would be exactly what the procedure forbids.

## Consequences

- No worker runs on a restored database before the procedure lets it.
- The chart's tests and the module's tests check that zero workers are taken, and that an API with none is refused.
