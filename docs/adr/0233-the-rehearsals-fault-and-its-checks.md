# 233. The rehearsal of the changes of version, its broken versions and its bites

[Español](../es/adr/0233-the-rehearsals-fault-and-its-checks.md)

- Status: accepted
- Date: 2026-12-05

## Context

Every claim about the changes of version has to come from a rehearsal anyone can repeat: a good change with a migration,
a version that breaks an indicator from birth and one that breaks it once it serves, under a steady load through the
entrance, with figures said as measures of that rehearsal. The broken versions are not changes of the product: no
image that could be published may carry a way to break it.

## Considered options

- For the broken versions: a flag of the product (every image would carry the fault), a version of the code broken on
  purpose in a branch (not repeatable from one commit), or an image of the rehearsal's own built on this machine's
  image and removed at its end.
- For the bites: trust the checks, or show each one fail by taking away what it guards.

## Decision

**The rehearsal's versions.** `deploy/test/versions/` builds, through the compose service `rehearsal-version` (profile
`rehearsal`, which only builds), `payments-ledger-api:rehearsal-<name>`: this machine's API image as it is, with a Java
agent that only rides on the class path. Its sources are compiled there, every warning an error, and never enter the
product's build. It brings:
- a fault, chosen by `LEDGER_REHEARSAL_FAULT`: `slow` (every POST to the API waits a second) or `entrance` (a POST
  that arrives through the entrance, over HTTPS, is answered 503); every Java program of the image, the migration job
  included, refuses to start outside a local environment;
- a migration of its own, numbered after the repository's last: `expand` adds a column, `contract` renames one.

The worker's, the panel's and the simulator's images of a version are this machine's, under the same tag. The tags say
`rehearsal-`, the rehearsal removes them at its end, `make clean` too, and the audit and the inventories read only the
`latest` tag.

**The rehearsal.** `make test-versions` (`deploy/test/versions.sh`) brings the cluster up in the blue-green form with
the rehearsal's windows, loads the demo, starts a steady load of operations that move money through the entrance (the
alerts' rehearsal load), and runs:
- (a) a good version with an expanding migration: no operation of the load failed; both versions served on the new
  schema, the version before answering the entrance with no server error; the panel of the version before worked with
  the new API ([ADR 231](0231-the-api-changes-first-then-the-panel.md)); with the load paused, no event left in the
  outbox or behind in a group, none applied twice across the workers of both versions, every invariant held;
- (b) `slow`: the analysis before failed on money latency, the broken API answered no request of the entrance (what
  each version's pods recorded, by the scheme of the request), the version before serves; what the broken version's
  worker applied, and nothing twice ([ADR 230](0230-the-new-worker-consumes-from-birth.md));
- (c) `entrance`: the analysis before passed, the traffic switched, the analysis after failed and the traffic went
  back by itself; how long until it was seen and until it went back, how many operations failed meanwhile, none after.

It ends with nothing of the cluster left. With `VERSIONS_CASE=a|b|c` it runs one case on a cluster that is up, and
leaves it as it found it.

**The bites.** `VERSIONS_BITE` runs a case on the cluster that is up with one thing taken away, and passes only when the
check that guards it fails: `no-before` (the analysis before removed from a copy of the chart), `no-after` (the analysis
after removed), `always-true` (money latency measured as always met), `migration` (a contracting migration). The copy
of the chart is the environment's Terraform variable `chart`.

## Consequences

- The fault can switch on only where `LEDGER_ENVIRONMENT` is `local`, in an image that exists during the rehearsal.
- The rehearsal's figures are measures of a local cluster of one node, with one replica per service.
- Its time is mostly the cluster's creation and the analyses' windows; the CI runs it in a job of its own
  ([ADR 235](0235-the-ci-rehearses-the-changes-of-version.md)).
