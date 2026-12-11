# 303. The inventories are attested by actions/attest

[Español](../es/adr/0303-the-inventories-are-attested-by-actions-attest.md)

- Status: accepted; amends [ADR 194](0194-the-images-are-signed-and-attested-with-the-first-version.md)
- Date: 2026-12-11

## Context

`release.yml` attested each image's inventory with `actions/attest-sbom`
([ADR 194](0194-the-images-are-signed-and-attested-with-the-first-version.md)). In version 1.0.0's run, its four steps
warned that the action is deprecated: GitHub folded it into `actions/attest` with its version 4.0.0, and
`actions/attest-sbom` now only calls `actions/attest` with the same inputs, after printing that warning. The
attestations of 1.0.0 were made and are valid. The workflow runs only on a version's tag and publishes what it builds,
so it cannot be tried without publishing.

## Considered options

1. Keep `actions/attest-sbom` until GitHub removes it.
2. `actions/attest`, which GitHub names in its place, with the same inputs.
3. Attest with a tool of another source, such as cosign, in the workflow.

## Decision

Option 2. The four steps that attest the inventories use `actions/attest` 4.2.2, pinned by its full commit
(`1e69f48acb82d1966a394da916b4c1698aa569d6`), with the inputs they had: the image's name in the registry
(`subject-name`), its published digest (`subject-digest`) and its inventory (`sbom-path`). Read in its documentation
and its code, against 4.1.0, the version the deprecated action called for 1.0.0:

- **Type**: an inventory in CycloneDX gives the predicate type `https://cyclonedx.org/bom`, with the whole inventory as
  its predicate; the code that makes it is the same in both.
- **Subject**: the name and the digest given. 4.2.2 also takes the other SHA-2 digests, and reads the runner's list of
  artifacts only when no subject is given.
- **Where**: signed with the workflow's identity through Sigstore's public instance, and kept in the repository's
  attestations. Neither version pushes it to the registry unless `push-to-registry` is set, which the workflow does
  not set, and without it neither writes what `create-storage-record` asks for.

The deprecated action raised Node's limit on an answer's headers to 32 KB, for registries that answer with long headers
when an attestation is pushed to them; with no such push, the steps do not need it. `actions/attest-build-provenance`, which attests the provenance, is a
wrapper of `actions/attest` too, but GitHub has not deprecated it and lets existing workflows keep it: it stays.

## Consequences

- For whoever verifies an image, nothing changes: the same command, with
  `--predicate-type https://cyclonedx.org/bom`, verifies the inventories of 1.0.0 and those of the next version.
- The run no longer warns. The change is checked by actionlint in `make lint` and by reading; it is proved by its first
  run, the next version's.
- A newer `actions/attest` comes with Dependabot's round of the actions, as every other action does (ADR 302).
