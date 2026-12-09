# 232. The signals name the version that emits them

[Español](../es/adr/0232-the-signals-name-the-version-that-emits-them.md)

- Status: accepted; amends [ADR 207](0207-the-model-of-the-signals-names-units-labels-and-a-cap-on-series.md)
- Date: 2026-12-05

## Context

The signals' resource named the service, its namespace, its instance and its environment
([ADR 207](0207-the-model-of-the-signals-names-units-labels-and-a-cap-on-series.md)), not its version. During a change
two versions run at once, and the analyses, the dashboards and whoever reads a log have to tell them apart. Each
version's pods carry the template's hash in their names, which tells two pods apart, not which commit they run.

## Considered options

1. The hash in the pod's name only: the analyses can use it, a person cannot map it to a commit.
2. The image's tag: on the local cluster a tag made of the images' identifiers, elsewhere a release's name.
3. The commit the image was built from, which every image already carries in its labels
   ([ADR 188](0188-what-each-image-carries-and-what-it-leaves-out.md)).

## Decision

Option 3. The image sets `LEDGER_REVISION` to the commit it was built from (`unknown` without one), and the services
put it in the resource as `service.version`: on every metric, span and record they export, and in the `service.version`
field of every line of their standard output. Prometheus keeps it as the label `service_version`.

## Consequences

- One value per process, so it adds no series of its own; two run at once only during a change, and each change adds a
  value that stays until the retention drops it. The catalogue bounds it at four, what the rehearsal of the changes of
  version leaves in one Prometheus, and the cap on series counts it like any label.
- The analyses select the new version's pods by their names, which carry the hash; the version is for people, the
  dashboards and the logs.
- An image built from a tree with uncommitted changes says so (`-dirty`); the rehearsal's versions add the case's name.
