# 219. A node of four processors for the rehearsal

[Español](../es/adr/0219-a-node-of-four-processors-for-the-rehearsal.md)

- Status: accepted; amends [ADR 195](0195-a-local-cluster-on-kind-with-one-node.md) and
  [ADR 203](0203-the-clusters-commands-and-the-deployment-rehearsal.md)
- Date: 2026-12-04

## Context

The CI's runner has four processors, and a developer's machine many more. The kind node's kubelet offers the pods every
processor of the machine, and the scheduler places a pod only where its requests fit what the node offers: a set of
requests that fits a large machine fails on the runner. It happened once, when the guard's pods and the migration jobs
asked for more than four processors at once, and it was found only in the CI. The observability inside the cluster
(ADR 217) asks for more.

## Considered options

1. Rely on the CI to find it.
2. Limit the node's container to four processors of the machine's time (`docker update --cpus`), and nothing else.
3. Also make the kubelet offer the pods only that many, by reserving the rest for the system
   (`systemReserved.cpu` in its configuration).

## Decision

Option 3, on demand: `CLUSTER_CPUS=<n>` (`make cluster-up` and `make test-cluster`; the CI sets 4). `cluster.sh create`
then writes a copy of `deploy/cluster/kind.yaml` into the cluster's folder with one more line, the kubelet's
`systemReserved.cpu`, set to the machine's processors less n, creates the cluster from it, and limits the node's container
to n processors of the machine's time. The scheduler sees what the runner's node offers, and the workloads get no more
time than there. Without `CLUSTER_CPUS`, the cluster is described by `kind.yaml` alone, as before.

Option 2 slows the node but schedules as on the large machine, which is what failed. Option 1 spends a run of the CI on
what a run here can find.

## Consequences

- The deployment rehearsal with the observability on passes here with the node at four processors before it is pushed.
- The setting applies when the cluster is created; on a cluster already up it changes nothing.
- On the CI's runner the reservation is zero: its node already offers four.
