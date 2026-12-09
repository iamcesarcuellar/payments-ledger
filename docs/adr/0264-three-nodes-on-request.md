# 264. Three nodes, on request

[Español](../es/adr/0264-three-nodes-on-request.md)

- Status: accepted; amends [ADR 195](0195-a-local-cluster-on-kind-with-one-node.md),
  [ADR 200](0200-the-clusters-images-are-loaded-never-pulled.md) and
  [ADR 225](0225-versions-change-blue-green-not-by-percentages.md)
- Date: 2026-12-07

## Context

The local cluster has one node (ADR 195): it shows that the chart installs and runs, and cannot show what a node lost does
to the product, nor a Kafka with one broker on each node (ADR 262). The machine has 24 GB, part of it other projects'.

## Considered options

1. Three nodes always.
2. Three nodes on request, one by default: `CLUSTER_NODES=3` when the cluster is created, off otherwise.
3. Two nodes.

## Decision

Option 2. Three is the fewest with a broker on each; the cluster that is up keeps the nodes it has.

- **The control plane's node takes pods too**, as it does when it is the only one.
- **What there is one of stays on that node**: the database, whose volume could not follow it, the entrance, whose port is
  that node's, the observability and the operators. It leaves little room there, so the product's pods spread over the other
  two. Each of the three has a broker and a controller of Kafka. Emptying one of the other two takes a broker, a controller
  and pods of the product, and Strimzi's operator of users when it is there, which nothing waits for.
- **Limits.** The control plane's node may take 7,424 MiB and each other 6,656: 20,736 MiB. Each kubelet is told to keep
  back all of the machine's memory but 6,144 MiB for its pods, since a kubelet inside a container sees the whole machine's
  memory and would take more pods than its node's limit has room for.
- **What the product's pods reserve** is what they were seen to take, not the 768 MiB that each may: 512 for the API and the
  worker, 384 for the simulator. With a node emptied in the middle of a change of version, the other two hold both versions;
  reserving all they may take, they did not fit, and the node could not be emptied.
- **The images** are loaded into every node, or into the control plane's alone when only its pods use them.

## Consequences

- The experiments on three nodes need a machine with about 21 GB free for Docker; the CI's runner has 16 GB, so the CI
  keeps the one node (ADR 268).
- Creating it takes longer: three nodes to prepare, and images to load into each.
- The disk of each node is the machine's: three nodes hold three copies of what is loaded into all.
