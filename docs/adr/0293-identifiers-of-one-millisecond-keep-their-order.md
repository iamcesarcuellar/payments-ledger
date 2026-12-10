# 293. Identifiers of one millisecond keep the order they were made in

[Español](../es/adr/0293-identifiers-of-one-millisecond-keep-their-order.md)

- Status: accepted; amends [ADR 5](0005-identifiers.md)
- Date: 2026-12-10

## Context

Every identifier is a UUID version 7 made by the application ([ADR 5](0005-identifiers.md)): its first 48 bits are the
millisecond it was made in, and the 74 bits after it were random. The lists that say they are newest first are ordered by
identifier, so two rows made in the same millisecond came in either order. A request makes several rows in one
millisecond often: a failed sign-in and the wait it imposed, the steps of one operation, the events of one entry. The
security trail could show the wait before the failure that caused it.

## Considered options

1. Order the lists by a timestamp and then by identifier: the same tie, one column later.
2. A sequence of the database beside every identifier, for the lists to order by.
3. The monotonic random method of RFC 9562 (section 6.2): within one process, each identifier of a millisecond takes the
   bits of the one made before it in that millisecond, plus a random step.

## Decision

Option 3. The first identifier of a millisecond is random after its timestamp; each later one of the same millisecond,
in the same process, sorts after it, as the database orders identifiers. The process keeps the last bits of the latest
1,024 milliseconds asked for, so that a request that takes its instant once and makes several identifiers with it keeps
their order whatever other requests make meanwhile. Each identifier keeps exactly the millisecond it is asked for, which
the ranges of time read by identifier rely on ([ADR 5](0005-identifiers.md)).

## Consequences

- Rows one request makes in the same millisecond are listed in the order it made them.
- Rows of the same millisecond made by two processes, or by two requests at once, come in no set order: none of them
  happened before the other in a way the ledger could know.
- An identifier is still unpredictable: the step is random, of up to 24 bits.
