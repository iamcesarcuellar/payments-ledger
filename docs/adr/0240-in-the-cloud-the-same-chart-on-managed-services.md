# 240. In the cloud, the same chart on managed services

[Español](../es/adr/0240-in-the-cloud-the-same-chart-on-managed-services.md)

- Status: accepted; amends [ADR 197](0197-the-local-environment-described-in-terraform.md) and [ADR 198](0198-the-local-state-and-the-example-secrets.md)
- Date: 2026-12-06

## Context

The product runs on a laptop, in compose and on a local cluster (ADR 195). Where it would live in a cloud was not
written. There is no account of any cloud, so nothing can be created: what is written has to be worth reading, and
checked, without being applied. The local environment already has most of what a cloud needs: the chart (ADR 190), the
changes of version (ADR 225), the observability as code (ADR 217), and modules of Terraform meant to be used again
(ADR 197).

## Considered options

1. A drawing and some prose: nothing checks them.
2. A machine with compose on it: cheap, with none of the changes of version or the network policies there are.
3. The containers on AWS's own scheduler, ECS: a second way to deploy and to change version, to write and to keep.
4. The chart on AWS's Kubernetes, EKS, with PostgreSQL and Kafka inside it as on the local cluster: the cloud would look
   after the machines and after none of the data.
5. The chart on EKS, PostgreSQL from RDS (ADR 243) and Kafka from MSK (ADR 244).

## Decision

Option 5, in Terraform beside the local environment: `deploy/terraform/environments/aws`, with ten modules of its own
(`aws-*`) and four of the local environment's (`product`, `entrance`, `observability` and `rollouts`), which gained a few
variables. No code is copied.

It would be applied in two steps, told apart by one variable, `release`. Without a release there is only what lives in
AWS: the network, the cluster and its nodes, the database, Kafka, the secrets, the registry of images and the load
balancer. The images go to that registry; then a release names their version and their digests, and with it there is
everything that runs inside the cluster.

## Consequences

- The environment is described, validated, tested with a simulated provider (ADR 253) and costed (ADR 254). It has never
  been applied: no resource was created and no account was used.
- What both environments share is proven on the laptop: the chart, its migrations, its network policies, the changes of
  version, the dashboards and the alerts. What is only the cloud's is proven as far as a plan goes;
  [cloud](../operations/cloud.md) says which is which.
- The product learned to reach a Kafka over TLS with a user (ADR 238) and to migrate a database whose administrator is
  no superuser (ADR 239).
- ADR 197's environment is no longer the only one. The secrets and the state of an environment that is not local, which
  ADR 198 left to whoever ran one, are described by ADR 245 and ADR 249.
- A Kubernetes cluster is a lot of machine for a demonstration: its control plane is one of the three pieces that weigh
  most in the small size ([the cost](../operations/cloud-cost.md)).
