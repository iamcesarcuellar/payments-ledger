# The images

[Español](../es/operations/images.md)

What each container image carries and how its contents are listed, for whoever builds, runs or audits them.

The product runs four images that this project builds: `payments-ledger-api`, `payments-ledger-worker` and
`payments-ledger-simulator`, from [backend/Dockerfile](../../backend/Dockerfile), and `payments-ledger-web`, from
[web/Dockerfile](../../web/Dockerfile). The stacks build their own; a version's are published with it
([Publishing](#publishing)).

## Building one

```sh
docker compose build api worker simulator web     # what make up, make test-stack and make sbom run first
```

- **The bases** are pinned in each Dockerfile by their tag and their digest, and named alike in `compose.yaml`'s
  `x-base-images`; `make lint` fails when they differ ([ADR 187](../adr/0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md)).
- **What goes in** ([ADR 188](../adr/0188-what-each-image-carries-and-what-it-leaves-out.md)): each image starts empty
  and takes from its base only what its service runs and the files that name the distribution, with the base's
  package database kept to those packages. The Java images carry the C library, a Java runtime made by
  `jlink` of the modules the services use, and the service's layers; the panel's, nginx and the libraries it links
  to, its configuration and the built panel. No shell, no package manager, no compiler.
- **Layers**: the dependencies are resolved from the `pom.xml` files and the lockfile before the sources are copied, so
  a change of code rebuilds only the last layers. The Dockerfiles use no cache mounts and no heredocs, and build with
  or without BuildKit.
- **Labels**: the commit comes from `LEDGER_REVISION` (the Makefile sets it from git, with `-dirty` when the working
  tree has changes not committed) and the version from `LEDGER_VERSION` (`unreleased` by default).
- **The builds' downloads**: Maven's wrapper and Maven read from Maven's public repository, or from the mirror that
  `MVNW_REPOURL` and `MAVEN_ARGS` name, as the CI does ([ADR 150](../adr/0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md)).

To see what an image is, as a command measures it:

```sh
docker image inspect --format '{{.Size}} bytes, {{len .RootFS.Layers}} layers, user {{.Config.User}}' payments-ledger-api
docker image inspect --format '{{json .Config.Labels}}' payments-ledger-api
```

There is no shell to open in a container. To look at a file, copy it out (`docker cp <container>:/path .`); for a Java
service's thread dump, send its JVM `SIGQUIT` (`docker kill --signal=QUIT <container>`) and read its output.

## How patches arrive

A base's system patches arrive with a newer base, never with an upgrade at each build. Dependabot reads the two
Dockerfiles once a month ([ADR 302](../adr/0302-dependabot-proposes-version-updates-once-a-month.md)) and proposes a
newer digest or tag; the change is made by hand on a branch, in the Dockerfile and in `x-base-images` together, and
goes through the CI. It reads as well the pin of FFmpeg, which only the captures
run, in `deploy/captures/ffmpeg.Dockerfile` ([ADR 298](../adr/0298-ffmpegs-image-is-watched-and-hardened-as-the-others.md)).
`make audit` runs on every push: a high or critical finding
in an image fails it, with a fix published or not ([ADR 182](../adr/0182-what-a-finding-breaks-and-how-an-exception-is-kept.md)).
Where the base does not carry a fix yet, the Dockerfile pins the package at the version that closes it, right under a
line of this form (the panel's image has one today):

```dockerfile
# fix: <package>=<version> closes <CVE identifier>; review by <date, at most three months ahead>
```

`make audit` fails on such a line past its date, on a package added without one, and on any `apk upgrade`. The line
goes when a newer base brings the fix.

## Reading an image's inventory

```sh
make sbom
```

writes, into `target/sbom` (which git ignores), one inventory of components per image and one of the repository, in
CycloneDX 1.7 (JSON), as Trivy finds them ([ADR 189](../adr/0189-an-inventory-of-components-checked-against-the-licences.md)):

| File | What it lists |
| --- | --- |
| `payments-ledger-api.cdx.json`, `-worker`, `-simulator` | the base's packages the image keeps (apk), the Java runtime (generic), and the service's Java libraries (maven) |
| `payments-ledger-web.cdx.json` | the base's packages the image keeps (apk) and the packages of the panel's bundle (npm) |
| `repository.cdx.json` | the backend's dependencies as its poms declare them, and the panel's, from its lockfile, those of its build and tests included |

Each package has its name, its version, its package URL (`purl`) and the licenses Trivy finds for it, which are none
for some Java libraries. The Java runtime is added by `make sbom` itself, with its license, since no package database
names it: its component carries the property `payments-ledger:AddedBy`. To list what an image carries, or to look for known vulnerabilities in it again later from its inventory alone:

```sh
grep -o '"purl": "[^"]*"' target/sbom/payments-ledger-api.cdx.json | sort -u
docker compose --profile checks run --rm -T check-trivy sbom --quiet /repository/target/sbom/payments-ledger-api.cdx.json
```

`make audit` writes them again and checks them against [NOTICE](../../NOTICE), as
[testing](../testing.md#dependencies-licenses-secrets-and-images) says.

An inventory says what a tool found in an image on the day it ran: it is not a certification, nor a promise that
nothing in it is vulnerable.

## Publishing

`.github/workflows/release.yml`, run by hand on a version's tag, publishes the four images to the repository's
packages, as `ghcr.io/iamcesarcuellar/payments-ledger-<name>:<version>`, with the attestations of their provenance and
their inventories ([ADR 194](../adr/0194-the-images-are-signed-and-attested-with-the-first-version.md)). It refuses a
tag whose CI did not pass, or whose commit carries another version
([ADR 301](../adr/0301-the-version-is-one-number-written-by-one-command.md)).

Each image's inventory is attested by `actions/attest`, which GitHub names in place of `actions/attest-sbom`, now
deprecated ([ADR 303](../adr/0303-the-inventories-are-attested-by-actions-attest.md)). For whoever reads them, the
attestations stay as version 1.0.0 left them: one per image, of type `https://cyclonedx.org/bom`, whose subject is the
image's name in the registry and its published digest, signed with the workflow's identity and kept in the repository's
attestations, not in the registry. Those of 1.0.0 were written by `actions/attest` too, called by the deprecated action;
the same command verifies them and the next version's:

```sh
gh attestation verify oci://ghcr.io/iamcesarcuellar/payments-ledger-api:1.0.0 \
  --repo iamcesarcuellar/payments-ledger --predicate-type https://cyclonedx.org/bom
```

Not proved until the next version is published: the workflow runs only on a version's tag and publishes what it
builds, so the change of its four steps is checked by actionlint in `make lint` and by reading, and its first run is
the next version's.
