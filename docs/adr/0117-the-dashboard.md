# 117. The dashboard: three reads, each figure from the ledger or its projection, days in the cutoffs' time zone

[Español](../es/adr/0117-the-dashboard.md)

- Status: accepted
- Date: 2026-11-27

## Context

The panel's first page was a welcome text. It becomes the organization's dashboard: where its money is, whether the
books add up, what happened lately and what asks for attention. Its figures must be the ones the screens they link to
show, from the same source and at the same cut; it must cross modules without any of them reading another's schema; and
it must not take dozens of requests.

## Considered options

1. Compose the page in the browser from the existing lists and reports.
2. One read that answers everything.
3. Three reads made for this page, each where its data lives, with one permission, `dashboard.view`.

## Decision

Option 3.

- `GET /api/v1/balance` (ledger module): every posting account's balance, the materialized one with the deltas still
  pending, which is the balance every account and group shows and the one the trial balance until now compares its
  closing balances with, read in one repeatable-read snapshot with the chart. By currency, never adding COP and USD. The
  position comes from the chart's purposes, never from codes: the rail clearing and the payout bank accounts; the groups of
  customers' and merchants' wallets (balance, held, available); payouts in transit; VAT and withholdings payable; incoming
  payments and payouts to return; unidentified rail funds; and the classes equity, income and expenses. The accounting
  equation compares assets with liabilities plus equity plus income minus expenses, from the same balances, and shows
  both sides; one that does not hold is shown as a defect. The customer-funds indicator is ADR 122's.
- `GET /api/v1/movements/activity` (ledger module, from the movements projection, which is behind by design): today, the
  last seven and the last thirty days (each counting today), and a series by hour of the last 24 hours and by day of the
  last 30 days that starts no earlier than the organization's first movement, so no day is made up. Days are those of the
  time zone the product already uses for its cutoffs (`ledger.payouts.cutoff-zone`, America/Bogota), and the answer names
  it. Figures, by currency, each with how many operations and how much: payments received (gross: what the rail brought,
  not the charges the wallet paid in the same entry), returns and refunds (what left through the rail; a hold's capture
  is told apart by its hold's origin), payouts requested and paid, fees charged (how many, and what they charged) and,
  apart, what returns undid of them, and the result of the period, income minus expenses of the example chart. It says
  how far behind the projection is (the consumer's lag, the lines it does not show yet, until when it shows every line).
- `GET /api/v1/attention` (the API service, which gathers each module's public interface): open reconciliation
  differences; adjustments waiting for a decision and how many the reader may approve (never their own nor one their own
  token proposed); payouts in transit for longer than one bank close (the ledger does not see the simulated bank close; it
  counts the product's cutoffs: requested before the cutoff before the last one); webhook destinations disabled and
  deliveries failed; invariants that fail; entries waiting for a seal for longer than `ledger.seals.late-entry-margin`;
  tokens expiring within `ledger.dashboard.tokens-expiring-within`. Each item is read and sent only to whoever holds its
  module's permission, so the panel never asks for what the role cannot see.

Each figure links to the screen that shows it: an account or the chart's group, the trial balance, the entries of a kind
in the period, the payments, the lists of each item.

## Consequences

- Three requests draw the page; the balance and the equation are exact at their instant, the activity as fresh as the
  projection says.
- What it costs: the activity reads the organization's movements of thirty days and its lines the projection lacks on
  every read (an index by organization and time helps the first); the balance reads every account of the organization.
  The linked lists filter by days of the reader's calendar, so they show the same operations when the reader is in the
  cutoffs' time zone. The dashboard is a management view made with the example chart, not a financial statement, and its
  result of the period is not a tax figure.
