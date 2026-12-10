# 199. One PostgreSQL and one Kafka of the environment's own

[Español](../es/adr/0199-one-postgresql-and-one-kafka-of-the-environments-own.md)

- Status: accepted; amended by [ADR 262](0262-three-brokers-and-the-copies-of-an-event.md),
  [ADR 263](0263-strimzis-operator-runs-the-three-brokers.md) and [ADR 266](0266-the-chaos-experiments.md)
- Date: 2026-12-03

## Context

The chart takes the database and Kafka as given, by their addresses and the Secrets of their credentials (ADR 190): a
real environment would bring its own, run by whoever runs it. The local environment has none to name, and must bring
up the same PostgreSQL and Kafka the development stack runs, with nothing that asks for an account, a subscription or
a license key, and lose them with the cluster.

## Considered options

1. The charts that third parties publish for PostgreSQL and Kafka.
2. An operator for each: one for PostgreSQL, Strimzi for Kafka.
3. One StatefulSet each, written in the environment's own modules, with the images and settings `compose.yaml` pins.

## Decision

Option 3: the `postgresql` and `kafka` modules of `deploy/terraform/modules`, dependencies of the environment, never of
the chart.

- **A single instance each**, with no replica and no backup, its data on a volume of the cluster (kind's local
  storage), which goes with the cluster.
- **As compose runs them.** The images `compose.yaml` pins, loaded into the node (ADR 200), and their settings read
  from it: PostgreSQL 18.7 with compose's settings, but for its connections (150 here, where compose allows 60, as the
  cluster runs several replicas of each service); Kafka 4.4.0 in KRaft mode, broker and controller in one process,
  with `x-kafka-environment`'s settings and the same logging configuration. Each runs without root, with a read-only
  root file system and its limits, under the namespace's restricted Pod Security.
- **Reached only by the product.** Each has a network policy that admits only the product's pods that use it (the
  migration jobs, the API, the worker and the simulator for PostgreSQL; the API and the worker for Kafka): every other
  pod is refused (ADR 202).
- **Under the names compose gives them**, `postgres` and `kafka`, so that the cluster's values
  (`deploy/chart/values-local.yaml`) give the same addresses as the development stack.

## Consequences

- One instance of each shows that the product installs and runs against them; it says nothing of a database's or a
  broker's replicas, failover or backups, which belong to whoever runs a real environment. Kafka with several brokers
  is not shown here.
- The charts of third parties and their images are not used, nor their terms.
- A new version of PostgreSQL or Kafka is a new pin in `compose.yaml`, which the development stack, the stack under
  test and the local cluster all take.
