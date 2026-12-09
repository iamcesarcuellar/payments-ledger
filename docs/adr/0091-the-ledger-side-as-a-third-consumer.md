# 91. The ledger's side of reconciliation is a third consumer of the movements topic

[Español](../es/adr/0091-the-ledger-side-as-a-third-consumer.md)

- Status: accepted; amended by [ADR 114](0114-the-names-of-the-api.md) and [ADR 116](0116-the-health-of-the-system.md)
- Date: 2026-11-27

## Context

Reconciliation needs every line of each organization's rail clearing account, with the rail's reference of the operation
it comes from. Each module reads and writes only its own schema; the ledger publishes every line as a
`movement.recorded` event (ADR 71), and consumers apply each event once (ADR 76).

## Considered options

1. Read the ledger's tables of entries and lines directly from the reconciliation module.
2. A new public read entry point of the ledger that lists an account's lines.
3. A third consumer of the movements topic, with a group of its own, that keeps a copy of the account's lines.

## Decision

Option 3: the consumer `reconciliation-movements` (group `ledger.reconciliation-movements`) in the worker, built with the
pieces of the other two: its inbox, offsets committed by hand, three retry topics and a failed topic, its lag measured
and shown in the events' status, and the reprocess and drill operations of the worker (ADR 77, 83, 85). It reads the
topic from its start, so it also keeps what the migration of the events seeded.

- **What it keeps**, once per line (keyed by entry and number), in `reconciliation.ledger_lines`: the lines of the
  organization's rail clearing account in COP only, with entry, line, side, amount, instant, kind, origin and reversed
  entry, and the rail's reference of the origin, asked of payments' read-only entry point `RailReferences`: of a payment,
  the rail's transaction identifier; of a return or a refund (or the hold a return or a refund placed), the identifier
  the organization gave it before the rail. A line with no such origin has none. Payments' tables are never read here.
- **What it does not do.** It matches nothing: the worker's reconciliation does (ADR 92), once the copy is complete up
  to the instant it matches.
- **Complete up to an instant.** The ledger tells, through its public read entry point `LedgerTurnover`, the debits and
  credits of the account before an instant, in one statement; when the copy's sums before it are the same, the copy has
  every line before it, since it only ever holds lines the ledger committed.

## Consequences

- Reconciliation depends on the ledger only through events and two read-only entry points, and the consumer's delay is
  told apart from a real difference.
- What it costs: one more copy of 1100's lines, an inbox row for every movement event, and a reconciliation that waits
  for the consumer. Option 1 would break the modules' boundaries; option 2 would make every reconciliation scan the
  ledger's lines for references it does not have.
