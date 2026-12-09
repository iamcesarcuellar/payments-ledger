# 235. The CI rehearses the changes of version in a job of its own

[Español](../es/adr/0235-the-ci-rehearses-the-changes-of-version.md)

- Status: accepted; amends [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md)
- Date: 2026-12-05

## Context

The rehearsal of the changes of version ([ADR 233](0233-the-rehearsals-fault-and-its-checks.md)) is what shows that a
version that breaks an indicator never takes the entrance's traffic. A change that breaks the chart's blue-green form,
the analyses, the controller's access to Prometheus or the change command has to fail the CI before it reaches main.
The CI's longest job, Full stack, takes 13 to 17 minutes; the CI must not take longer because of this rehearsal. Run
whole, from nothing to nothing, the rehearsal needs the product's images built, a cluster with the observability, the
demo, a load, and three changes of about four to six minutes each.

## Considered options

1. Inside the deployment rehearsal's job, after its own checks: it would run past Full stack.
2. A job of its own, in parallel with the others, running every case: it would run past Full stack too.
3. A job of its own running the cases that fit before Full stack ends, the most important first; the rest on the
   development machine, before each change of the form, the analyses or the commands is pushed.

## Decision

Option 3: the job `versions`, named "Version change rehearsal on a local cluster", one of the checks main requires.
It runs `make test-versions` on a node of the runner's four processors (`CLUSTER_CPUS=4`,
[ADR 219](0219-a-node-of-four-processors-for-the-rehearsal.md)), with `VERSIONS_CASES=b`: the change to a version broken
from birth, which shows the property the form exists for, that a version which breaks an indicator never answers the
entrance. The good change with a migration (a) and the return after the switch (c) run on the development machine with
the whole rehearsal; the migration rule they rely on is checked at every change by the Contracts job
([ADR 227](0227-every-migration-leaves-the-version-before-working.md)).

The job reads the deployment rehearsal's cache of images by its prefix and the full stack's Maven cache, and writes
neither ([ADR 224](0224-only-mains-runs-write-the-ci-caches.md)). It keeps its summary, with the time of each step, and
its reports on every run that was not cancelled, green included.

## Consequences

- Eight checks guard main.
- A change that breaks only the good change or the return after the switch is caught on the development machine, not
  by the CI.
- The job pulls at each run what the deployment rehearsal's cache does not hold, since that rehearsal runs the default
  form: Argo Rollouts' controller, 135 MB. curl, which the checks' traffic runs in, is in that cache already: the
  deployment rehearsal runs the API guide's examples in it.
