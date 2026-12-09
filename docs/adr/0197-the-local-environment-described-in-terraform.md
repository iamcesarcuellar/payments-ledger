# 197. The local environment described in Terraform

[Español](../es/adr/0197-the-local-environment-described-in-terraform.md)

- Status: accepted; amends [ADR 148](0148-static-analysis-every-warning-is-an-error.md); amended by
  [ADR 217](0217-the-observability-inside-the-local-cluster.md),
  [ADR 240](0240-in-the-cloud-the-same-chart-on-managed-services.md) and
  [ADR 253](0253-the-cloud-is-tested-without-an-account.md)
- Date: 2026-12-03

## Context

The local environment is more than the chart: a cluster (ADR 195), the images loaded into it (ADR 200), a database and
a broker (ADR 199), the Secrets the chart names (ADR 198), an entrance over HTTPS with a certificate (ADR 201), and the
chart installed with this machine's images. Each piece depends on others, all of it must come up with one command and
go away with another, and its description must read as the description of any other environment would, with modules a
second environment could reuse. The tool that applies it must be free for this use and need no account.

## Considered options

1. A script that runs kind, kubectl and Helm in turn.
2. Terraform, with a module per piece and an environment that joins them, its providers pinned.
3. OpenTofu instead of Terraform.
4. Terraform with a provider of a third party that creates kind clusters.

## Decision

Option 2. Terraform 1.17.3 (ADR 196), under the Business Source Licence 1.1, which leaves this use free and asks for no
account; OpenTofu, its open-source fork under the Mozilla Public Licence 2.0, validates the same files at every change,
so the description does not depend on one of the two.

- **Modules** in `deploy/terraform/modules`: `kind-cluster`, `loaded-images`, `postgresql`, `kafka`, `entrance` and
  `product` (the chart's release). **One environment**, `deploy/terraform/environments/local`, joins them, creates the
  namespace, the Secrets and the certificates, and orders what depends on what: the product after the database,
  Kafka, the Secrets and the images.
- **Providers** at one exact version each, from HashiCorp's registry: kubernetes 3.6.0, helm 3.3.0, tls 4.4.2 and local
  2.9.1, their checksums in the environment's `.terraform.lock.hcl`, which `terraform init` only reads.
- **The cluster by kind's own program.** The `kind-cluster` module runs the repository's script
  (`deploy/cluster/cluster.sh create` and `delete`), the kind that `make cluster-tools` checked and that every other
  command runs, instead of a provider of a third party that would carry a kind of its own. The images are loaded the
  same way (ADR 200).
- **Values from their one source.** The environment reads `compose.yaml` for the images it pins, Kafka's settings and
  the example secrets, and `deploy/chart/values-local.yaml` for the chart's values: none is written twice.
- **The release** waits for the migration jobs, which are hooks (ADR 191), and not for the workloads: the environment's
  commands wait for them by their probes and name the first that cannot start (ADR 203).
- **Checked without a cluster** by `make lint`'s `terraform` check (`deploy/test/terraform.sh`): `terraform fmt -check`;
  `terraform validate` with the providers the lock file names; Trivy's review of the settings, as the chart's
  manifests are reviewed (ADR 182); and OpenTofu 1.13.11 validating a copy with the providers its own registry
  publishes, from an image of the project (`deploy/opentofu`) that copies its program from the minimal image OpenTofu
  publishes, pinned by its digest.

## Consequences

- The description is applied for real only on this machine and in the CI's rehearsal; OpenTofu validates it and never
  applies it.
- A provider's new version is a new exact version and a new lock file, made by `terraform init -upgrade` and checked
  by the next run.
- Another environment would be another folder beside `local`, with its own cluster, database, Kafka, Secrets and
  certificate, and the same `product` and `entrance` modules; none is written.
