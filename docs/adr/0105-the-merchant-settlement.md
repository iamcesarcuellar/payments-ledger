# 105. The merchant settlement: built from the wallet's lines, tied to the ledger

[Español](../es/adr/0105-the-merchant-settlement.md)

- Status: accepted
- Date: 2026-11-27

## Context

A merchant's settlement for a period gathers what it was paid and charged, what was returned and refunded, what it was
paid out, what the release schedule still keeps apart, and its wallet's balances. Its figures live in four modules
(payments, pricing, payouts, the ledger), and no module reads another's schema. It must add up to the ledger, and say so.

## Considered options

1. A new module for reports, depending on every other.
2. Build it in payments, from payments' tables.
3. Build it in payouts, from the wallet's lines in the ledger, classified by what each entry comes from, and enrich them
   with payments' figures through payments' entry point.

## Decision

Option 3. Payouts already depends on payments, the ledger and accounts, so no new dependency or module appears.

- The ledger gives, through its new entry point `AccountActivity`, the wallet's balance before the period, every line of
  the period with what its entry comes from (and, for the capture of a hold, what that hold comes from) and the balance
  at the end, and what release holds (from an incoming payment) still keep apart at the end.
- Each line takes its place: a payment's credit (with its amount, fee, VAT and withholdings, from payments' new entry point
  `PaymentFigures`, which reads pricing's charges through pricing's entry point), a return's or a refund's capture, a
  payout requested, cancelled, rejected or returned back to the wallet; anything else (a manual entry, a reversal) is shown
  as other movements, never dropped. Payouts paid, and those given back to 2700 because the wallet was closed, come from
  payouts' own table: they do not move the wallet.
- **What ties it to the ledger**: opening, plus everything that raised the wallet, minus everything that lowered it, equals
  the closing balance, which is the ledger's balance of the wallet at the end; with the period running until now it also
  equals the wallet's materialized balance in the same snapshot. A third equality checks that each payment's net is its
  amount minus its charges, as they were written. The report shows the three with their numbers.
- It is of a merchant's wallet (422 `wallet-not-a-merchant` otherwise), in JSON and CSV, with every operation and its
  identifiers, and no payer's name or document.

## Consequences

- The settlement cannot disagree with the ledger without saying so: its sums are the ledger's lines.
- What it costs: it reads the wallet's lines of the period and the figures of its payments, returns and refunds in one
  snapshot, which bounds it by the report's limits (ADR 110); operations are classified by the kinds that exist today, and
  a new kind of entry on a wallet would appear as an other movement until it gets its place.
