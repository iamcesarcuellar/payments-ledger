# 263. Strimzi's operator runs the three brokers

[Español](../es/adr/0263-strimzis-operator-runs-the-three-brokers.md)

- Status: accepted; amends [ADR 196](0196-the-clusters-tools-downloaded-pinned-and-checked.md) and
  [ADR 199](0199-one-postgresql-and-one-kafka-of-the-environments-own.md)
- Date: 2026-12-07

## Context

Three brokers and three controllers with their certificates, users, rules, volumes and network rules are more than a module
of Terraform should spell out, and someone has to look after them while experiments take them away.

## Considered options

1. StatefulSets in a module of our own, as the single broker (ADR 199): the certificates, the users and their rules
   would be ours to make and rotate.
2. Strimzi, the operator the Kafka community keeps inside the Cloud Native Computing Foundation.
3. The charts of a vendor, with images that ask for a subscription.

## Decision

Option 2: Strimzi 1.3.1 (Apache License 2.0), from the chart its project publishes, checked against its published digest
when `make cluster-tools` downloads it, and its two images pinned in `compose.yaml` and loaded into the nodes like every
other (ADR 200). It runs in a namespace of its own, `strimzi`, which admits only restricted pods, and watches the product's
namespace alone. The brokers are drawn by a small chart in the module `brokers`: two node pools, one Kafka and three users.

## Consequences

- Nothing of it is in the product's chart, which takes Kafka's address as before. The CI does not run it: its `make
  cluster-tools` downloads the chart with the others, 130 KB, and nothing installs it there.
- Strimzi 1.3.1 runs Kafka 4.2.0 to 4.3.x: not 4.4. The one broker of the other form is 4.4, so the three are of an
  older version, the cloud's (ADR 244).
- Its definitions (Custom Resource Definitions) are the cluster's: they come with the chart and go with the cluster.
- One version of Strimzi is tied to the versions of Kafka and Kubernetes it was made for; moving it is a change of the
  chart, of its image and of the Kafka image, together.
