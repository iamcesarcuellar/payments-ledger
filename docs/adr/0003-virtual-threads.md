# 3. Virtual threads for request handling

[Español](../es/adr/0003-virtual-threads.md)

- Status: accepted
- Date: 2026-11-26

## Context

The services spend most of their time waiting on PostgreSQL, Kafka and the simulated rail. With
platform threads, each waiting request holds a thread of a bounded pool, and the pool size becomes
the throughput ceiling. Java 25 ships virtual threads as a stable feature, without the pinning on
`synchronized` that limited them in earlier releases.

## Considered options

1. Platform threads with a tuned Tomcat pool.
2. A reactive stack (WebFlux and R2DBC).
3. Virtual threads with the blocking stack (Spring MVC, JDBC).

## Decision

Option 3, with `spring.threads.virtual.enabled=true` in every service. Code stays plain and
blocking; concurrency is limited where the real resource is, the connection pool.

## Consequences

- Simple, debuggable code and readable stack traces, with high concurrency.
- The database pool, not the thread pool, is the limit; it must be sized and watched, and queries
  must stay short so that connections are not held while waiting on something else.
- Thread-local state must be used with care: there may be millions of virtual threads.
