# 195. A local cluster on kind, with one node

[Español](../es/adr/0195-a-local-cluster-on-kind-with-one-node.md)

- Status: accepted; amends [ADR 193](0193-the-chart-is-checked-without-a-cluster.md); amended by [ADR 217](0217-the-observability-inside-the-local-cluster.md), [ADR 219](0219-a-node-of-four-processors-for-the-rehearsal.md) and [ADR 264](0264-three-nodes-on-request.md)
- Date: 2026-12-03

## Context

The chart (ADR 190) was drawn and validated, never installed (ADR 193). Installing it needs a Kubernetes cluster that
runs on one laptop and on the CI's runner, costs nothing, asks for no account, is created and destroyed by one command
each, runs the version the manifests are validated against, enforces the chart's network policies and Pod Security,
and leaves nothing behind on a machine that holds other projects' containers, networks and volumes.

## Considered options

1. kind: Kubernetes' own nodes as containers of the machine's Docker, made by the Kubernetes project for testing
   Kubernetes itself, with node images published for each version and a network plugin that enforces NetworkPolicy.
2. k3d: k3s, a smaller distribution of Kubernetes, in containers of Docker.
3. minikube with its Docker driver.
4. An emulator of the Kubernetes API, without nodes.

## Decision

Option 1, kind v0.33.0, described in `deploy/cluster/kind.yaml` and created by the local environment's Terraform
(ADR 197).

- **One node**, the control plane, which runs every workload. Its image is the one kind v0.33.0 publishes for
  Kubernetes 1.37.0, pinned by its digest. No image of 1.37.3 is published for kind, so the chart's schemas move to
  1.37.0 (`deploy/test/chart.sh`), the version the cluster runs: the manifests are validated against the cluster they
  are installed on. kubectl is the same version (ADR 196).
- **A network of its own.** The node joins a Docker network of the cluster's own, `payments-ledger-cluster`, not kind's
  shared `kind` network, which other projects' clusters may use: the cluster's destruction removes it, and the check
  that nothing is left can say so.
- **Bound to this machine.** The Kubernetes API listens on 127.0.0.1, on a port Docker chooses; the entrance on
  127.0.0.1:8704 (ADR 201). Nothing listens on another address.
- **As compose's containers.** The node does not start or restart by itself (`restart: no`), and has a memory limit of
  10 GB: the most its workloads' limits add up to, with the control plane and a margin. compose limits each container
  to 512 processes (ADR 177); a pod has no such field, so the kubelet limits each pod to 512 (`podPidsLimit`).
- **Pod Security.** The product's namespace enforces Pod Security Admission's `restricted` level: no pod there runs as
  root, keeps a capability, escalates its privileges or goes without its seccomp profile. The node is the only
  privileged container the environment creates.
- **kind's own network plugin**, kindnet, which enforces NetworkPolicy (ADR 202).

## Consequences

- One node shows that the chart installs and runs, not how its workloads spread across nodes: the spread, and the
  disruption budgets under a node's drain, need a cluster of several nodes, which this one is not.
- The cluster lives in Docker's memory and disk of the machine; its footprint is in
  [cluster](../operations/cluster.md).
- A newer version of Kubernetes is a node image that kind publishes, a new kubectl, and the chart's schemas of the same
  version, changed together.
- The node image weighs close to a gigabyte, downloaded once by the machine (and once per run by the CI).
