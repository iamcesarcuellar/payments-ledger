# 203. The cluster's commands, and the deployment rehearsal

[Español](../es/adr/0203-the-clusters-commands-and-the-deployment-rehearsal.md)

- Status: accepted; amends [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md); amended by
  [ADR 217](0217-the-observability-inside-the-local-cluster.md),
  [ADR 219](0219-a-node-of-four-processors-for-the-rehearsal.md),
  [ADR 234](0234-the-commands-of-the-changes-of-version.md) and
  [ADR 268](0268-what-the-ci-runs-of-the-measures.md)
- Date: 2026-12-03

## Context

The local environment (ADR 197) must come up with one command and go away with another, and everything the
development stack offers through `docker compose exec` (the demo data, the invariants, the operations of the events
and the seals) must have its equivalent on the cluster. A pod that cannot start must be named at once: a wait that runs
out its time on an image that is missing, or on a migration that failed, says nothing for minutes. And a deployment
that worked once on a laptop says nothing of the next change: every change must go through the same deployment, from
nothing to nothing, in the CI.

## Considered options

1. Wait with Helm's own wait and `kubectl rollout status`, each until its time runs out.
2. Wait by asking the cluster, at short intervals, for what is not ready and for what cannot start, and stop at the
   first failure, named.
3. In the CI, a published action that creates a kind cluster, and steps of its own after it.
4. In the CI, the same make target as on a laptop, with the same tools and checksums.
5. The rehearsal on main only, or once a night.

## Decision

Options 2 and 4, on every change.

- **`make cluster-up`** (`deploy/cluster/up.sh`) applies the environment, refusing while the development stack runs
  (one stack at a time), and waits: while Terraform applies, a watcher (`deploy/cluster/wait.sh`) asks the cluster every
  two seconds whether a pod was refused (Pod Security, a quota), lacks its image, lacks a Secret or a key, does not stay
  up, or whether a job failed, and stops Terraform at the first, with the pod or job, why, and its last lines. Then it
  waits until every Deployment and StatefulSet has its replicas ready by their probes, the same way. It ends with the
  addresses, the synthetic account and the time it took. **`make cluster-down`** destroys it with Terraform and checks
  that nothing is left: no container, network, volume or kubeconfig context.
- **Operations** take `ON=cluster` (`deploy/cluster/operate.sh`): what compose runs in a container runs in the
  cluster's own pod, through `kubectl exec`, with the same program of the same image. One that acts on every replica's
  memory (a drill, a consumer's state) runs in each; a rebuild of the projection runs only where its worker has one
  replica, and says how to scale it otherwise. The demo data is loaded through the entrance.
- **`make test-cluster`** (`deploy/test/cluster.sh`, [testing](../testing.md)) builds the images, brings the
  environment up with `make cluster-up`'s command, runs every check even when one before it failed, kills a pod of
  each workload and checks again, saves every workload's logs and checks them (ADR 179), and destroys everything with
  `make cluster-down`'s command, last, also when a check failed or the run was interrupted. It fails when any check
  failed, and names them.
- **In the CI** it is a seventh job, *Deployment rehearsal on a local cluster*, which loads the cached pinned images
  and runs `make test-cluster` on the runner's Docker. The tools come from the same files, checked against the same
  checksums (ADR 196); the actions are pinned by commit; the job reads the repository and nothing else, and has no
  secret. It keeps the workloads' logs and the reports for five days with every run that is not cancelled, passed or
  failed. It runs beside the other jobs, and main's rules require it as they require them (ADR 150).

## Consequences

- No change reaches main unless the chart installs on a fresh cluster, its migrations run before its services, every
  workload gets ready within its limits, and the checks pass.
- The rehearsal shows one node, one PostgreSQL and one Kafka on one machine: not another cluster, not a cloud, not a
  load.
- The CI's job downloads the node image at each run, and needs Docker's memory for the whole cluster; it takes about as
  long as the stack under test, beside which it runs.
- A check added to the rehearsal is one function of `deploy/test/cluster.sh`, run on the laptop and in the CI alike.
