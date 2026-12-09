# 196. The cluster's tools, downloaded pinned and checked

[Español](../es/adr/0196-the-clusters-tools-downloaded-pinned-and-checked.md)

- Status: accepted; amended by [ADR 226](0226-argo-rollouts-as-the-controller-of-the-changes.md) and
  [ADR 263](0263-strimzis-operator-runs-the-three-brokers.md)
- Date: 2026-12-03

## Context

The local cluster (ADR 195) and its environment (ADR 197) need kind, kubectl and Terraform on the machine that runs
them, a laptop or the CI's runner. Nothing may be installed in the system, nothing written into the user's home
(`~/.kube`, `~/.terraform.d`, `~/.config`, `~/.cache`), and a tool must be the same, byte for byte, wherever it runs.
kind creates its nodes through Docker, and no container of the repository mounts Docker's socket.

## Considered options

1. Each tool from the system's package manager.
2. Each tool in a container: kind would need Docker's socket mounted in it.
3. Each tool from the file its project publishes, at a pinned version, checked against the SHA-256 its project
   publishes, into a folder of the repository's own.

## Decision

Option 3, as `make cluster-tools` (`deploy/cluster/tools.sh`), which every command of the cluster runs first.

- **Pinned.** `deploy/cluster/tools.env` names each tool's version and the checksum of the file downloaded for Linux on
  x86-64: kind v0.33.0 (its release's asset), kubectl v1.37.0 (the version the cluster runs, from Kubernetes' release
  site) and Terraform 1.17.3 (HashiCorp's release archive). The Makefile and the scripts read the same file.
- **Checked.** A download whose checksum differs is removed and the command fails, naming the file. Only curl,
  sha256sum and unzip run.
- **Kept apart.** The programs go into `bin/` (git ignores it), each under a name that carries its version, so that
  another version is another file and a program already there is not downloaded again. Every tool gets its home inside
  `target/cluster`: the kubeconfig, kubectl's cache, Terraform's data, its providers' cache and its settings
  (`deploy/terraform/terraform.rc`, with no check for a newer version), Helm's settings and caches when the Terraform
  provider uses them, and the temporary files. Docker keeps reading the machine's own settings. Every kubectl command
  names the cluster's context.
- **Helm** is not downloaded: Terraform's Helm provider carries Helm's library, and the chart's checks keep their own
  image (ADR 193).
- **The CI** runs the same make target, with the same versions and checksums.

## Consequences

- A new version of a tool is a new line in `tools.env`, with the checksum its project publishes for it; the old file
  stays in `bin/` until it is removed by hand.
- The downloads are for Linux on x86-64, the laptop's and the runner's platform; another platform needs its own lines.
- The check that nothing is left (`make test-cluster`) compares the machine's home before and after, and finds nothing
  written there.
