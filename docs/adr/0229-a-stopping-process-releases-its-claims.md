# 229. A process that stops releases the evaluations it claimed

[Español](../es/adr/0229-a-stopping-process-releases-its-claims.md)

- Status: accepted; amends [ADR 115](0115-invariants.md)
- Date: 2026-12-05

## Context

A change of version stops the pods of the version it replaces, each with its notice and its grace period. Measured on
the local cluster, the API stopped in 11 s and the worker in 13 s of their 50; the API ended what it had in flight, and
each consumer that left committed its offsets and sent Kafka its leave. One thing was not let go: an evaluation of an
organization's invariants still running when its process stopped kept the organization's claim, because the database's
pool closed before the evaluation's own release ran. Until the lease ran out, five minutes
([ADR 115](0115-invariants.md)), the job, a request and `make invariants` were told the organization was being
evaluated. A change of version stops a version's pods at every change, not only in a fault.

## Considered options

1. Leave it to the lease: five minutes of every change during which an organization may not be evaluated.
2. Release the claims when the process stops, before its connections close.
3. A claim that names its process, released when the process starts again: a pod of a version replaced never starts
   again.

## Decision

Option 2. When the application context closes, `InvariantEvaluator.close()` waits at most five seconds for the
evaluations of this process, then releases the claim of each one still running; the evaluation itself goes on until
the process ends, and its outcome is not recorded. Spring closes the evaluator before the pool, so the release still
has its connection.

## Consequences

- After a version stops, its organizations can be evaluated at once by the other version (two evaluations at once are
  allowed, [ADR 223](0223-the-stack-under-test-takes-an-abandoned-evaluation-after-a-minute.md)).
- A process killed without notice (a crash, exit 137) still leaves its claims to the lease.
- `ShutdownReleasesClaimsTest` holds an evaluation in its middle with a lock, releases as a stopping process would, and
  requires the organization unclaimed while the evaluation still waits.
