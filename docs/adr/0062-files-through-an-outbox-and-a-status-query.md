# 62. Files through the bank's outbox, read by cursor, and a status query; not notices from the bank

[Español](../es/adr/0062-files-through-an-outbox-and-a-status-query.md)

- Status: accepted; amended by [ADR 138](0138-the-workers-jobs-take-one-item-at-a-time.md)
- Date: 2026-11-26

## Context

A batch goes to the bank as a file; the bank answers, a day later, with files of its own: a status report per batch and
notices of payouts it returns after paying. The ledger must send each batch until the bank has it, apply every answer
once, survive a crash between taking a file and applying it, and recover an answer the bank never published.

## Considered options

1. The bank calls the ledger back with each answer, as the rail delivers its messages.
2. The ledger uploads each file and reads the bank's outbox from a cursor; when an answer is missing, it asks about the
   batch.
3. The ledger asks about each payout on its own.

## Decision

Option 2, every request and answer signed (ADR 42, 67), all of it by the worker, outside any transaction while the bank
is asked.

- **Send.** The worker uploads each closed batch's file; the batch and its payouts become sent when the bank acknowledges
  it. A failed upload is sent again with the same bytes, which the bank answers the same (it receives a message once).
- **Take.** For each organization, the worker reads the outbox after its cursor, downloads each file, checks its SHA-256
  and keeps it whole, moving the cursor past it in the same transaction. The bank numbers each client's outbox under its
  account's lock, so a reader by cursor never skips a file.
- **Apply.** Each kept file is then applied once, transaction by transaction (ADR 64).
- **Ask.** About a batch sent more than `ledger.payouts.status-wait` ago (a minute) and still unanswered, the worker asks
  the bank how it stands, again every `status-interval` (30 seconds). The bank then publishes a report it held back, and
  the next reading of the outbox takes it.

## Consequences

- No endpoint of the ledger needs to be reachable by the bank, and taking a file and applying it are two steps a crash
  cannot merge or lose.
- Answers arrive within the worker's interval after the bank publishes them.
- A batch the bank is slow to answer is asked about regularly until it is answered; the interval is to be tuned under load.
- Option 1 would need the ledger to accept a whole file in one request and to answer it in time; option 3 multiplies
  the requests by the payouts.
