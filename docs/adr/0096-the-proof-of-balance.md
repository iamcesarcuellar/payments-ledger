# 96. The proof of balance, the photo of each file, and what nothing explains

[Español](../es/adr/0096-the-proof-of-balance.md)

- Status: accepted
- Date: 2026-11-27

## Context

Differences say what the files and the ledger disagree on. Whether every peso of the clearing account is accounted for
needs one equality that holds at every moment, and a way to tell a defect of the product from one more difference.

## Considered options

1. Trust the differences: if each is right, the account is right.
2. An equality over the account's balance, checked at every moment, whose remainder is shown as a defect.

## Decision

Option 2. For each organization and at every moment: the balance of 1100 in the ledger equals the closing balance of the
last reconciled file, plus what is in transit, minus what the open differences add up to (each with its sign). In
transit is what the ledger recorded in 1100 after that file's cut and is not matched yet: the ledger's lines after the
cut, less the adjustments recorded since and the lines that joined an element since.

- **Not a difference.** What the equality leaves over is shown as `unexplained`, with its amount: it must be zero, and
  anything else is a defect of the product. The worker measures it every 10 s for every organization, logs it as an error
  and keeps it in the gauge `ledger.reconciliation.unexplained`.
- **One moment.** The ledger's figures (the balance with its pending deltas and the lines on both sides of the cut) come
  from one statement of its public read entry point `LedgerTurnover`; reconciliation's own figures are read under the
  organization's lock (a reconciliation) or in the same repeatable-read snapshot (`GET /api/v1/reconciliation/proof`).
- **The photo.** Each file, when reconciled, keeps its photo: the ledger's balance, what was in transit, the open
  differences, what nothing explained, the lines matched and the differences opened by type.

## Consequences

- A bug that loses or counts a line twice shows as unexplained, not as a difference someone would adjust away.
- What it costs: every proof reads the account's lines since the cut; a line committed late with an instant before the
  cut shows as unexplained until the next run of the worker attaches it, a few seconds later.
