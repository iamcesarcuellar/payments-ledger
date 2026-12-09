# 10. Container images: pinned slim bases, layered builds, no BuildKit features

[Español](../es/adr/0010-container-images.md)

- Status: accepted; amended by [ADR 187](0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md) and [ADR 188](0188-what-each-image-carries-and-what-it-leaves-out.md)
- Date: 2026-11-26

## Context

The stack runs on a shared Docker engine that has no buildx plugin, next to other projects. Images
must build there unchanged, rebuild quickly when only code changes, and run with as little as
possible.

## Considered options

1. BuildKit-only Dockerfiles (cache mounts, heredocs).
2. Classic-builder-compatible multi-stage Dockerfiles, with dependencies in layers of their own.
3. Images built outside Docker (Cloud Native Buildpacks, Jib).

## Decision

Option 2. Base images are pinned once, in `compose.yaml`, and passed to the Dockerfiles as build
arguments: Temurin 25 on Alpine (JDK to build, JRE to run), Node 26 on Alpine to build the panel,
nginx alpine-slim to serve it, PostgreSQL 18 on Alpine and the Apache Kafka image. The Java build
resolves every dependency from the `pom.xml` files alone before copying sources, and each service
image is split into Spring Boot layers (dependencies, loader, snapshot modules, application). The
panel installs from the lockfile before copying sources. Containers run as unprivileged users,
each with a memory limit and no restart policy; the JVM sizes its heap from the container limit.

## Consequences

- Builds work with or without BuildKit; a code change rebuilds only the last layers.
- Without cache mounts, changing a `pom.xml` or the lockfile downloads dependencies again.
- One Dockerfile serves the three Java services, which share their build layers.
