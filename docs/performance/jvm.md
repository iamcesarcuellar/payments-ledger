# The JVM in its container

[Español](../es/performance/jvm.md)

What the load taught of the Java services' memory, of their threads and of their garbage collector, for whoever sizes
their containers.
[The product, measured](README.md) says on which machine, when and how it was measured, and what its figures do not say.

<!-- given: 768 MiB; 1,280 MiB; 35 %; 600 requests; 300 requests; 800 a; 20 connections; 1,792 MB; 40 were; 137 -->

## Memory

Each service has 768 MiB, and its heap may take 35 % of them. Under load the heap is the smaller part of what the API takes. At
the highest step that kept every objective:

<!-- figures: jvms -->

| Service | Limit | Memory of its own | Heap | Beside the heap | Pauses in the minute | p99 | The longest | Of the time |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| API, first instance | 768 MiB | 623 MiB | 261 MiB | 237 MiB | 143 | 7 ms | 7.9 ms | 1 % |
| API, second instance | 768 MiB | 618 MiB | 256 MiB | 238 MiB | 147 | 6.6 ms | 7 ms | 1 % |
| Worker of the movements | 768 MiB | 507 MiB | 240 MiB | 160 MiB | 81 | 5.1 ms | 5.3 ms | 0.5 % |
| Worker of the webhooks | 768 MiB | 402 MiB | 186 MiB | 160 MiB | 24, 1 of them full | 117.6 ms | 151.2 ms | 0.4 % |
| Worker of the reconciliation | 768 MiB | 450 MiB | 186 MiB | 160 MiB | 88 | 5.3 ms | 6.9 ms | 0.4 % |
| Simulator | 768 MiB | 354 MiB | 186 MiB | 131 MiB | 53 | 6.3 ms | 6.5 ms | 0.3 % |

<!-- end figures -->

- **The heap** is what the JVM holds for the program's objects.
- **Beside the heap** is what the JVM counts as its own: the classes it loaded and the code it compiled.
- **The rest, up to the container's own memory**, the JVM does not count there: what else its process takes from the
  system, and the small JVM of its health check while it runs.

The first instance of the API, at 600 requests a second, said what it had taken from the system outside of its heap (native
memory tracking, in the recording of `make load-profile`, which takes some for itself and runs in a container of 1,280 MiB):

<!-- figures: native -->

| For what | How much |
| --- | --- |
| Metaspace | 112.9 MiB |
| Code | 93.6 MiB |
| Class | 35.1 MiB |
| Symbol | 27.7 MiB |
| Tracing | 19.6 MiB |
| Shared class space | 14.2 MiB |
| Native Memory Tracking | 11.4 MiB |
| Arena Chunk | 7.6 MiB |

<!-- end figures -->

The lesson was the margin. With half of the container for the heap, as it was before, an instance of the API held
at 300 requests a second <!-- figure: before/steps-300 containers[stack-api-2].memoryMiB.own -->731<!-- end --> of its 768 MiB. With a flight recording added, at 800 a second, the kernel
killed both instances: exit code 137, which is not a defect of the program but a container that asked for more than it was
given. A heap that fits is not a service that fits: what the API holds outside its heap is the larger part of its memory
([ADR 261](../adr/0261-a-services-heap-takes-35-percent-of-its-containers-memory.md)).

## Virtual threads

Each request runs on a virtual thread ([ADR 3](../adr/0003-virtual-threads.md)): one that the JVM keeps, and that leaves
the system's thread to another while it waits for the database or the rail.

- **None was seen pinned.** A virtual thread that waits without leaving its system's thread is the known trap. The
  recording at 600 requests a second, with the JDK's default settings, noted <!-- figure: profile/profile pinnedVirtualThreads -->0<!-- end --> of them.
- **The system's threads do not grow with the requests.** The first instance of the API had, at the sustained load,
  up to <!-- figure: load/sustained containers[stack-api].processes -->87<!-- end --> of them, and at 600 requests a second up to <!-- figure: load/steps-600 containers[stack-api].processes -->74<!-- end -->.
- **The pools of connections had little to spare.** Each instance has one of 20 connections to the database. At 600 requests
  a second, <!-- figure: load/steps-600 database.connections.ledger_api.busyMax -->39<!-- end --> of the 40 were seen busy at once. No request waited for one more than
  some <!-- figure: load/steps-600 signals.pool.acquireMaxSeconds most -->0.217<!-- end --> s, and none gave up (<!-- figure: load/steps-600 signals.pool.timeouts -->0<!-- end --> time-outs).

So virtual threads do not make an operation faster: they make its waits cheap, and leave the limit where it is.
[What gave way first](README.md#what-gave-way-first) is in another service.

## The collector

In a container with less than 1,792 MB the JVM chooses its serial collector, which stops the program and collects with one
thread. That is the one that runs here, by the JVM's own choice, and the table above says what it costs:

- **The young collections** come several times a second in the API and take a few milliseconds each: the p99 of the pauses
  is in the table.
- **A full one** is rare, and is the longest wait that the JVM puts in a request's way. At
  600 requests a second the first instance of the API had <!-- figure: load/steps-600 collector.stack-api.full -->0<!-- end --> of them, and its longest pause took
  that minute <!-- figure: load/steps-600 collector.stack-api.maxMs -->14<!-- end --> ms; the second had <!-- figure: load/steps-600 collector.stack-api-2.full -->1<!-- end -->, and its longest took <!-- figure: load/steps-600 collector.stack-api-2.maxMs -->214.2<!-- end --> ms.
- **In all**, the API spent <!-- figure: load/steps-600 collector.stack-api.shareOfTime percent -->2 %<!-- end --> of that
  minute in pauses.

Another collector was not tried. With these pauses beside the time of a transfer, and with the memory they leave, the
figures did not ask for one.
