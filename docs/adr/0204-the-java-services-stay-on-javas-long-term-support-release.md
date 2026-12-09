# 204. The Java services stay on Java's long-term-support release

[Español](../es/adr/0204-the-java-services-stay-on-javas-long-term-support-release.md)

- Status: accepted
- Date: 2026-12-03

## Context

The three Java services are built with Temurin's JDK and run on a runtime linked from it (ADR 10, 187), on Java 25, a
release with long-term support. Dependabot reads the base's tag in `backend/Dockerfile` and proposes the newest
release there is, of whichever kind: it proposed Temurin 27, a feature release, whose updates stop when the next one
comes out six months later. Its proposal cannot tell the two kinds apart, and the services' build compiles them for
Java 25 (`java.version` in `backend/pom.xml`).

## Considered options

1. Take each feature release as Dependabot proposes it.
2. Stay on the long-term-support release and take its updates, holding back in Dependabot the releases above it.

## Decision

Option 2. `.github/dependabot.yml` holds back `eclipse-temurin` from version 26 on, with its reason and the date the
rule is reviewed by (ADR 182). Dependabot still proposes the newer tags and digests of Java 25, which are applied by
hand as any base's (ADR 187). A move to the next long-term-support release is a decision of its own, with its record.

## Consequences

- The services run on a release whose updates keep coming after the next feature releases are out, and a new Java
  reaches them through a change made for it, never through a weekly update.
- What the feature releases add reaches the services only with the next long-term-support release.
- `make audit` fails once the rule's review date is past, which brings it back to be looked at.
