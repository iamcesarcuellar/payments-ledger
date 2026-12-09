# 177. The containers run without privileges, on read-only file systems

[Español](../es/adr/0177-containers-run-without-privileges-on-read-only-file-systems.md)

- Status: accepted; amended by [ADR 182](0182-what-a-finding-breaks-and-how-an-exception-is-kept.md),
  [ADR 188](0188-what-each-image-carries-and-what-it-leaves-out.md) and
  [ADR 216](0216-the-observability-configured-from-the-repository-and-in-the-stack-under-test.md)
- Date: 2026-12-02

## Context

The services' images already ran as users of their own, but the stacks left every container with Docker's defaults: a
writable file system, the default capabilities, the right to gain privileges through a program that has them, and no
cap on processes. A flaw in a service could write programs into its image's file system, raise its privileges or
exhaust the host's processes.

## Considered options

1. Keep the defaults and rely on the images' users.
2. Every service of the product, in the development stack and in the stack under test: a user without privileges named
   in `compose.yaml`, a read-only file system with a temporary space of its own, no capabilities, no new privileges,
   and a cap of 512 processes; what cannot run this way, named with its reason.

## Decision

Option 2, for PostgreSQL, Kafka, the two migration jobs, the API, the worker, the simulator, the panel's web server and
the loader of the demo data.

- **Users.** The Java services and the jobs run as 10001, the web server as 101, PostgreSQL as its image's user 70,
  which owns its data, and Kafka as its image's user 1000; the demo loader as Node's user.
- **Temporary space.** Each has a `tmpfs` for what it writes besides its data: `/tmp` for the JVMs, Tomcat and the web
  server; PostgreSQL's socket folder; the folder where Kafka's image writes its final settings at its start. A `tmpfs`
  takes the mode of the folder it covers but not its owner, so that one is given to Kafka's user. The data stay in their
  volumes.
- **Logs to the console only.** Kafka's image writes its logs to files of its own as well, rolled every hour and never
  removed, and the log of its garbage collector: in a `tmpfs` they would count against its memory. Its logging is
  replaced by one that writes to the console only (`deploy/kafka/log4j2.yaml`, the image's levels, and only the warnings
  of the loggers the image kept in files), and its collector's log is not written.
- **Ports.** Only the API, the panel, the simulator and the observability tool publish a port, on 127.0.0.1; no service
  that keeps data publishes one.
- **Exceptions.** The observability container keeps its image's defaults: its all-in-one image starts its programs as
  root and writes inside its own folders; it is a development tool behind its own profile, never part of a stack under
  test, and taken down at the end of every session. The containers of the tests and the checks are tools, not services
  of the product: they run as the host's user, most with no network and the repository read-only.

## Consequences

- A test reads `compose.yaml` as Docker does, anchors included, and fails when a service of the product loses one of
  these rules, publishes a port elsewhere than 127.0.0.1, logs in to the database as other than its role, mounts
  Docker's socket, runs privileged or restarts by itself.
- A service that must write somewhere new needs a `tmpfs` or a volume for it: the stack shows it at once, as a refused
  write. The test of the file cannot see that; the stacks that start the containers do: `make up`, `make test-stack` and
  `make test-web` stop at a service that cannot start.
- Network rules between the containers, TLS and the signing of images belong to the infrastructure (the cluster's
  network policies), not to this version.
