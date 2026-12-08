# A walk through the panel

With the [local stack](local-stack.md) up and its demo data, the panel is at <http://127.0.0.1:8701>. The menu has its groups in
this order, and shows each person only what their role lets them see.

- **Overview.** The dashboard, below.
- **Ledger.** Accounts (the chart with the balance of every account and group), Wallets (each customer's and merchant's balance,
  held and available, with its keys, payouts, statement and, for merchants, settlement and pricing), Entries (filtered by account,
  kind, operation, period and who recorded it; each entry as a table or as T accounts, with its operation, its reversal and its
  seal), Holds and Seals (what waits for a seal, the chain, sealing now and verifying it).
- **Money in and out.** Payments (what the simulated rail delivered, with returns, refunds and the trail of each payment), Payouts
  (requests, batches and the bank's answers, with each payout's trail) and Pricing (fees, VAT, withholdings and the release
  schedule).
- **Control.** Reconciliation (the proof of balance, the settlement files and the differences, with their adjustments to propose
  and approve), Reports (the trial balance) and System health, below.
- **Integrations.** Webhooks (destinations and their deliveries) and Tokens (owners and admins create, list and revoke API tokens).
- **Organization.** Its name, its members with their roles, and the security trail, which owners and admins read: sign-ins, their
  failures and waits, sign-outs, password changes and their failures, tokens, invitations, roles, members and the decisions on
  reconciliation adjustments, each with when it happened and, where somebody was signed in, who acted.
- **Simulated rail and bank**, apart at the bottom of the menu: not part of the product. It sends payments to the demo wallets'
  keys and QR codes, switches the rail's and the bank's faults, closes the rail's settlement day and asks for differences in a
  settlement file, closes the bank's business day, deposits at the bank, and shows what the webhook test receiver got.

## The dashboard

First, what asks for attention: open differences, adjustments waiting for approval, late payouts, disabled webhook destinations and
failed deliveries, failing invariants, entries waiting long for a seal, and tokens about to expire.

Then, by currency and from the ledger, the organization's position by purpose of the chart, the accounting equation and an indicator
of customer funds: what is owed to customers against the money at the rail and at the bank. And, from the movements projection, the
activity of today, the last seven and the last thirty days, with a chart by hour and by day. Most figures lead to the screen that
shows them.

It is a management view made with the example chart, not a financial statement.

## An entry and an operation

An entry can also be shown as T accounts. Every operation shows its trail: its entries in order, each in T accounts, and their net
effect on every account.

## System health

The organization's [invariants](invariants.md), which owners and admins can evaluate on demand, with the history of their failures. And
the whole system's outbox, consumers, projections and background jobs, with when each was measured and a state by thresholds of the
local stack: they are counts and ages of the whole system, never another organization's data.
