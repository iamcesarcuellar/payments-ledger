# 246. The images come from the account's registry

[Español](../es/adr/0246-the-images-come-from-the-accounts-registry.md)

- Status: accepted
- Date: 2026-12-06

## Context

The cluster runs nine images: the product's four (the API, the worker, the simulator and the panel) and five of what is
beside it (the entrance's web server, the observability container, Alertmanager, Argo Rollouts and curl, which sends the
checks' traffic). On the laptop they are in Docker and are loaded into the node. The product's have not been published:
the release of the first version will publish and sign them (ADR 194). The others are in two public registries.

## Considered options

1. Each image from where it is published: a node that starts depends on three registries, which may limit how often they
   are asked.
2. The account's registry, ECR, as a cache that fetches each from its origin the first time.
3. ECR, where whoever deploys copies each image.

## Decision

Option 3. A repository for each image, where a tag is written once and never again, encrypted with the environment's key
and scanned when an image arrives; what is left without a tag goes after a week. The product's images are named by their
digests too: the chart runs the very images whose signatures whoever deploys verified. Those beside it, by the tags
`compose.yaml` pins, which are the ones the laptop runs.

## Consequences

- The nodes pull from one place, with a permission that only pulls (ADR 252), and an image that disappears from its
  origin does not stop a node.
- Copying nine images is a step of the first deployment, and copying four a step of each version. They are copied with a
  tool that keeps the digest, so that the one verified is the one that runs.
- The images are for x86-64, and so are the nodes. Arm machines are cheaper ([the cost](../operations/cloud-cost.md)) and
  would need the images built for both.
- Until the first version is published, there is nothing to copy: nobody could deploy yet.
