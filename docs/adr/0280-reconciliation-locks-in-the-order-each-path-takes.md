# 280. Reconciliation's rows are locked in the order each path takes, behind the organization's row

[Español](../es/adr/0280-reconciliation-locks-in-the-order-each-path-takes.md)

- Status: accepted; amends [ADR 99](0099-lock-order-with-reconciliation.md)
- Date: 2026-12-09

## Context

ADR 99 set one order for the locks of reconciliation: the organization's reconciliation row first, then a file's row, a
difference's row and an adjustment's row, in that order, and new rows last. The code does not keep the middle of that
order, and no record said so:

- approving an adjustment locks the adjustment, then its difference (`ResolutionService.approve`);
- reconciling a file inserts the element rows of its lines and of the ledger's lines, and only then locks each open
  difference and its pending proposal (`ReconciliationEngine.reconcileNext`, and the same for what arrives after a cut);
- the mailbox inserts a new file, its lines and its event, and only then updates the files that were waiting for it
  (`MailboxService.take`).

The files do not show when each path took its order.

## Considered options

1. Change the three paths to ADR 99's written order.
2. Record the order the paths take: what keeps them from a deadlock is the organization's row, which every one of them
   takes first.

## Decision

Option 2. Every transaction that changes an organization's files, elements, differences or adjustments takes the
organization's reconciliation row (`reconciliation.participants`, `FOR UPDATE`) first, after the idempotency key that a
member's write claims (ADR 24). Behind that row, each path locks and inserts in its own order: a proposal locks the
difference, then its pending proposal; an approval locks the adjustment, then its difference; a reconciliation locks the
file, inserts its elements, then locks each open difference and its pending proposal; the mailbox inserts the new file,
then updates the files that waited for it. The rest of ADR 99 stands: the ledger's lines of an adjustment are on system
accounts, whose balances are never locked; the consumer of the ledger's side locks nothing of reconciliation; the
simulator's order; and no transaction waits for the rail or for Kafka.

## Consequences

- Two transactions of one organization's reconciliation never hold its rows at once, so the order behind the
  organization's row cannot deadlock between them.
- A path that changed reconciliation's rows without taking the organization's row first would need an order of its own.
