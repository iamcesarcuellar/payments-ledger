# 301. The version is one number, written by one command

[Español](../es/adr/0301-the-version-is-one-number-written-by-one-command.md)

- Status: accepted
- Date: 2026-12-10

## Context

The product's version was written in several places, each by hand: `0.1.0-SNAPSHOT` in the backend's root pom and in
the parent of each of its modules, `0.1.0` in the panel's `package.json` and in the chart's `version` and `appVersion`.
The API's document said `v1`, the version of its paths, not the product's. The images take theirs from
`LEDGER_VERSION`, which only the release gives ([ADR 194](0194-the-images-are-signed-and-attested-with-the-first-version.md)).
The chart's tests expected the images' tag `0.1.0`, and the repository had no citation file. Nothing kept these places
in step: a version could be published with one of them behind.

## Considered options

1. Each place by hand at each version, with a list of the places in the documents.
2. Each tool's own command: Maven's for the poms, the package manager's for the panel, and the chart by hand. Three
   commands, one of them easy to forget, and the API's document still says `v1`.
3. One command that writes the version in every place, the API's document taken from the API's build, and a check of
   `make lint` that fails while one place carries another number; the release refuses a tag whose commit carries
   another version.

## Decision

Option 3. `make version VERSION=<major.minor.patch>` writes the version into the backend's root pom and the parent of
each module, the panel's `package.json`, the chart's `version` and `appVersion`, and `CITATION.cff`
(`deploy/docs/version.mjs`); then `make openapi` writes the API's document from an API built with it, and
`make api-reference` its Spanish copy. The API reads the version from its settings, `spring.application.version`,
which Maven writes from the project's version when it builds; an application started without those settings, as the
tests' is, says `unreleased`, as an image built without a version does.

The `version` check of `make lint` fails on each place that carries another version than the backend's root pom, and
`release.yml` runs the same check with the version of its tag before it builds anything. The chart's tests give the
chart numbers of their own, so they stay the same from one version to the next. The chart that Terraform installs for
the brokers keeps its own number: it is not the product.

## Consequences

- A version is written once, and one that is not written everywhere fails `make lint` and the CI's static analysis.
- The API's document carries the product's version, and its paths keep `/api/v1`: a client tells an incompatible change
  of the API by its path ([what changes within /api/v1](../api/README.md#what-changes-within-apiv1)), and a release by
  the document. The change of the document's version is not an incompatible one: `make test-contracts` reports none.
- The images' label `org.opencontainers.image.version` still comes from `LEDGER_VERSION`: `unreleased` in a local
  build, the tag's version in the release, which refuses to publish when the repository carries another.
- The examples of the chart's tests that give a tag of their own, such as `0.1.0`, keep it: it is a value the test
  gives, not the product's version.
