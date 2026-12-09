# 234. The commands of the changes of version, and what Terraform declares

[Español](../es/adr/0234-the-commands-of-the-changes-of-version.md)

- Status: accepted; amends [ADR 200](0200-the-clusters-images-are-loaded-never-pulled.md),
  [ADR 203](0203-the-clusters-commands-and-the-deployment-rehearsal.md) and
  [ADR 217](0217-the-observability-inside-the-local-cluster.md)
- Date: 2026-12-05

## Context

A change of version in the blue-green form ([ADR 225](0225-versions-change-blue-green-not-by-percentages.md)) is a new
tag of the images applied by Terraform, then minutes of Argo Rollouts' work: the new version up, the analysis before,
the switch, the analysis after, and the other services promoted
([ADR 231](0231-the-api-changes-first-then-the-panel.md)). Argo Rollouts can undo a change by itself; Terraform's state
would then still declare the tag that was undone. An apply of other images that nobody follows would start a change
that waits half done. Measured before this change, copying the images into the node took 69 to 97 s of every update.

## Considered options

- Terraform applies and returns, Argo Rollouts does the rest, and a person reads its status.
- A command that applies, follows the change to its end, says what happens as it happens, and after an undone change
  makes Terraform declare again what runs.

## Decision

The second. `make cluster-change` (`deploy/cluster/versions.sh change`) changes to this machine's images (or to a
version the node holds, `VERSION=<tag>`, to go back by hand):
1. It refuses a change while another is under way or was left half done, and keeps the windows of the analyses the
   cluster was brought up with, which Terraform's state keeps ([ADR 228](0228-what-the-analyses-measure-and-their-thresholds.md)).
2. Terraform loads the images and applies the chart with their tag; the migration jobs run first, the version before
   serving ([ADR 227](0227-every-migration-leaves-the-version-before-working.md)).
3. It follows the API's Rollout and says each step: the new version up beside the one that serves, each analysis,
   the switch, a return; a pod that cannot start, a controller that does not take the change in a minute, or a change
   that does not end in 30 minutes stops it.
4. When the API's change holds, it promotes the panel, the worker and the simulator; when it does not, it aborts them
   and Terraform applies the tag before again, so that what it declares is what runs.

It ends with 0 when the version asked for serves, 1 when an analysis undid it, 2 when it could not go on or was
refused, and says which version serves and what to do next. Each change notes its events, with their second, in
`target/cluster/versions/last-change.txt`, which the rehearsal reads. `make cluster-versions` says which version
serves, which waits, and what each analysis said.

`make cluster-up` on a cluster that is up keeps its form, the windows of its analyses unless they are named, and in the
blue-green form the version it serves: there a version changes by `make cluster-change` alone.

The node keeps the images of the versions it ran: a version it holds whole is not loaded again, and an image it holds
under another tag is named again there, not copied.

## Consequences

- An operator learns the outcome from the command and its code; `make` turns any failure into its own 2, so a script
  that needs to tell 1 from 2 calls `versions.sh` itself.
- Going back by hand to the version before while its pods are still up, in the half minute after a change, is
  immediate and skips the analyses: Argo Rollouts switches back to a ReplicaSet that is ready.
- A change can stop after the API's change held, the others still waiting (`VERSION_CHANGE_UNTIL=api`, for the
  rehearsal's check of the panel); `versions.sh finish` switches them.
