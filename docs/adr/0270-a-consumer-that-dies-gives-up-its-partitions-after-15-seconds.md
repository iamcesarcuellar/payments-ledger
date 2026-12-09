# 270. A consumer that dies gives up its partitions after 15 seconds

[Español](../es/adr/0270-a-consumer-that-dies-gives-up-its-partitions-after-15-seconds.md)

- Status: accepted; amends [ADR 76](0076-consumers-with-an-inbox-and-manual-commits.md)
- Date: 2026-12-07

## Context

The experiment that kills the worker (ADR 266) found the worker running again five seconds after it was killed, and its
events waiting forty-seven. A consumer that stops in order tells its group that it leaves; one that is killed does not, and
the group keeps its partitions for it until its session expires: 45 seconds, Kafka's default. The worker that came back is
a new member, which waits for that like any other. The objective on the events' delivery gives them thirty
(`event-delivery`, ADR 209).

## Considered options

1. Leave it: one death in 28 days spends little of the objective's budget.
2. A shorter session: a worker that only lost touch for that long would lose its partitions without having died.
3. Static membership: a worker that comes back under the same name takes its partitions at once. Each replica would need a
   name that outlives its pod, which a Deployment does not give.

## Decision

Option 2: sessions of 15 seconds (`session.timeout.ms`), with the heartbeats of every three that Kafka sends by default:
the group counts a consumer as dead after five of them are missing. The longest pause of a worker's collector that the load
saw is a hundredth of that.

## Consequences

- The events of a worker that is killed wait some 15 seconds, or what it takes to come back when that is longer.
- A worker cut off from Kafka for more than 15 seconds loses its partitions, and takes them again when it is back: its
  events are read again from its last commit, and the inbox leaves out the ones it had applied.
