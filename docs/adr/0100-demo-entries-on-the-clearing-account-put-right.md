# 100. The demo's manual entries on the rail clearing account are put right before its first settlement file

[Español](../es/adr/0100-demo-entries-on-the-clearing-account-put-right.md)

- Status: accepted
- Date: 2026-11-27

## Context

Before the simulated rail existed, the demo data recorded the top-ups of Demo Wallet SAS and the sales of Demo Marketplace
SAS as manual entries on the rail clearing account (1100). The rail never settled them: the organizations' first files
would show each one as missing in the rail. The demo must show a first day reconciled with no difference, and entries
are never changed or deleted.

## Considered options

1. Leave them and let the first file show them as differences.
2. Approve adjustments for them in the demo.
3. Put them right as a bookkeeper would: record each one again where the money really came in, and reverse the entry on
   1100, so that the entry and its reversal explain each other (ADR 89).

## Decision

Option 3, in the demo data, before the first close of the rail's day: each top-up and each sale is recorded again as a
bank transfer (a debit of 1200, with the same deposit, by a fixed reference, at the simulated bank, so 1200 still equals
that account) and the entry on 1100 is reversed. Each step is found before it is done again, so repeating the demo changes
nothing.

## Consequences

- The demo's first files reconcile with no difference, and the wallets keep their balances.
- What it costs: the demo carries six corrections that tell how the data came to be; a database created from scratch goes
  through them too.
