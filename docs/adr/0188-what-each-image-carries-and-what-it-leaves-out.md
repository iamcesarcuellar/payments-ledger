# 188. What each image carries, and what it leaves out

[Español](../es/adr/0188-what-each-image-carries-and-what-it-leaves-out.md)

- Status: accepted; amends [ADR 10](0010-container-images.md) and [ADR 177](0177-containers-run-without-privileges-on-read-only-file-systems.md); amended by [ADR 221](0221-a-services-heap-takes-half-of-its-containers-memory.md)
- Date: 2026-12-03

## Context

The Java images ran on the Temurin JRE over Alpine and the panel's on nginx's Alpine image: each carried a shell,
BusyBox's tools, the package manager and its database, and, for Java, a whole runtime with its tools. None of that
serves a running service; all of it is found by an audit, and some of it helps whoever gets into a container. The
services start through a shell (`sh -c 'exec java $JAVA_OPTS …'`), compose's health checks call `wget` through it, and
the Makefile's operations run `wget` inside the worker's container. Nothing tied the image a test ran to the image
that runs next, and the images said nothing of where they came from.

## Considered options

1. Keep the published runtime images, removing the package manager in a last layer.
2. Build each image from an empty one (`FROM scratch`), copying from its pinned base only what the service runs.
3. A distroless base of another publisher.

## Decision

Option 2.

- **The Java images** (`backend/Dockerfile`) carry the C library and the files that name the distribution, from the
  pinned JDK image, with its package database kept to those two packages, so that the inventory and the audit see
  what the image carries; a Java runtime made by `jlink` of the modules the three services use (the build fails and
  names a module a service uses that the runtime lacks), with its launcher only and the class-data archives of the
  services' JVM and of the tools'; and the service in Spring Boot's layers (`backend/layers.xml`). No shell, no package
  manager, no compiler, no JDK tools.
- **What the shell did, done without it.** The JVM is the container's first process: the entrypoint is `java` with
  its options (the heap at 60 % of the container's memory limit, an exit on running out of memory, UTC). The stop
  signal reaches it, and Spring Boot stops taking requests, finishes those in flight and closes (`server.shutdown:
  graceful`, 30 seconds at most). Two small classes of the image, run by the same runtime on a small heap, replace
  `wget`: `Probe`, compose's health check, which asks the service's readiness, and `WorkerOperation`, the client of
  the worker's operations, which reads the worker's operations token from its own environment (ADR 178).
- **The panel's image** (`web/Dockerfile`) carries nginx, the libraries it links to and the files that name the
  distribution, with the package database kept to those; its configuration, whole in the image, where the API's and
  the simulator's addresses are files of their own (`conf.d`) that the chart replaces; the built panel; and the
  `package.json` and license files of every package the bundle may carry, under `/usr/share/licenses/web`, so that
  their notices travel with their code and the inventory finds each one. nginx stops on `SIGQUIT`, its own graceful
  stop.
- **Users.** The Java images run as 10001 and the panel's as 10101 (it was 101): both above 10000, so that neither is
  a user of a host's own table, by number, so that the host and any orchestrator resolve them alike (ADR 177).
- **Layers.** A change of code rebuilds only the last layers: the dependencies are resolved from the `pom.xml` files
  and the lockfile alone, before the sources are copied, and each service's jar is copied as its layers (dependencies,
  Spring Boot's loader, snapshot dependencies, the tools, the application). No cache mounts and no heredocs: the
  Dockerfiles build with the engine's own builder and with the classic one alike.
- **Labels.** Each image carries the OCI labels of its title, description, source, URL, license (MIT), version and
  commit, the commit marked `-dirty` when the working tree has changes not committed. No person's name or address.
- **The image tested is the image that runs.** `make test-stack` and `make test-web` keep each image's identifier
  right after their build and check that every container of the stack under test runs that very image, at the start
  and at the end (`deploy/test/same-images.sh`); a container left from another build fails the run.

## Consequences

- There is no shell to open in a container. A look inside one is `docker cp`, or a one-off container on its network;
  a Java thread dump is the JVM's answer to `SIGQUIT`, on its output.
- The sizes, as `docker image inspect` measured them on 2026-12-03 (before → after): api 343 075 176 → 247 588 673
  bytes and 11 → 7 layers; worker 341 419 543 → 246 112 866; simulator 276 189 094 → 180 882 417; panel 28 681 336 →
  11 800 112 bytes and 10 → 5 layers.
- A service that starts to use a module of the runtime the image lacks fails its build, not its start.
- A change of a `pom.xml` or of the lockfile downloads the dependencies again: there is no cache shared between builds
  besides the layers.
