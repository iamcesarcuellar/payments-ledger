# 200. The cluster's images are loaded, never pulled

[Español](../es/adr/0200-the-clusters-images-are-loaded-never-pulled.md)

- Status: accepted; amended by [ADR 234](0234-the-commands-of-the-changes-of-version.md) and
  [ADR 264](0264-three-nodes-on-request.md)
- Date: 2026-12-03

## Context

The local cluster (ADR 195) runs the images this machine builds, the same ones `make up` and `make test-stack` run,
and the images of its dependencies that `compose.yaml` pins. Nothing is published to a registry before the first
version (ADR 194), and the environment must run what was just built, not an older image under the same name; an image
the node lacks must be named at once, not waited for.

## Considered options

1. A registry inside the cluster or beside it, the images pushed to it and pulled by the node.
2. The images copied from this machine's Docker into the node, every workload with the pull policy `Never`.

## Decision

Option 2, by the `loaded-images` module, which runs `deploy/cluster/cluster.sh load`.

- **The product's four images** (api, worker, simulator and web), as compose builds them, under one tag made of their
  identifiers (`local-` and twelve characters): a rebuilt image is a new tag, so its pods are replaced, and an image
  never changes under a tag the cluster already ran.
- **The dependencies' images** (PostgreSQL, Kafka and the entrance's web server) under the references `compose.yaml`
  pins. One this machine lacks is pulled first, as compose pulls what it lacks; one pinned by its digest is then named by
  its tag, which the node knows it by.
- **Loaded with kind's own command** (`kind load docker-image`), only those the node does not hold already; then the
  node is asked for each one, which must hold it with the identifier it has on this machine.
- **Never pulled in the cluster.** Every workload asks for its image with the pull policy `Never`. A pod whose image is
  not in the node is named within seconds, with its image, by the wait of `make cluster-up` (ADR 203), which stops
  Terraform instead of waiting out its time.

## Consequences

- Each image is in Docker's storage twice, on the machine and in the node, until the cluster is destroyed.
- A change to the product's code reaches the cluster once its images are built again (`make up` builds them, and so
  does `make test-cluster`) and `make cluster-up` runs again: they are loaded under their new tag, and the chart is
  upgraded.
- A real environment pulls signed images from a registry (ADR 194); the chart's values say where (ADR 190).
