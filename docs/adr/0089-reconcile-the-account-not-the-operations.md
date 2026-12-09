# 89. Reconcile the rail clearing account, not a table of operations

[Español](../es/adr/0089-reconcile-the-account-not-the-operations.md)

- Status: accepted
- Date: 2026-11-27

## Context

The ledger holds, in the rail clearing account (1100, an asset in COP), what the organization has at the rail: every
payment settled debits it, every return and refund credits it. Reconciling against the rail could compare the rail's file
with the payments module's tables of payments, returns and refunds, or with the account itself. Manual entries, reversals
and the module's own mistakes reach the account without being operations of any table.

## Considered options

1. Compare the file with the tables of payments, returns and refunds.
2. Compare the file with the lines of the account: every line of 1100, whatever recorded it.

## Decision

Option 2. Every line of 1100 is explained by a line of a file, by an approved adjustment (ADR 94) or by its reversal
(a line and its reversal explain each other), and every line of a file by a line of 1100 or by an adjustment. The lines
of payments, returns and refunds, and also those of manual entries and of reversals, are all reconciled. Each line of
the account knows the rail's reference of the operation it comes from, asked of payments' public entry point (ADR 91); a
line with no such operation (a manual entry) has none and is explained only by its reversal or by an adjustment.

## Consequences

- What reconciliation proves is a statement about the money the ledger says it has, and the proof of balance (ADR 96)
  can be written over the account's balance.
- A manual entry on 1100 shows up as missing in the rail in the next file, as it should.
- What it costs: reconciliation needs every line of the account, kept by a consumer of the movements (ADR 91), and the
  reference of each from payments. Option 1 would leave manual entries and module defects outside every check.
