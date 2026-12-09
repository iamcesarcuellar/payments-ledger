# Twenty decisions to read first

[Español](../es/adr/read-first.md)

Twenty decisions, each with what was at stake when it was taken, in the order a reader meets them: the repository, the
money, the rail, the events, reconciliation and the seals, and the deployment. For whoever evaluates the project and
has an hour; [the index](README.md) has every record, by topic and by number.

1. [1. One repository, three Java services and a separate panel](0001-one-repository-three-services.md): pieces that change in the same commit, an event's contract, a migration and the screen that shows it, had to stay in step, and the whole system had to run on one laptop.
2. [3. Virtual threads for request handling](0003-virtual-threads.md): the services spend most of their time waiting on PostgreSQL, Kafka and the rail, and with a pool of platform threads the pool's size would have been the ceiling of throughput.
3. [13. Explicit SQL on the money path, Spring Data JPA for administrative data](0013-explicit-sql-on-the-money-path.md): under thousands of operations at once, correctness depends on knowing exactly which statements run, in which order and with which locks.
4. [25. Money in integers of the minor unit, with limits that fit a JSON number](0025-money-in-integers.md): amounts must be exact, and a browser reads a JSON number as a double, exact only up to 2^53 − 1.
5. [21. Journal entries: balanced, numbered lines that the database checks and never lets change](0021-journal-entry-model.md): an entry that does not balance, or that changes after the fact, had to be impossible even through a defect in the code above the database.
6. [22. Balances: updated in place where they may not go negative, folded from deltas everywhere else](0022-balances-and-hot-accounts.md): the accounts that take part in almost every entry, such as the rail's clearing account, would have made each entry of an organization wait for the one before.
7. [58. One lock order for payments, prices, charges, returns, entries, holds, closing and reopening](0058-lock-order-with-prices-and-charges.md): two transactions that take the same rows in different orders can deadlock, and every module takes locks on the same balances.
8. [24. Idempotency by header and fingerprint, stored with the effect](0024-idempotency-by-header-and-fingerprint.md): clients retry after a lost answer or a double click, and a retried write must never move money twice and must get the first answer.
9. [28. Holds set money aside in the balance; they are not entries](0028-holds-set-aside-in-the-balance.md): money that waits for a confirmation, for the bank's answer or for a release date must not be spent, though it has not moved.
10. [34. The instant-payment rail is a simulator of this repository: what it is and what it is not](0034-the-simulated-rail.md): the ledger had to face what a real rail does, a key directory, deadlines, answers that arrive twice or never, without connecting to one.
11. [35. Incoming payments: accept at once, credit only when the rail settles](0035-accept-then-credit-on-settlement.md): the ledger must never credit a peso that the rail did not settle, nor leave without an entry a peso that it did.
12. [70. Every fact leaves through a transactional outbox, published by polling](0070-transactional-outbox-by-polling.md): no fact may commit without its event, no event may exist without its fact, and no transaction that moves money may wait for Kafka.
13. [71. One topic per kind of fact, keyed by account, and what order holds](0071-event-catalogue-topics-and-keys.md): Kafka keeps order only within a partition, and the order a consumer may rely on had to be chosen and written down.
14. [76. Consumers apply each event once: an inbox in the effect's transaction, offsets committed by hand](0076-consumers-with-an-inbox-and-manual-commits.md): Kafka delivers at least once, and each event must still have one effect in each consumer.
15. [78. Topics of facts never expire, and projections are rebuilt by reading them again](0078-fact-topics-never-expire-projections-rebuilt-by-replay.md): a projection with a defect, or a new one, has to be built again from the facts themselves.
16. [89. Reconcile the rail clearing account, not a table of operations](0089-reconcile-the-account-not-the-operations.md): manual entries, reversals and a module's own mistakes reach the account without being operations of any table, and a reconciliation of the tables would miss them.
17. [95. Two people for every adjustment, and the database refuses one](0095-two-people-for-every-adjustment.md): an adjusting entry changes what the ledger says the organization holds, and one person alone must not be able to record it, even through a defect of the code.
18. [106. Seals by membership, not by ranges](0106-seals-by-membership-not-by-ranges.md): entries commit in any order, and a seal over a range of identifiers would leave out an entry that commits after its range was sealed.
19. [195. A local cluster on kind, with one node](0195-a-local-cluster-on-kind-with-one-node.md): the chart had to be installed on a real cluster that runs on a laptop and in the CI, costs nothing, asks for no account and leaves nothing behind.
20. [225. Versions change blue-green, not by percentages](0225-versions-change-blue-green-not-by-percentages.md): a version that passes its probes but breaks an objective would have served the traffic, with nothing to take it back.
