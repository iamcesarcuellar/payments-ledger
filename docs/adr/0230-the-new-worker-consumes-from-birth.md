# 230. The new version's worker consumes from birth

[Español](../es/adr/0230-the-new-worker-consumes-from-birth.md)

- Status: accepted
- Date: 2026-12-05

## Context

During a change both versions run against the same database and the same Kafka
([ADR 225](0225-versions-change-blue-green-not-by-percentages.md)). Both APIs record entries and publish their outbox
(the relay of each); the workers of both versions consume the same topics. A worker's pods join its consumer groups as
soon as they start, and the groups split the partitions between the workers of the two versions. Each event has one
effect whoever consumes it: the inbox records each event's identifier per consumer, and a second delivery finds it
applied ([ADR 76](0076-consumers-with-an-inbox-and-manual-commits.md)). The new worker has no traffic of its own to hold back: its work comes from Kafka.

## Considered options

1. The new worker consumes from birth, and the analysis before measures the events' indicators of the whole system,
   which include what it consumes.
2. The new worker starts with its consumers paused and joins the groups only once the change has held: a switch the
   product does not have, and a worker the analysis could not measure before the switch.

## Decision

Option 1. The new version's worker joins the consumer groups when its pods are ready, and consumes real events,
alongside the worker that serves, before the analysis before ends. It switches (the old one stops) once the API's
change has held ([ADR 231](0231-the-api-changes-first-then-the-panel.md)); if the change is undone, Argo Rollouts
keeps its pods for half a minute after the abort, consuming, and then stops them.

## Consequences

- What the blue-green form promises before the measure concerns the API: no request of the entrance reaches a new API
  before its analysis held. A new worker processes real events before then, with real effects: a worker that applies
  them wrongly does so for those minutes, on its share of the partitions. The analyses catch it only through the
  events' indicators (failures, retries, backlog), not through what it wrote.
- Each event still has one effect: the rehearsal's case of a version broken from birth counts what the broken
  version's worker applied, requires none applied twice across both versions, and requires every invariant,
  the movements projection matching the ledger line by line
  ([ADR 233](0233-the-rehearsals-fault-and-its-checks.md)).
- The rebalances of a change move partitions twice, and a consumer that leaves sends Kafka its leave. Delivery stays at
  least once: an event delivered again around a rebalance or a stop finds itself applied already in the inbox, which
  the rehearsal counts by worker.
