# 261. A service's heap takes 35 % of its container's memory

[Español](../es/adr/0261-a-services-heap-takes-35-percent-of-its-containers-memory.md)

- Status: accepted; amends [ADR 221](0221-a-services-heap-takes-half-of-its-containers-memory.md)
- Date: 2026-12-07

## Context

Half of a Java service's memory was its heap, 384 MB of 768 (ADR 221): a margin measured in the rehearsal of the alerts,
which left the load to measure it again. Under the load (ADR 257), at 300 requests a second, one of the API's two
instances held 731 MB of its 768. Its JVM counts 239 MB of its own beside the heap (compiled code and metaspace), and the
process holds more: the stacks of its threads, the collector's tables and the memory of its libraries. With a recording of
its own work added, at 800 a second, the kernel killed both instances (exit 137).

## Considered options

1. A larger limit: the nodes of the cluster, the CI's runner and every stack carry the sum of the limits.
2. A smaller heap, which is collected more often.
3. A limit for each part beside the heap: each has an option of its own, and one that is too small fails under load only.

## Decision

Option 2: `-XX:MaxRAMPercentage=35` for the three services, 268 MB of 768. A full collection under the load left the API
between 71 and 89 MB of live objects, so a heap of that size has room to spare.

## Consequences

- At 300 requests a second an instance of the API holds at most 683 MB of its 768, where it held 731
  ([measured](../performance/README.md#what-the-figures-asked-for)).
- The heap is collected more often. The young collections take a few milliseconds; a full one, a few times in a run of
  twenty minutes, stops the instance between a tenth and a fifth of a second, and is the longest wait a request meets.
- What a service holds beside its heap is now the larger part of its memory, and the load measures it at every run: the
  figures name it (ADR 258).
