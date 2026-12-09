# 266. The chaos experiments

[Español](../es/adr/0266-the-chaos-experiments.md)

- Status: accepted; amends [ADR 199](0199-one-postgresql-and-one-kafka-of-the-environments-own.md) and
  [ADR 202](0202-the-network-policies-are-enforced-and-proven.md)
- Date: 2026-12-07

## Context

The product says that its money stays whole and that each event has one effect when a piece of it dies. The stack under
test kills some of them as part of its suite, with one broker and one node, and passes or fails; it does not say what the
clients saw meanwhile, how long the events took to catch up, or what happens to a Kafka of several brokers.

## Considered options

1. A chaos tool for Kubernetes, with its operator, its resources and its dashboard.
2. Experiments of our own: shell, over the local cluster that is up, with the load the product already has (ADR 256).
3. Unit tests of each failure: they exist, and do not show the whole together.

## Decision

Option 2, `make chaos` and one command for each experiment (`make chaos-run EXPERIMENT=`). Each says its hypothesis, puts
the load through the cluster's entrance, takes one piece away, measures, and checks once the load has stopped:

| Experiment | What it takes away |
| --- | --- |
| `leader` | the broker that leads a partition, with its followers frozen for an instant before |
| `brokers` | another broker while the first comes back: one left for 25 seconds |
| `relay` | an instance of the API, with its relay |
| `consumer` | the worker that applies the events |
| `database` | PostgreSQL |
| `drain` | a node, in the middle of a change of version |

- **What dies, dies as the kernel kills it** (`SIGKILL`, on the container's own process): no orderly stop, nothing flushed.
  What freezes is paused by the node's runtime, as a machine that stops answering without dying.
- **The load is a client's**: it repeats what it does not know the end of, with the same key, up to eight times.
- **What is measured**: the operations that failed and until when, the longest wait without one answered, how long the
  events took to be applied, and the deliveries repeated.
- **What is checked**: that operations were answered before the fault and after it, and every client had its answer; that
  each operation the API answered is in the ledger; the ledger's own lines and its invariants (ADR 257); and that every
  event Kafka confirmed is in it.
- **The experiments bite**: lowering the copies a write needs, or the confirmations the relay asks for, one at a time, must
  fail the experiment that would notice (`make chaos-bite BITE=replicas|acks`).

## Consequences

- No tool, no operator and no privileges but the node's, which the cluster already has.
- The measures are of one run of one machine: a restart takes what its kubelet takes, which grows when the same container
  is killed again soon.
- The set takes about 35 minutes, on three nodes: the CI runs one short experiment on one (ADR 268).
