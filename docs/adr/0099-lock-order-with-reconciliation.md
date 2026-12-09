# 99. One lock order with reconciliation

[Español](../es/adr/0099-lock-order-with-reconciliation.md)

- Status: accepted; amends [ADR 84](0084-lock-order-with-events-and-webhooks.md); amended by [ADR 111](0111-lock-order-with-tokens-and-seals.md) and [ADR 280](0280-reconciliation-locks-in-the-order-each-path-takes.md)
- Date: 2026-11-27

## Context

Reconciliation adds rows that several paths change at once: the mailbox's readers (the worker and the API), the worker's
reconciliation of files and of what arrives after a cut, the consumer that keeps the ledger's side, and the members who
propose and decide adjustments, whose approval records an entry through the ledger. The rail's settlement adds a shared
lock on its settlement date to every settlement, and an exclusive one to each close.

## Considered options

1. Take the new locks wherever each path needs them, and retry deadlocks.
2. ADR 84's order, with reconciliation's rows before the ledger's and after the idempotency key, and the organization's
   reconciliation row as the one lock that serializes everything that changes its reconciliation.

## Decision

Option 2, in READ COMMITTED.

- **The organization's reconciliation row** (`reconciliation.participants`, `FOR UPDATE`) is taken first by every
  transaction that changes the organization's files, elements, differences or resolutions: a file taken from the mailbox,
  a reconciliation, what arrived after a cut, a proposal and each decision. After the idempotency key (ADR 24), which a
  member's write claims first.
- **Then** the file's row, a difference's row and a resolution's row, `FOR UPDATE`, in that order as each path needs them.
- **Then the ledger**, through its entry point: an adjustment's lines are on system accounts (1100, 2800, 5300), whose
  balances are never locked (ADR 22), so an approval takes no lock of the money path; its entry and lines are new rows.
- **New rows last**: elements, differences, history, resolutions, the outbox's events.
- **The consumer** of the ledger's side writes its inbox row, then the line: new rows, and no lock of reconciliation.
- **The simulator**: a settlement locks its transfer and positions, then reads the settlement date `FOR SHARE`; a close
  locks the date `FOR UPDATE` before anything else and reads the settlements without locks.
- No transaction waits for the rail or for Kafka: files are downloaded with none open.

## Consequences

- No deadlock between reconciliation, the consumers, the payments that reach 1100 and everything ADR 84 orders, by
  construction; reconciliation of one organization runs one transaction at a time.
- What it costs: a member's decision waits for a reconciliation of the same organization in progress, and the reverse.
