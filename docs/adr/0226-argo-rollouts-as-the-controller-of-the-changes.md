# 226. Argo Rollouts as the controller of the changes of version

[Español](../es/adr/0226-argo-rollouts-as-the-controller-of-the-changes.md)

- Status: accepted; amends [ADR 193](0193-the-chart-is-checked-without-a-cluster.md) and
  [ADR 196](0196-the-clusters-tools-downloaded-pinned-and-checked.md)
- Date: 2026-12-05

## Context

The blue-green form ([ADR 225](0225-versions-change-blue-green-not-by-percentages.md)) needs something in the cluster
that brings the new version up beside the one that serves, points a Service of its own at it, measures it against the
objectives in Prometheus before and after the switch, switches the traffic, and gives it back when an indicator breaks.
It has to be free, need no account or key, install from Terraform like the rest of the local environment
([ADR 197](0197-the-local-environment-described-in-terraform.md)), and run from images loaded into the node
([ADR 200](0200-the-clusters-images-are-loaded-never-pulled.md)).

## Considered options

1. Scripts of our own around Helm and kubectl: two releases and a Service switched by hand. Every state of a change
   (half-way, aborted, rolled back) would be ours to model and to keep consistent.
2. Flagger (Apache-2.0): analyses against Prometheus, but it copies each Deployment into a primary and a canary, its
   test traffic comes from a load tester of its own, and its blue-green without a mesh is a mode of its canary.
3. Argo Rollouts (Apache-2.0): a Rollout is a Deployment's pod template with a strategy; its blue-green has an active
   and a preview Service, analyses before and after promotion (AnalysisTemplates) with a Prometheus provider and a Job
   provider, an abort that gives the traffic back, and a status the commands can read. Read in its documentation for
   v1.10 on 2026-12-05.

## Decision

Option 3: Argo Rollouts v1.10.2, from its chart argo-rollouts 2.43.12. `make cluster-tools` downloads the chart from
the project's release and checks it against the digest its repository's index publishes (SHA-256
`168cc101a210affb29bfe6c1e84db5675d77432592974caa346ad999a3429c5e`); the controller's image,
`quay.io/argoproj/argo-rollouts:v1.10.2` (135 MB), is pinned by tag and digest in `compose.yaml` and loaded into the
node. The Terraform module `deploy/terraform/modules/rollouts` installs it in a namespace of its own that admits only
restricted pods: one replica, its CRDs installed with it and removed with it, no aggregated roles, no providers' roles,
no dashboard, logs in JSON, its own metrics off, 25m to 500m of processor and 192 MiB of memory.

## Consequences

- The chart's blue-green form needs Argo Rollouts' CRDs; the rolling form needs nothing new.
- The chart's checks cannot validate a Rollout or an AnalysisTemplate against a schema offline: kubeconform skips those
  two kinds, and the chart's unit tests assert their fields.
- The controller reads Prometheus through a network rule that admits it alone
  ([ADR 228](0228-what-the-analyses-measure-and-their-thresholds.md)).
- A new version of the controller is a pin in `compose.yaml` and in `deploy/cluster/tools.env`, by hand.
