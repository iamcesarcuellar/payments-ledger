# Changes of version

On the local cluster in the blue-green form ([cluster](cluster.md#two-versions-at-once)), a new version of the product
comes up whole beside the one that serves, receives only test traffic until the indicators of the
[objectives](objectives.md) are measured on it, and then takes all the traffic at once; if an indicator breaks after the
switch, the traffic goes back to the version before by itself
([ADR 225](../adr/0225-versions-change-blue-green-not-by-percentages.md) to
[ADR 236](../adr/0236-the-chart-upgrader-runs-every-minute.md)). It is a local environment of one node, with one
replica per service: what is said here was measured there. With three nodes and two replicas of the API, only
[one experiment](chaos.md#drain) was made, a change of version while a node is emptied.

![Three changes of version. A version that holds: the new one gets only test traffic, is measured, takes everybody's requests at once and is measured again. One that breaks before it serves: it is retired, and everybody's requests never left the version before. One that breaks once it serves: the requests go back to the version before by themselves.](../drawings/version-measured.svg)

What the form keeps, and what it does not:

- **The API.** No request of the entrance reaches a new API before its analysis has held. Before the switch, only the
  checks' test traffic reaches it, through `payments-ledger-api-preview`, a Service no entrance reaches.
- **The worker.** The new version's worker consumes real events from the moment it starts, beside the worker that
  serves and in the same consumer groups, before any analysis has ended
  ([ADR 230](../adr/0230-the-new-worker-consumes-from-birth.md)). Each event still has one effect, whichever worker
  takes it (the inbox), but a worker that applies events wrongly does so on its share of the partitions until its
  version is undone; the analyses see it only through the events' indicators.
- **The thresholds** are the fast-burn rates of the alerts: a version that fails less than that, 1 % of its
  operations for example, passes ([ADR 228](../adr/0228-what-the-analyses-measure-and-their-thresholds.md)).
- **The schema.** The new version's migrations run first, while the version before serves on the new schema: every
  migration must leave the version before working, and `make test-previous` runs the version before's smoke tests on
  the new schema whenever a migration changes
  ([ADR 227](../adr/0227-every-migration-leaves-the-version-before-working.md)).

## In a diagram

What must hold before a version receives the entrance's requests, and what happens when it does not. Two of the five
indicators are measured on the new API alone; the other three, on the whole system.

<!-- names:
Makefile: cluster-change
deploy/chart/templates/versions.yaml: test-traffic, money-availability, money-latency, event-delivery, event-backlog, background-work
-->

```mermaid
flowchart TB
  change["make cluster-change<br/>The migrations run, and the new version<br/>comes up beside the one that serves"]
  before{"Before: with test-traffic alone,<br/>do the indicators hold?<br/>money-availability, money-latency,<br/>event-delivery, event-backlog,<br/>background-work"}
  switch["The entrance's requests to the API<br/>switch to the new version, all at once"]
  after{"After: with those requests,<br/>do they still hold?"}
  new(["The worker, the panel and the simulator<br/>switch too: the new version serves"])
  old(["The version before serves"])
  change --> before
  before -->|"yes"| switch
  before -->|"no, and it answered none of the requests"| old
  switch --> after
  after -->|"yes"| new
  after -->|"no, and the requests go back by themselves"| old
```

## Step by step

1. The cluster in the blue-green form: `make cluster-up CLUSTER_BLUE_GREEN=on`, with the observability inside it. Add
   `CLUSTER_ANALYSIS=rehearsal` for the rehearsal's short windows of the analyses (a minute before the switch, a minute
   and a half after it); the operating ones are five minutes before and ten after.
2. The new version's images on this machine: `make up` then `make down`, or `docker compose build api worker simulator
   web`.
3. `make cluster-change`. It says each step as it sees it, with its time. A change of the rehearsal, with its short
   windows, printed:

   ```text
   01:29:11 the version checks' identity: an organization, a token and two accounts of their own, through the entrance
   01:29:11 the version local-dce4f27eae92 serves (the API's pods 7f648fdc94); changing to local-5282c8d7ca1e
   01:30:29 applied: the migration jobs ran, and the new version is coming up beside the one serving
   01:30:29 the API: Progressing: active service cutover pending
   01:30:38 the new version is up beside the one serving (the API's pods 57fc8469db): only the checks' traffic reaches it
   01:30:38 the analysis before: Running
   01:32:07 the analysis before: Successful
   01:32:07 the entrance's traffic switched to the new version
   01:32:07 the analysis after: Running
   01:33:23 the API: Healthy
   01:33:23 the analysis after: Successful
   01:33:27 the API's change held: the worker, the panel and the simulator switch now
   01:33:27 done: the version local-5282c8d7ca1e serves
   ```

   Loading the images into the node and running the migrations took 78 s there, on the development laptop; then the
   analyses' windows. The first change makes the checks' identity through the entrance, as a person would: an
   organization of its own, *Version checks (synthetic)*, a token that can only record entries and two accounts, kept in
   the Secret `payments-ledger-version-checks`.
4. `make cluster-versions` says at any time which version serves, which one waits beside it, and what each analysis of
   the API said, indicator by indicator.

The signals of each version carry the commit its images were built from, `service.version` (`service_version` in
Prometheus and Grafana): during a change two values run at once
([ADR 232](../adr/0232-the-signals-name-the-version-that-emits-them.md)).

## How it ends

`make cluster-change` ends in error whenever the version asked for does not serve at its end. The script it runs,
`deploy/cluster/versions.sh change`, tells the outcomes apart by its exit code:

| Code | What happened | What serves |
| --- | --- | --- |
| 0 | the change held: both analyses passed and every service switched | the new version |
| 1 | an analysis did not pass: before the switch, the new version never served the entrance; after it, the traffic went back by itself. The command shows what each analysis said, then Terraform applies the version before again, so that what it declares is what runs | the version before, as before the change |
| 2 | the change could not go on, or was refused before it began: what happened and what to do are its last lines | the version before, unless the last lines say otherwise |

After an undone change, the new version's pods stay a little longer (41 to 43 s in the rehearsal's runs), then go;
its worker consumes until they do.

## Going back by hand

`make cluster-change VERSION=<tag>` changes to a version the node holds, as the one before: the tags are in
`target/cluster/versions/last-change.txt`, and `make cluster-versions` names the one serving. It goes through the same
analyses. In the half minute after a change has held, while the pods of the version before are still up, going back to
it is immediate and skips the analyses: Argo Rollouts switches back to pods that are ready.

## A change left half-way

| What the command said | What it means | What to do |
| --- | --- | --- |
| A change of version is under way, or was left halfway | a Rollout is not healthy, or the controller has not seen its last change (`Unseen`) | `make cluster-versions`; wait for the change under way, or finish it as below |
| The API's change held; the worker, the panel and the simulator wait | the change stopped after the API switched (or their switch did not end) | `sh deploy/cluster/versions.sh finish` switches them |
| Terraform could not apply …: a migration job failed | the migration was refused and rolled back; no new pod started, and the schema is as it was. The job's log is kept in `target/cluster/versions/<job>.log`, and its error is shown | correct the migration, build the version again, `make cluster-change` |
| This machine lacks one of the version's images | nothing changed | build the images (`make up`, `make down`) and change again |
| Argo Rollouts' controller did not take the change in 60 s | nothing of the change ran; Terraform declares the version before again | bring the controller back (`kubectl --namespace argo-rollouts get pods` says why it does not run); `make cluster-versions` shows every Rollout healthy once it does; then change again |
| A pod that cannot start, named with why | its image, its settings or its probes; the change is undone | correct it, then change again |
| The change did not end in 1800 s | the analyses or the pods took longer than `VERSION_CHANGE_SECONDS`; the change is undone | `make cluster-versions`, and the pods' logs |
| The checks' token or accounts were refused | the test traffic could not write, so the indicators judge nothing; the new version may be the one refusing them | if it is not, delete the Secret `payments-ledger-version-checks`: the next change makes it again |
| Terraform could not apply … again | the version before still serves, but Terraform's state declares another | `make cluster-change VERSION=<the version that serves>` applies it again |

Each change notes what it saw, with the second it saw it, in `target/cluster/versions/last-change.txt`, and Terraform's
output of its last apply in `target/cluster/versions/apply.txt`.

## Operations during a change

The operations of the product take `ON=cluster` as before ([cluster](cluster.md)), and each says the pod and the
version it runs in. `make projection-rebuild ON=cluster` refuses while a change is under way: the workers of both
versions would go on applying events while it runs in one of them. Between changes, in this form, the movements
projection's worker has one replica, so the rebuild runs at once; `make projection-fingerprint ON=cluster` says when it
is ready again. Measured once on the development laptop: 26,048 movements rebuilt from the start of their topic in
about 20 s, with the same fingerprint as before.

## The rehearsal

`make test-versions` rehearses all of this on a cluster of its own, from nothing to nothing, under a steady load through
the entrance: a good change with a migration, a version that breaks an indicator from birth, and one that breaks it
only once it serves; with `VERSIONS_HALFWAY` the three changes that cannot go on above; with `VERSIONS_BITE`, that its
checks fail when a defence is taken away ([testing](../testing.md#the-changes-of-version)). The CI runs the case broken
from birth at every change.

The figures of the run of 2026-12-06, on the development laptop, with the node held to four processors as the CI's runner
has. They were written down by hand then, and the run's own data were not kept; the next run will say its own:

- **A good version with a migration** took the traffic, and none of the load's 4,658 operations during the change failed. The
  version before had answered 1,654 of the entrance's requests on the new schema with no server error.
- **A version broken from birth** answered none of the entrance's requests, by what each version recorded: its analysis failed on
  the money's latency after 90 s.
- **A version that broke once it served** was caught by the analysis after the switch. The traffic was back on the version before
  31 s after the switch, with 372 of the load's operations failed in that time and none before or after.

Every invariant held after each case, and no event was applied twice. They are measures of that rehearsal, on that
environment, and promise nothing elsewhere: real traffic was not tried, and of a change with several nodes there is
[one experiment](chaos.md#drain).
