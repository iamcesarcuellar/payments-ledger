# 189. An inventory of components, checked against the licences

[Español](../es/adr/0189-an-inventory-of-components-checked-against-the-licences.md)

- Status: accepted; amends [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md)
- Date: 2026-12-03

## Context

NOTICE listed the third-party files of the repository and the tools of the checks, and `make audit` looked for binding
licences among the dependencies (ADR 150), but nothing said what each image carries once built: the packages of its
base, the Java runtime, the libraries of each service, the packages of the panel's bundle. Whoever runs an image, and
whoever has to answer whether a vulnerability published tomorrow touches it, needs that list in a standard form, and
the licences of what the images distribute have to be honoured by the images themselves.

## Considered options

1. SPDX, written by Trivy.
2. CycloneDX, written by Trivy.
3. Another tool for the inventory (Syft) beside Trivy for the audit.

## Decision

Option 2: CycloneDX 1.7 in JSON, written by the Trivy the audit already runs (pinned in `compose.yaml`).

- **`make sbom`** writes one inventory per image this project builds and one for the repository into `target/sbom`,
  which git ignores. The images are built by the command the stacks use, saved to files and read by Trivy offline,
  never through the Docker socket. The repository's lists the backend's dependencies, as its poms declare them, and the
  panel's, from its lockfile, those of its build and tests included.
- **What Trivy cannot see is added, and says so.** The Java runtime that `jlink` makes has no package database to
  name it: `make sbom` adds it to each Java image's inventory, read from the runtime's release file, where the build
  writes who built the JDK it was linked from and its full version, with a property that tells it was added this way.
  The panel's bundle has no `node_modules`: its image keeps each package's `package.json` (ADR 188), where Trivy finds
  it with its version.
- **Checked against the licences.** `make audit`'s `inventory` check writes the inventories and compares them with
  NOTICE's list of the images' packages (kind, name and licence, without versions): every package found in an image
  besides the project's own modules has its line, and every line names a package some image carries, so that adding,
  removing or renaming one changes the list in the same commit. Every licence of that list that asks more than keeping
  a notice (the EPL, the LGPL, the GPL with the Classpath exception, and any other not named as notice-only) has its
  exception in `.trivyignore.yaml`, with its reason and its review date (ADR 182). A licence is read from each
  package's own declaration; where a package offers a choice (OR), one choice that passes is enough.
- **Kept.** The CI's audit job keeps the inventories it wrote for thirty days, as an artifact of its run.

CycloneDX over SPDX: both are standards and Trivy writes both; CycloneDX carries the components' package URLs, licences
and properties in one shape that the comparison reads with a few lines of `awk`, and the attestation of the release
accepts it (ADR 194).

## Consequences

- An inventory says what a tool found in an image on the day it ran. It is not a certification, nor a promise that
  nothing in the image is vulnerable.
- A new dependency of a service or of the panel's bundle fails the audit until NOTICE has its line, and, if its
  licence asks more than a notice, until its exception is written.
- The images carry their notices: each Java library's inside its jar, the Java runtime's under its `legal` folder, and
  the panel's packages' under `/usr/share/licenses/web`.
