# 90. Settlement files through a mailbox read by cursor, each with one effect, validated whole before anything applies

[Español](../es/adr/0090-settlement-files-through-a-mailbox-one-effect-each.md)

- Status: accepted; amends [ADR 2](0002-module-boundaries.md)
- Date: 2026-11-27

## Context

Each close of the rail's day (ADR 88) leaves a file in every participant's mailbox. The ledger must take each file once
however many times the rail publishes it or the ledger reads, refuse a file that contradicts one kept, never apply a file
that does not add up, and wait for a file that arrives before the one it follows. No transaction may wait for the rail.

## Considered options

1. The rail calls the ledger back with each file.
2. The ledger reads the mailbox from a cursor, downloads each file outside any transaction and keeps it in a short
   transaction of its own, as it reads the simulated bank's outbox (ADR 62).

## Decision

Option 2, in the reconciliation module behind an interface of its own (`SettlementFiles`: the mailbox after a cursor, a
download, reading a file), whose only implementation is the simulator's (`SimulatorSettlementFiles`), signed with each
participant's secret (ADR 42) through the rail adapter's `RailSignatures` and read with its `Xml`, which refuses document
type declarations and external entities. The participant of each organization comes from payments' `RailParticipants`.

- **When.** The worker reads the mailbox of every organization enrolled in the rail every
  `ledger.reconciliation.jobs.mailbox-interval` (30 s); a member reads it at once through
  `POST /api/v1/reconciliation/mailbox/read`. Neither reconciles: the worker does (ADR 92).
- **One effect.** Each entry after the cursor is downloaded and checked against its SHA-256; then, with the
  organization's reconciliation row locked, it is recorded once by its place in the mailbox and the cursor moves past it:
  a file kept for the first time (`stored`), the same message with the same content (`repeated`: counted, no effect), or
  the same message or the same number with other content (`conflict`: refused). A file is kept once, whole, with its
  SHA-256 and its lines, which never change.
- **Validation**, whole and before anything applies: the file is the organization's participant's and in COP; its count,
  its sums and its closing balance agree with its lines; its period ends after it starts; its number follows the file
  before and it opens at that file's closing balance (the first opens at zero). One that does not add up is kept
  `rejected` with the reason; one whose file before has not arrived is kept `waiting_previous` and validated once it
  arrives; a valid one is `validated`, and reconciled once.

## Consequences

- No endpoint of the ledger needs to be reachable by the rail; a repeated publication or ten reads at once change nothing.
- What it costs: files arrive within the worker's interval unless someone reads the mailbox; a file kept rejected stops
  the files after it, which wait for a valid one with its number (corrected files and claims to the rail are not part of
  this product yet). Option 1 would need the ledger to accept and answer whole files on time.
