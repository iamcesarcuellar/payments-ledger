# 269. What is done when the database goes back

[Español](../es/adr/0269-after-the-database-goes-back.md)

- Status: accepted; amends [ADR 250](0250-the-copies-and-the-goals-of-a-recovery.md)
- Date: 2026-12-07

## Context

A database restored to a moment before leaves Kafka ahead of it, and ADR 250 left open what to do then. Exercised on the
stack of the load, this is what happens:

- **The consumers miss events**: those they had taken from Kafka after the copy, whose effects went with the database. Their
  offsets, which Kafka keeps, are past them.
- **Kafka keeps the events of what the ledger lost**, which a rebuild by replay (ADR 78) would apply.
- **Others keep what they did**: the rail what it settled, the bank what it was asked to pay, and the receivers of the
  webhooks what they were told.

The outbox cannot say it all again: it keeps an event for a week after it is published (ADR 70).

## Considered options

1. A procedure with what there is: the events that the ledger lost marked as applied in the inboxes, and the consumers moved
   back in Kafka.
2. Rebuild the projections by replay: the marks go with the inbox that a rebuild empties, so it brings back the movements of
   what the ledger lost.
3. The lost events written down where a rebuild does not empty them, in a table that every inbox reads.
4. Consumers that ask the ledger for each event, whether it is still its own, before they apply it.

## Decision

Option 1, written as [a procedure](../operations/restore.md) and exercised by a command (`make chaos-restore`). It loads the
product, takes a copy of the database in the middle, goes back to it, sends again what the clients had sent, and applies the
procedure. It fails when no invariant notices what is missing, when a transfer is not back, or when the procedure leaves
anything that does not agree. It ends with the rebuild that must not be done, to show why.

## Consequences

- After a restore the invariants say that something is missing (`projection-matches-ledger`), and there is a way to mend it
  that was tried, if only once, small and on a laptop.
- **No rebuild by replay after a restore**: that remains a limit. Option 3 is what would lift it, and it touches every
  consumer and the rebuild.
- **The bank may be asked twice.** A batch that the ledger lost is cut again under another name, so the procedure keeps the
  batches from the bank until somebody has compared. Nothing in the product does it by itself.
- A webhook may be received again, with the same event's identifier, as at any other time.
