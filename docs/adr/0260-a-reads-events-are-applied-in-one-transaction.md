# 260. A read's events are applied in one transaction

[Español](../es/adr/0260-a-reads-events-are-applied-in-one-transaction.md)

- Status: accepted; amends [ADR 76](0076-consumers-with-an-inbox-and-manual-commits.md)
- Date: 2026-12-07

## Context

A consumer marked each event in its inbox and applied its effect in a transaction of its own (ADR 76), one event after the
other, and each transaction waits until the database has put it on the disk. Under the load (ADR 257) the consumers were the
first thing to give way: at 300 requests a second they were up to 684 events behind, and the objective on the events'
backlog broke.

## Considered options

1. More threads: each group with one for each partition. As many transactions as before, and order to keep by key.
2. A worker for each group, or more workers: as many transactions again, and memory for each.
3. One transaction for the events of one read of a partition, when none of them stops it.

## Decision

Option 3. The events of one read of a partition of a topic of facts are marked in the inbox with one statement, which
answers the ones applied for the first time; each of those has its effect, in the order it was read; and the transaction
ends once for all of them. The offset is committed after it, as before.

When one of them cannot be read, is refused or fails, the whole transaction is undone, and those events are applied one by
one, as before: the one that cannot be applied goes to its retry topic alone (ADR 77), and the others have their effect.
Retry topics are always read one by one.

## Consequences

- Each event still has one effect: the mark and the effect are in the same transaction, whatever else that transaction
  holds. What a worker killed halfway had not committed is read again, and applied.
- Each consumer is still one thread. With more load, the one that writes the movements is again
  [what gives way first](../performance/README.md#what-gave-way-first): more threads, or one statement for the movements of a
  whole read, are what would come next.
- One slow event now holds the ones read with it until it is done; a read takes 200 events at most.
- An event is counted as applied when its transaction ends, with the others of its read. Its own trace ends when its effect
  is written; the statement that marks them all in the inbox is in none of their traces.
