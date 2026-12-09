# 36. Each message of the rail has one effect

[Español](../es/adr/0036-one-effect-per-rail-message.md)

- Status: accepted
- Date: 2026-11-26

## Context

A rail delivers again what it is not sure arrived: the same order twice, the same confirmation twice, copies
at the same moment, answers late or lost. The ledger must answer the same thing to the same message, record one
payment and one entry whatever arrives, refuse a message that contradicts what it already knows, and still end
every payment when a confirmation never comes. The `Idempotency-Key` piece of ADR 24 serves the API's clients; the
rail's messages carry identifiers of their own.

## Considered options

1. Store every message received and compare whole messages.
2. Use the identifiers the rail gives each operation, with the payment's row as the record of what was decided.
3. Make the rail never repeat anything (exactly-once delivery).

## Decision

Option 2.

- **Orders.** The rail's transaction identifier (`TxId`) is unique per organization in `payments.incoming_payments`.
  A copy waits on that index until the first one commits, then reads it: with the same content (a SHA-256 of what
  the order says, kept with the payment) it answers the same decision; with other content it answers RJCT AM05 and
  changes nothing.
- **Notices.** A settlement notice locks the payment's row, and its status decides: an accepted payment is
  completed, unapplied or failed; a payment that already ended as the notice says is left alone (counted as
  repeated); a notice that contradicts how it ended, or that is about a payment never accepted or unknown, is
  refused with 409 rail-message-rejected and counted. The ledger keeps one entry per payment anyway: a unique index
  on the origin of entries of kind incoming_payment (ADR 35).
- **Silence.** An accepted payment whose confirmation does not come within 30 seconds is asked about (pacs.028)
  by the worker, which applies the answer under the same row lock, so a late notice and the job never both apply.
- **Signatures.** A captured message cannot be played later: signatures are valid for 30 seconds (ADR 42). Inside
  that window a repetition is the same message, and the rules above apply.

## Consequences

- Duplicates, copies at once and lost confirmations all end in one payment and at most one entry.
- The fingerprint, not the raw message, is compared, so a redelivery with a new message instant is the same order.
- A rail that changed its mind after the fact is visible in metrics and logs, never applied silently.
