# 225. Versions change blue-green, not by percentages

[Español](../es/adr/0225-versions-change-blue-green-not-by-percentages.md)

- Status: accepted; amends [ADR 190](0190-the-charts-shape-and-what-it-leaves-outside.md) and
  [ADR 193](0193-the-chart-is-checked-without-a-cluster.md); amended by
  [ADR 264](0264-three-nodes-on-request.md)
- Date: 2026-12-05

## Context

The chart replaced a service's pods one at a time ([ADR 190](0190-the-charts-shape-and-what-it-leaves-outside.md)):
each new pod took traffic as soon as its readiness probe passed, nothing measured the new version before it served,
and nothing took it back. Measured on the local cluster under a steady load of operations that move money through the
entrance, an update of the images replaced every service at once, rebalanced each consumer group two to four times,
and left the simulator's path without a pod for a few seconds (8 requests of 6,978 unanswered, all through it). A
version that answers its probe but breaks an objective would have served everyone until someone noticed.

## Considered options

1. Rolling updates, as before, with a check after them: the broken version has served by then.
2. A canary: a share of the real traffic goes to the new version, growing while it holds. Part of the people who use
   the product meet the unmeasured version, and on one node with one replica per service the shares are coarse.
3. Blue-green: the new version comes up whole beside the one that serves and receives only test traffic, through an
   address of its own, until its indicators are measured; then all the traffic switches at once, and the version
   before stays ready for a while to take it back.

## Decision

Option 3, as a form of the chart chosen by a value: `versionChange.strategy` is `rolling` by default, the form of
before, and `blueGreen` makes the API, the worker, the panel and the simulator Rollouts of Argo Rollouts
([ADR 226](0226-argo-rollouts-as-the-controller-of-the-changes.md)), with the same pods, probes, limits, security
contexts and network policies. The local environment brings it up with `make cluster-up CLUSTER_BLUE_GREEN=on`.

In the local environment's blue-green form every service runs one replica, and the worker one pod with all its
consumers: two whole versions must fit the node during a change. Measured at the peak of a change, the node used at
most 5.3 GiB of its 12 in the rehearsal's runs on the development laptop, and 5.7 GiB in the CI's first run.

## Consequences

- No request of the entrance reaches a new API before its analysis held
  ([ADR 228](0228-what-the-analyses-measure-and-their-thresholds.md)). The worker is another matter: it consumes from
  birth ([ADR 230](0230-the-new-worker-consumes-from-birth.md)).
- The rehearsal of the changes of version runs one replica per service: several replicas of a version, their
  disruption budgets and their spread across nodes are configuration it does not exercise.
- Who installs the chart without Argo Rollouts keeps the rolling form, unchanged.
- During a change the cluster holds two versions: about twice the product's memory.
