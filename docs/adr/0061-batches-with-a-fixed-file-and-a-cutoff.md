# 61. Payout batches: a cutoff, a size, and a file built once

[Español](../es/adr/0061-batches-with-a-fixed-file-and-a-cutoff.md)

- Status: accepted; amended by [ADR 72](0072-a-cut-batches-what-it-sees.md) and [ADR 114](0114-the-names-of-the-api.md)
- Date: 2026-11-26

## Context

A batch rail pays what it receives in files, not one payment at a time. The ledger must decide which payouts go into
which file, number the files, and be able to show months later the very bytes it sent. Payouts are requested and
cancelled while a cut runs, and none may be lost, duplicated, or sent cancelled.

## Considered options

1. Build the file each time it is sent or downloaded, from the payouts.
2. Build the file once when the batch is cut, keep its bytes and their SHA-256, and send and serve those.
3. Send each payout to the bank as it is requested.

## Decision

Option 2.

- **The cutoff.** A job of the worker cuts at a cron expression in Colombia's time (`ledger.payouts.cutoff`, by default
  Monday to Friday at 15:00), and a member with `payout.batches.close` closes the batch at once
  (`POST /api/v1/payout-batches`). Both are the same cut.
- **The cut.** It takes the organization's requested payouts, requested up to the moment the cut began, in order of
  arrival, up to the size of a batch (`ledger.payouts.batch-size`, 500); the rest go into further batches of the same
  cut. Each batch is one short transaction that locks the organization's batch counter, then the payouts it takes, in
  identifier order (ADR 66): a payout being cancelled is waited for and left out as cancelled, and one requested after the
  cut began waits for the next. With nothing requested no batch is made. Batches are numbered 1, 2, 3 within the
  organization.
- **The file** is built from the batch alone (ADR 67): its count and control sum and, per payout, its identifier, its
  amount and its destination. Its bytes and SHA-256 are written with the batch; a check in the database ties the two, and
  a deferred check ties the batch's count and sum to its payouts. Downloading it always gives the same bytes, with a
  `Repr-Digest` header.

## Consequences

- What was sent can be shown and checked, byte for byte, for ever.
- A cut never waits for the bank: building a file is a computation, and sending it is the worker's next step (ADR 62).
- The cutoff and the batch size are rules of this product, set by properties, not norms of any bank.
- Keeping every file costs its bytes in the database; a batch of 500 payouts is well under a megabyte.
