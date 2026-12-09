# 64. Each answer of the bank has one effect: repeated, late, lost, contradictory, and the return before the payment

[Español](../es/adr/0064-each-bank-answer-has-one-effect.md)

- Status: accepted
- Date: 2026-11-26

## Context

A bank publishes the same report twice, publishes it a day late, never publishes it until asked, says something that
contradicts what it said before, names a transaction that is no payout of the organization, or returns a payout before
the ledger has seen it paid (its report was lost or late). The ledger must apply each answer once, refuse to apply what
contradicts a final step, keep a record of every anomaly, and never drop a return.

## Considered options

1. Apply whole files in one transaction and rely on the file's identity alone.
2. Record each file taken, apply it transaction by transaction under the payout's lock, record what each transaction did
   in the same transaction as its effect, and park a return that comes before its payment.
3. Ask the bank about every payout before applying anything.

## Decision

Option 2 (V013).

- **Per file.** A file is kept once by its identifier at the bank; a second file with a message already applied (a
  repeated report) is recorded as repeated and has no effect; a file nobody can read is recorded as unreadable.
- **Per transaction**, in a transaction of its own, so that no transaction moves the money of two payouts: the payout's
  row is locked and its status decides. Paid or rejected for a sent payout moves it (ADR 60); the same answer again is
  repeated; an answer that contradicts a final step (paid after rejected, a return of a rejected payout) changes nothing,
  is logged as an error and counted; an identifier that is no payout of the organization is recorded as unknown and
  counted. What each transaction did is written to `payouts.bank_answers` with its effect, keyed by file and position, so
  a file applied again after a crash does nothing twice.
- **The return before the payment.** A return of a payout that is still sent is kept in `payouts.waiting_returns`: it is
  neither applied nor dropped, and the transaction that records the payment applies it right after, in the same
  transaction.
- **Late and lost.** A late report simply arrives later, and the payouts stay in transit until then; a lost one is
  recovered by asking about the batch (ADR 62). An answer for a payout whose batch the ledger has not seen acknowledged
  is left for the next pass.
- **Telemetry.** Answers are counted by what the bank said and what it did here; recovered reports, files sent and their
  retries, waiting returns and what payouts keep in 2300 and 2700 are measured.

## Consequences

- However the bank repeats, delays or loses its files, each payout moves once per step, and every anomaly is on record.
- A file applies in as many short transactions as it has payouts, plus a few around them.
- A contradictory answer needs a person: the product records it and leaves the payout as it was.
