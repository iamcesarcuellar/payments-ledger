# 217. The observability inside the local cluster, on demand

[Español](../es/adr/0217-the-observability-inside-the-local-cluster.md)

- Status: accepted; amends [ADR 195](0195-a-local-cluster-on-kind-with-one-node.md),
  [ADR 197](0197-the-local-environment-described-in-terraform.md) and
  [ADR 203](0203-the-clusters-commands-and-the-deployment-rehearsal.md); amended by
  [ADR 228](0228-what-the-analyses-measure-and-their-thresholds.md) and
  [ADR 234](0234-the-commands-of-the-changes-of-version.md)
- Date: 2026-12-04

## Context

The local cluster installs the chart with its telemetry off (ADR 195 to 203): the chart can be told where to export
(`telemetry.otlpEndpoint`), and nothing in the cluster receives it. The objectives, the dashboards and the alerts are
code that compose's observability container runs (ADR 209, 211, 212, 216). The same code has to run in the cluster:
on demand, off by default, with the same image and the same files as compose, and with the services' telemetry leaving
them towards that collector only. The rehearsal of the deployment, which the CI runs at every change, has to prove
that a whole trace and the objectives' signals arrive there, without lengthening the CI.

## Considered options

1. Keep the observability out of the cluster, and check the telemetry only on compose.
2. The observability tools' own charts (Prometheus, Tempo, Loki, Grafana and an Alertmanager, each with its operator
   or its chart): other images, other settings than compose's, several gigabytes more, and charts to download.
3. Compose's observability container and its Alertmanager, with the very images this machine's Docker holds, loaded
   into the node, and the very files of `deploy/observability`, by a module of the local environment's Terraform, in a
   namespace of their own, when asked.

## Decision

Option 3.

- **On demand.** `CLUSTER_OBSERVABILITY=on` (`make cluster-up`, `make test-cluster`; the CI sets it) sets the local
  environment's variable `observability`. Off, the cluster is as before. A later `make cluster-up` without it takes the
  observability away and turns the telemetry off again.
- **The same container.** The images compose.yaml pins for the observability container and Alertmanager are loaded
  into the node from this machine's Docker, like every other image (ADR 200): no second copy is downloaded. The module
  `deploy/terraform/modules/observability` mounts the files of `deploy/observability` as ConfigMaps at the paths
  compose mounts them, gives the container compose's environment (a test compares the two), its memory limit of
  2 GiB, and a folder of 2 GiB in the pod for its data, which go with the pod. A change to one of the files replaces
  the pod. Alertmanager runs with compose's command and settings, and notifies the collector's local test receiver
  (ADR 214).
- **A namespace of its own.** The all-in-one image starts its programs as root and writes in its own folders (ADR
  177), which the product's namespace, `restricted`, refuses. The namespace `observability` enforces Pod Security's
  `baseline` level and warns of `restricted`; the container runs with no capability and unable to gain privileges, and
  Alertmanager keeps to `restricted`.
- **Telemetry leaves only towards it.** The chart gets `telemetry.enabled`, the collector's address, and the
  collector's pods as the only peer of `networkPolicy.telemetry`. The chart's schema refuses telemetry on, with the
  policies on, without that peer: an empty list would open the collector's port towards any address. The collector's
  own policy admits OTLP from the product's API, worker and simulator only, and Alertmanager's notifications on their
  port; both reach the cluster's DNS and each other, and nothing outside the cluster.
- **Grafana** is reached by a port-forward on 127.0.0.1:8703, compose's address (the environment's output `grafana`).
- **The rehearsal** (`deploy/test/cluster.sh`) checks it in two steps that already run: `telemetry`, through
  port-forwards to Tempo and Prometheus, finds a trace of a movement that goes from the API's request through the
  relay's publication to the worker's consumption, and asks Prometheus for every objective's indicator and the
  measures they are computed from; `policies` proves that the worker reaches the collector's OTLP port and that a pod
  that is none of the product's does not. Both poll with a limit, and name what did not arrive.

Option 1 leaves the chart's telemetry and its network policy unproven. Option 2 would prove other settings than the
ones the repository versions, and costs more than the node can give.

## Consequences

- With the observability on, the node holds 2 GiB more of the workloads' memory limits and the image's 2.8 GB on
  its disk; [cluster](../operations/cluster.md) gives the footprint measured. The node's memory limit, the most the
  workloads' limits add up to with the control plane and a margin (ADR 195), is 12 GB instead of 10: the node is
  created once, and the observability may be turned on later.
- The CI's rehearsal runs with it on, on its node of four processors (ADR 219); its image comes from the CI's cache of
  the pinned images, as the others do.
- The module copies compose's environment instead of reading compose.yaml, whose anchors Terraform does not resolve:
  `ObservabilityAsCodeTest` fails when they differ.
- The data of the observability inside the cluster last as long as its pod: it is a place to look during a rehearsal
  or a demonstration, not a store.
