# 193. The chart is checked without a cluster

[Español](../es/adr/0193-the-chart-is-checked-without-a-cluster.md)

- Status: accepted; amends [ADR 148](0148-static-analysis-every-warning-is-an-error.md); amended by
  [ADR 195](0195-a-local-cluster-on-kind-with-one-node.md),
  [ADR 225](0225-versions-change-blue-green-not-by-percentages.md) and
  [ADR 226](0226-argo-rollouts-as-the-controller-of-the-changes.md)
- Date: 2026-12-03

## Context

The chart (ADR 190) is written before any cluster exists to install it on, and a manifest that a cluster would refuse,
a value that draws something else than meant, or a probe, a limit or a security setting lost in a change, must be
caught by the checks every change goes through (ADR 148, 150), which run in containers, on a laptop as in the CI, and
add no job to the six that main's rules name.

## Considered options

1. Draw the chart and send each manifest to a cluster's API with a dry run.
2. Draw the chart with each set of values and check each manifest against the published schemas of the Kubernetes
   version the chart is meant for; test the templates with the chart's own tests; review the manifests with the
   scanner the audit already runs.
3. Option 2 with another reviewer of good practices beside Trivy.

## Decision

Option 2, as the `chart` check of `make lint` (`make chart` runs it alone), in `deploy/test/chart.sh`. Each step runs
even when one before it failed, and the end names those that failed.

- **Three sets of values.** The least a deployment must give (`tests/values/required.yaml`), every feature on
  (`tests/values/everything.yaml`: a registry, digests, groups of workers, telemetry, the simulator, peers of every
  network policy), and the local cluster's example (`values-local.yaml` with `environment=local`).
- **`lint`**: `helm lint --strict` over each set. **`schema`**: each set drawn, which checks it against
  `values.schema.json`. **`kubernetes`**: every manifest drawn, against the schemas of Kubernetes 1.37.3, strict (an
  unknown field fails), with kubeconform. **`templates`**: the chart's own tests (helm-unittest, `deploy/chart/tests`):
  what each workload draws with the defaults and with everything on, each secret by its reference, the migration's
  order and hooks, the network policies, and each invalid value refused with the message that names it.
  **`security`**: Trivy's review of good practices over the manifests drawn, with its exceptions dated as any other
  (ADR 182): one today, a check that trusts no registry named in full, since which registries a cluster trusts is its
  own admission's matter.
- **The tools.** Helm 4.3.2 and helm-unittest 1.3.0 in an image of the project, `deploy/chart-tools`, built from the
  archives their projects publish, each checked against its published checksum: two static programs, their licenses
  and the plugin's manifest, in an empty image of 133 MB, where the plugin's own published image weighs 1.2 GB with the
  programs of seven platforms. kubeconform 0.8.0 as its published image. The schemas of Kubernetes' objects come from
  one pinned commit of their public repository and are kept under `target/chart`. Helm runs with no network, over the
  repository mounted read-only; the plugin writes beside the chart it tests, so the tests run on a copy under
  `target/chart`.
- **The checks bite.** Taking away the panel's readiness probe, the API's memory limit, the API container's security
  context, the reference to the API's password or the migration jobs makes the check fail (`templates`, and `security`
  for the limit and the security context).

## Consequences

- Validated without a cluster means drawn with its values and accepted by the schemas of one version of Kubernetes,
  and by the chart's own tests: it does not mean that a cluster ran it.
- A new version of Kubernetes to validate against is a new version in `deploy/test/chart.sh` and, if its schemas are
  newer than the pinned commit, a newer commit; the chart asks for 1.34 or later (ADR 190).
- The static analysis job builds the tools' image and downloads the schemas at each run.
