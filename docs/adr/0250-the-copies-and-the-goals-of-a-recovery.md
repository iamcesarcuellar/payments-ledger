# 250. The copies, and the goals of a recovery

[Español](../es/adr/0250-the-copies-and-the-goals-of-a-recovery.md)

- Status: accepted; amended by [ADR 269](0269-after-the-database-goes-back.md) and [ADR 296](0296-in-the-cloud-a-restore-starts-with-no-worker.md)
- Date: 2026-12-06

## Context

How much may be lost when something fails, and how soon it must be back, decides most of what the production size costs.
Everything that cannot be made again is in the database: the ledger, the operations, the outbox, the projections and the
consumers' inboxes. Kafka's topics are a copy of the facts, from which a projection is rebuilt (ADR 78).

## Considered options

1. No goals: each service with the copies it brings.
2. Goals for what fails inside a region: a machine, a zone, a mistake.
3. Goals for the region too, with another one standing by: twice the machines, and on the roadmap.

## Decision

Option 2. In the production size, the design aims at this:

| What fails | Lost, at most | Back in | By |
| --- | --- | --- | --- |
| A pod or a node | nothing | 5 minutes | the cluster's other nodes |
| A zone | nothing | 15 minutes | nodes and a way out in each zone, the database's second machine, and three replicas of each event of which two have every write |
| The data, by a mistake | the last 5 minutes | 4 hours | the database as it was a moment before: a copy every night for 35 days, and what changed since, every five minutes |
| The region | no goal | no goal | the copies are in it |

The small size has no goals. It holds a demonstration's synthetic data, with a week of copies, and is made again from
nothing.

## Consequences

- They are goals, not measurements: no zone has failed, and no copy has been restored.
- A restore makes another database, and pointing the environment at it is done by hand
  ([deployment](../operations/cloud-deployment.md)).
- **After a restore, Kafka is ahead of the database.** Its topics still hold the events of what the ledger lost. The
  projections, restored with the ledger, agree with it, but for the events that were on their way at that moment; a
  rebuild by replay would bring back movements that the ledger no longer has. The invariants tell either case
  (`projection-matches-ledger`). What to do then is not decided: neither the product nor the procedure has an answer yet.
- The copies open only with the environment's keys: a key that is deleted, after its thirty days' wait, takes them with
  it. And without the sealing keys a restored database keeps secrets that nobody can open (ADR 173).
