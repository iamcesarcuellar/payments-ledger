# 202. The network policies are enforced, and proven

[Español](../es/adr/0202-the-network-policies-are-enforced-and-proven.md)

- Status: accepted; amended by [ADR 266](0266-the-chaos-experiments.md)
- Date: 2026-12-03

## Context

The chart writes a network policy for each workload (ADR 190): every pod refuses all traffic but the one its policy
names, the jobs and the services reach only the DNS service and their dependencies, and the worker delivers webhooks
to public addresses only (ADR 170). A policy does nothing in a cluster whose network plugin does not enforce it, and a
policy nobody saw refusing a connection may be wrong without anyone knowing. The environment's own pods, PostgreSQL,
Kafka and the entrance (ADR 199, 201), need policies of theirs, and the chart's need to name them.

## Considered options

1. Another network plugin installed in the cluster in place of kind's own, from a third party's manifests.
2. kind's own plugin, kindnet, which enforces NetworkPolicy since kind v0.24, and pods that try the connections the
   policies open and close, in every rehearsal.

## Decision

Option 2.

- **The environment's policies.** PostgreSQL admits only the product's pods that use it (the migration jobs, the API,
  the worker and the simulator), Kafka only the API and the worker, each on its own port; the entrance's pod is the
  only one outside the release that reaches the panel and the API. The chart's values for the cluster
  (`deploy/chart/values-local.yaml`) name these pods by their labels as the peers of the chart's policies, and the
  DNS service by kind's labels (the chart's defaults).
- **Proven at every rehearsal** (`make test-cluster`'s `policies`), by short-lived pods of the namespace that try each
  connection and say which they reached: one that is none of the product's reaches the entrance, but neither
  PostgreSQL, Kafka nor the API; one with the worker's labels reaches PostgreSQL, Kafka and the simulator, but neither
  the API nor a private address on the webhooks' ports (the cluster's own API server).
- **Taking a rule away is caught**: without the rule that lets the API reach the database, the API does not stay up and
  `make cluster-up` names it, its connection timed out.

## Consequences

- The policies are shown enforced by one plugin, on one node; another plugin may differ in details the rehearsal does
  not touch (traffic between nodes, for one).
- A rule added to the chart or to the environment is covered by the rehearsal only if a pod tries it: a new peer means
  a new target in `policies`.
- The webhooks' egress to public addresses is shown closed to private ones; that a public address is reached is not,
  since the rehearsal does not depend on the internet.
