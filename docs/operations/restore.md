# After the database goes back

[Español](../es/operations/restore.md)

A database that is restored to a moment before, after a mistake, is behind Kafka, the rail, the bank and the receivers of
the webhooks: they keep what happened since. This page says what that does, and what whoever operates the product
must do. It was
exercised once, small, on the stack of the load on a laptop (`make chaos-restore`,
[ADR 269](../adr/0269-after-the-database-goes-back.md)).

## What happened

A load ran for a while; in the middle of it, with the consumers some events behind, a copy of the database was taken. Then
the database went back to the copy, and Kafka stayed where it was.

<!-- figures: restore -->

| What | Before | Restored | Sent again | After the procedure | After a rebuild |
| --- | --- | --- | --- | --- | --- |
| Entries | 3,540 | 2,210 | 3,481 | 3,481 | 3,481 |
| Events | 8,309 | 5,104 | 7,931 | 7,935 | 7,935 |
| Seals | 62 | 35 | 65 | 69 | 69 |
| Incoming payments | 333 | 185 | 195 | 195 | 195 |
| Lines without their movement | 0 | 94 | 94 | 0 | 0 |
| Movements without their line | 0 | 0 | 0 | 0 | 2,660 |
| Events not published | 0 | 0 | 0 | 0 | 0 |
| Events published that a consumer has not applied | 0 | 197 | 197 | 0 | 0 |
| Webhooks received of events the ledger does not have | 0 | 370 | 370 | 370 | 370 |
| Webhooks received more than once | 0 | 0 | 11 | 11 | 23 |
| Transfers settled by the rail that the ledger does not have | 0 | 148 | 148 | 148 | 148 |
| Invariants that fail | none | projection-matches-ledger in 4 organizations | projection-matches-ledger in 4 organizations | none | projection-matches-ledger in 4 organizations |

<!-- end figures -->

- **The ledger is whole.** The copy is one instant of the database: every entry balances in it, and no balance is below what
  it may be.
- **The clients bring back what was lost**, if they ask again with the idempotency keys they had used: the ledger gives what it already
  has the answer it had given, and does the rest again. The clients had been answered <!-- figure: restore/restore transfers -->1,401<!-- end --> transfers, of which
  after they asked again <!-- figure: restore/restore transfersMissing -->0<!-- end --> were missing.
- **The consumers miss events.** They had read past the ones that were on their way to them at the moment of the copy, and
  Kafka does not give them again. The movements projection lacks those movements, and the invariants say so
  (`projection-matches-ledger`).
- **Kafka holds events of what the ledger lost.** Nobody reads them again, unless a consumer is moved back
  before them or a projection is rebuilt by replay.
- **The receivers of the webhooks were told** of payments and payouts that the ledger no longer has, and are told again of
  some that it has, with the same event's identifier.
- **The rail settled transfers that the ledger does not know.** [The reconciliation](../reconciliation.md) of the day finds
  them: they are in the rail's file, and missing in the ledger.

## What to do

<!-- given: 24 hours -->

With the database restored and the API started, so that it sends what the copy had yet to send:

1. **Stop the workers.**
2. **Mark as applied what the ledger lost**: each event that Kafka holds from a minute before the copy on, and that the
   outbox does not have, in the inbox of each consumer of its topic. So it has no effect, even when it is read again. The
   outbox keeps its events for a week: do it within one.
3. **Move each consumer back** to a minute before the copy, in each of its topics (`kafka-consumer-groups.sh
   --reset-offsets --to-datetime`). It reads again what was on its way; what it had applied, its inbox leaves out.
4. **Start the workers, with the payouts' jobs off** (`LEDGER_PAYOUTS_JOBS_ENABLED=false`). A batch cut after the copy is
   one the ledger does not have: the payouts of it that the copy has would be cut again, in another batch, and the bank
   would pay them twice.
5. **Wait until the consumers have caught up, and evaluate the invariants.** All must hold.
6. **Ask the clients to send again** what they were answered since the copy, with the same idempotency keys, within the 24
   hours for which the ledger keeps one. An idempotency key older than that moves its money again: the ones of before the
   copy must not be sent.
   After that, let each client compare first what it has with what the ledger says.
7. **Ask the bank** which batches it took since the copy. In the ledger, for each payout that the bank paid in a batch the
   ledger does not have, cancel the payout if it is there as requested, and take its money out with an entry; then let the
   payouts go on.
8. **Reconcile the days since the copy**, and tell the merchants which webhooks speak of what is no longer there.

[deploy/chaos/restore.sh](../../deploy/chaos/restore.sh) does the events' part, the first three and the fifth, for its own
stack, where it can be read and taken from. In that run it marked as applied <!-- figure: restore/restore eventsMarked -->3,030<!-- end --> events; after
it, the projection matched the ledger, no event waited, and every invariant held.

## What not to do

**Do not rebuild a projection by replay.** A rebuild empties the projection's inbox, with its marks, and reads every event
Kafka holds: the movements of what the ledger lost come back, and the invariants fail. The last column of the table is that.
That remains a limit ([ADR 269](../adr/0269-after-the-database-goes-back.md);
[roadmap](../roadmap.md#known-limits-and-what-would-lift-them)).

## What was not exercised

- The payouts' part of the procedure: no batch went to the bank in that run.
- Its order: in that run the clients sent again before the first three steps, and not after the fifth.
- A restore of a managed database, one from days before, and a copy taken in the middle of a change of version.
- What becomes of [the seals](../product.md#the-sealed-past) made since the copy. They left as events, so Kafka holds
  them, and the ledger's chain goes on from the copy with others of the same numbers.
