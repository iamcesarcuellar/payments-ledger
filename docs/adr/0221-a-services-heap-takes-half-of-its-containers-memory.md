# 221. A service's heap takes half of its container's memory

[Español](../es/adr/0221-a-services-heap-takes-half-of-its-containers-memory.md)

- Status: accepted; amends [ADR 188](0188-what-each-image-carries-and-what-it-leaves-out.md); amended by [ADR 261](0261-a-services-heap-takes-35-percent-of-its-containers-memory.md)
- Date: 2026-12-04

## Context

The three Java services run in containers with a memory limit, 768 MB in compose and in the chart, and the JVM sized its
heap from that limit: at most 60 % of it ([ADR 188](0188-what-each-image-carries-and-what-it-leaves-out.md)). With less
than 1,792 MB the JVM picks its serial collector, and the heap grows from a quarter of the limit up to that share when
what it holds asks for it.

Beside the heap a JVM needs memory of its own: metaspace, compiled code, thread stacks, the collector's structures and
the buffers of its clients. The container also runs small JVMs of the image beside the service, each on a heap of a few
megabytes: compose's health check, every few seconds, and, in the worker, the client of its operations, which
`make invariants`, `make demo` and the other operations start ([ADR 188](0188-what-each-image-carries-and-what-it-leaves-out.md),
[ADR 203](0203-the-clusters-commands-and-the-deployment-rehearsal.md)).

The rehearsal of the alerts ([ADR 213](0213-a-rehearsal-of-the-alerts-against-the-real-stack.md)) found the limit too
near. The worker had just caught up with the events that waited for it; `make invariants` started its client inside
the worker's container, and the kernel killed the container for its memory (exit 137). No service restarts by itself
([ADR 177](0177-containers-run-without-privileges-on-read-only-file-systems.md)), so the worker stayed down. Under the
chaos of `make test-stack` the simulator had been killed the same way, at 512 MB, before its limit became 768 MB.

## Considered options

1. Raise every service's limit, to 1 GB for instance. The heap grows with the limit, so only 40 % of the increase is
   room beside it; and the cluster's node and the CI's runner must hold the sum of the limits.
2. Run the operations' client outside the worker's container: a container of its own, or through the API. Another way
   in to the worker's operations and their token, which [ADR 178](0178-the-workers-operations-ask-for-a-token.md)
   keeps inside the worker.
3. Keep the limits, and give the heap half of each: 384 MB of 768, and 384 beside it.

## Decision

Option 3, in the image's entrypoint: `-XX:MaxRAMPercentage=50` for the three services; the heap still starts at a quarter
of the limit. The migration jobs, alone in their containers and short, keep their own 60 %.

Measured in a rehearsal of the alerts with the new share, on the stack under test: beside the heap, the API's JVM
committed up to 244 MB, the workers' up to 169 MB and the simulator's up to 136 MB. The API's and the simulator's heaps
stayed near the quarter of the limit they start with; the workers' grew to between 301 and 366 MB while they caught up
with the events that waited for them. At the end the workers' containers held 643 to 651 MB of 768, as Docker counts
it, and `make invariants` ran in the worker's container beside them. With 60 % the workers' heaps could have grown some
75 MB further, into the room the small JVMs need.

## Consequences

- A service whose heap fills collects its garbage more often instead of growing past 384 MB, and a heap that cannot
  hold what it must ends the JVM (`-XX:+ExitOnOutOfMemoryError`) with its own error rather than the kernel's.
- The rehearsal of the alerts measures every container's memory at the end of each round and before and after
  `make invariants`, into its logs, and a service that stops while `make invariants` runs is named with its exit code.
- No limit changes: the development stack, the stack under test, the cluster's node and the CI hold the same memory.
- The margin is measured, not proven for every load: about 120 MB was left beside the workers at the end of the
  rehearsal. The load tests measure it again under their own load.
