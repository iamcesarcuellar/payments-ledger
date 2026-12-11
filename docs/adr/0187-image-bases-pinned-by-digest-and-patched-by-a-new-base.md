# 187. Image bases pinned by digest, patched by a new base

[Español](../es/adr/0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md)

- Status: accepted; amends [ADR 10](0010-container-images.md), [ADR 148](0148-static-analysis-every-warning-is-an-error.md) and [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md); amended by
  [ADR 302](0302-dependabot-proposes-version-updates-once-a-month.md)
- Date: 2026-12-03

## Context

The images this project builds (the three Java services and the panel) started from bases pinned by their tag only,
named in `compose.yaml` and passed to the Dockerfiles (ADR 10), and each runtime stage ran `apk upgrade` at every
build. A tag moves when its publisher rebuilds it, and the upgrade took whatever the distribution's repository held
that day: two builds of the same commit could carry different packages, and the image that passed the tests was not
necessarily the image built again later. Dependabot did not watch the bases: `compose.yaml` names them in anchors,
which it reads but cannot write (ADR 150). A base's system patches arrived only through that upgrade, unseen.

## Considered options

1. Keep the tag and the upgrade at each build.
2. Pin each base by its tag and its digest in the Dockerfile's `FROM`, where Dependabot proposes a newer digest; take
   the system's patches from a newer base, never from an upgrade at each build; and pin by its version a package the
   base does not bring up to its fix yet, with a dated reason.
3. Move to bases of another publisher that rebuilds them more often, some of which ask for a subscription to pin a
   version.

## Decision

Option 2.

- **Where the base is pinned.** `backend/Dockerfile` and `web/Dockerfile` name each base by its tag and its digest
  (`eclipse-temurin:25.0.5.1_2-jdk-alpine-3.24@sha256:…`, `node:26.13.1-alpine3.24@sha256:…`,
  `nginx:1.30.8-alpine3.24-slim@sha256:…`). `compose.yaml`'s `x-base-images` names the same strings, for the
  containers that run them as they are and for the CI's cache of images; `make lint` fails on a `FROM` of a registry's
  image without its digest, or one that `x-base-images` does not name as the Dockerfile does.
- **How a patch arrives.** Dependabot reads the two Dockerfiles every week (Monday, `.github/dependabot.yml`) and
  proposes a newer digest of the same tag, or a newer tag. Its proposal is applied by hand on a branch, in the
  Dockerfile and in `x-base-images` together (ADR 150), and goes through the CI like any change. Besides that weekly
  look, `make audit` runs on every push: a base that has grown a high or critical finding fails it, with a fix
  published or not (ADR 182), which is how one hears of a base that needs replacing between two weekly looks.
- **When the base lacks a fix.** The package is added at the version that closes the finding, pinned
  (`apk add pkg=version`), right under a `# fix:` line that names what it closes and its review date, at most three
  months ahead, as any exception of a vulnerability. `make audit` fails on an `apk upgrade`, on an `apk add` without
  its `# fix:` line, and on a line past its date. The line goes when a newer base brings the fix. Today the panel's
  image pins OpenSSL's `libcrypto3` and `libssl3` at 3.5.10-r0, reviewed by 2027-01-04.

## Consequences

- Two builds of one commit start from the same base and add the same packages; what changes an image is a commit.
- A base's patch reaches the images within a week of its publication, or at once when `make audit` fails on it.
- A pinned package stops building when the distribution's repository drops that version, which forces the review the
  `# fix:` line asks for: a newer base, or a newer pin.
- What breaks the CI: the static analysis, for a base without its digest or not named alike in both places; the
  audit, for a high or critical finding in an image, an upgrade at build time, a package added without its reason, or
  a reason past its date.
- The images run as they are published (PostgreSQL, Kafka and the checks' tools) stay pinned by tag in
  `x-base-images` and are updated by hand (ADR 150).
