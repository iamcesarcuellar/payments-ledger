# 118. T accounts from the API, and the trail of an operation by the entries' origins

[Español](../es/adr/0118-t-accounts-and-the-trail.md)

- Status: accepted
- Date: 2026-11-27

## Context

An entry read as a table of lines says little about what it did to each account; an operation (a payment with its return
and refunds, a payout with its steps) leaves several entries, and nothing showed them together. The panel must not do
decimal arithmetic, and should not add money at all.

## Considered options

1. Draw T accounts in the browser from the lines, adding amounts there.
2. A trail endpoint in each module, each knowing its operation's entries.
3. The ledger gives every entry its T accounts and its check of debits and credits per currency, and lists the entries of
   any set of origins with their net effect; the panel names the origins of the operation it shows.

## Decision

Option 3. `GET /api/v1/entries/{id}` carries `tAccounts` (one per account and currency the entry touches: its debit lines,
its credit lines, each side's total, the account's type and normal side, and what the entry does to its balance on that
side, `change` and `effect`: increase, decrease or none) and `checks` (debits and credits per currency, and whether they
are equal), and `sealNumber`. `GET /api/v1/entries/trail?origin=type:id…` (up to 20 origins) reads in one snapshot every
entry whose origin is one of them, in the order they were recorded, each with its T accounts and its seal, and the net
effect of all of them on every account, built the same way from all their lines: per account, the sum of its debits and of
its credits and the change on its normal side. The entry list gains the filters `originType`, `originId`,
`recordedByKind` (person, token or system) and `recordedBy`, and each entry its `sealNumber`; an index by organization,
origin type and origin serves both. A payment's trail names the payment, its return and its return's hold and its
refunds' holds (a capture's origin is its hold); a hold's, the hold; a payout's, the payout; a reconciliation adjustment's,
the adjustment. An account in a period is drawn as a T from its statement (ADR 104): the same source and limits, its
opening balance on its normal side, its movements on each side, the period's totals and its closing balance.

## Consequences

- Every figure of a T comes from the API as an integer of the currency's minor unit; the browser formats it only.
- What it costs: the panel knows which origins make an operation's trail (the payment page names its return's and refunds'
  holds), and an entry's answer is larger. A trail of many entries reads them all with their lines.
