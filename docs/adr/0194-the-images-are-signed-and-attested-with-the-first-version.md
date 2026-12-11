# 194. The images are signed and attested with the first version

[Español](../es/adr/0194-the-images-are-signed-and-attested-with-the-first-version.md)

- Status: accepted; amended by [ADR 303](0303-the-inventories-are-attested-by-actions-attest.md)
- Date: 2026-12-03

## Context

No image of this project has been published: the stacks build their own. Whoever runs a published image needs to know
that it was built from this repository, from which commit and by which workflow, and what it carries (ADR 189), and to
check it without trusting the registry. The publication happens with version 1.0.0; the flow that will do it is written
now, so that it is reviewed and validated with the rest, and runs for the first time then.

## Considered options

1. Sign with a key pair (cosign), the private key kept as a secret of the repository.
2. Sign without a kept key, with the workflow's own identity through Sigstore, using cosign in the workflow.
3. GitHub's artifact attestations: the provenance of the build and the inventory of components, signed without a
   kept key with the workflow's identity through Sigstore, by GitHub's own actions.

## Decision

Option 3: `.github/workflows/release.yml`. It runs by hand only (`workflow_dispatch`, with the version), never on a
push or a schedule, and only on the tag of that version (`v1.0.0`), on a commit whose CI passed; it refuses anything
else before it builds.

1. **Build and test.** `make test-stack` builds the four images from the tag, with the version and the commit in their
   labels (ADR 188), and runs them as the stack under test; then each image's identifier is kept.
2. **Inventory.** `make sbom` writes each image's inventory (CycloneDX, ADR 189).
3. **Publish what was tested.** Each image is pushed to the repository's packages
   (`ghcr.io/iamcesarcuellar/payments-ledger-<image>:<version>`) only if its identifier is the one tested; its
   digest is kept.
4. **Attest.** The provenance of the four images (`actions/attest-build-provenance`) and the inventory of each
   (`actions/attest-sbom`), each signed with the workflow's identity through Sigstore and kept by GitHub beside the
   repository, by the image's digest. No key is kept anywhere: the signature is tied to this repository, this workflow
   and the tag it ran on.

Only GitHub's own actions are used, pinned by their full commits, as in the CI (ADR 150); the job alone gets the
permissions to write packages and attestations and to ask for its identity.

**What it needs to run**: a version's tag on a main whose CI passed, and the authorization to publish; the packages are
made public once published. It is validated as a workflow by actionlint, in `make lint`.

**How a downloader verifies an image**, with GitHub's command line:

```sh
gh attestation verify oci://ghcr.io/iamcesarcuellar/payments-ledger-api:1.0.0 \
  --repo iamcesarcuellar/payments-ledger
gh attestation verify oci://ghcr.io/iamcesarcuellar/payments-ledger-api:1.0.0 \
  --repo iamcesarcuellar/payments-ledger --predicate-type https://cyclonedx.org/bom
```

The first checks the provenance (which repository, workflow, commit and tag built the image of that digest); the
second, the inventory attested for it. Then the chart is given that digest (`images.api.digest`), so that the cluster
runs exactly the image verified (ADR 190).

## Consequences

- Nothing is published or signed until 1.0.0, and nothing claims otherwise.
- A signature says who built an image and from what; not that the image has no vulnerability.
- Sigstore's public instance records each signature in its public transparency log, as it does for every public
  repository that attests.
