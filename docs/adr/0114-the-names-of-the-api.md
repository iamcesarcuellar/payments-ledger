# 114. The names of the API follow one vocabulary

[Español](../es/adr/0114-the-names-of-the-api.md)

- Status: accepted; amends [ADR 41](0041-qr-codes.md), [ADR 56](0056-the-withholding-summary.md), [ADR 61](0061-batches-with-a-fixed-file-and-a-cutoff.md), [ADR 85](0085-consumer-lag-measured-by-the-worker.md) and [ADR 91](0091-the-ledger-side-as-a-third-consumer.md); amended by [ADR 140](0140-the-events-say-adjustment.md)
- Date: 2026-11-27

## Context

The API's vocabulary for money is payments, refunds, payouts, balance, movements, reports and webhooks. Some routes used
other words for those things, or names the panel and the events do not use: payout batches sat at their own root, a
withholding summary under the wallet although it is a report, the reconciliation's adjustments were called resolutions in
the routes and adjustments everywhere else, its settlement files were "files", a wallet's payment keys were "keys" (now
that API tokens exist, an ambiguous word), its QR code a query of its own, the state of the events had a root while the
system's health was about to have another, and the organization's balance was nowhere. Nobody integrates yet: names can
change once, without leaving the old one as an alias.

## Considered options

1. Keep every name and only document the vocabulary.
2. Rename everything into the seven words, entries and holds included.
3. One rule: what belongs to a resource of the vocabulary is reached under it; what belongs to a wallet stays under the
   wallet, named with the vocabulary's word; the ledger's own records and the organization's administration keep the
   nouns of the product (accounts, wallets, currencies, entries, holds, pricing, reconciliation, seals, organization,
   members, tokens), for which the vocabulary has no other word; an action on a resource is a verb under it, as now.

## Decision

Option 3, applied once to routes, parameters and fields of answers, in the API, the OpenAPI document, the guide and the
panel:

| Before | After |
| --- | --- |
| `/payout-batches`, `/payout-batches/{id}`, `/payout-batches/{id}/file` | `/payouts/batches`, `/payouts/batches/{id}`, `/payouts/batches/{id}/file` |
| `/wallets/{id}/keys`, `/wallets/{id}/keys/{keyId}/cancel` | `/wallets/{id}/payment-keys`, `/wallets/{id}/payment-keys/{keyId}/cancel` |
| `/wallets/{id}/qr?keyId=` | `/wallets/{id}/payment-keys/{keyId}/qr-code` |
| `/wallets/{id}/withholding-summaries/{year}` | `/reports/withholding-summary?walletId=&year=` |
| `/reconciliation/files`, `/files/{id}`, `/files/{id}/content` | `/reconciliation/settlement-files`, `…/{id}`, `…/{id}/content` |
| `/reconciliation/differences/{id}/resolutions` | `/reconciliation/differences/{id}/adjustments` |
| `/reconciliation/resolutions/{id}` and its `/approve`, `/reject`, `/withdraw` | `/reconciliation/adjustments/{id}` and the same actions |
| a difference's `resolutions`, a history item's `resolutionId` | `adjustments`, `adjustmentId` |
| problems `resolution-not-found`, `resolution-pending`, `resolution-not-pending` and their members `resolutionId`, `resolutionStatus` | `adjustment-not-found`, `adjustment-pending`, `adjustment-not-pending`, `adjustmentId`, `adjustmentStatus` |
| `/events/status` | `/health`, which also carries the background jobs (ADR 116) |
| (no balance resource) | `/balance`, the organization's balance by purpose (ADR 117) |

Kept, each for its reason: `/wallets/{id}/payout-destinations` (a wallet's own, named with the vocabulary's word, like its
payment keys), `/entries`, `/holds`, `/accounts`, `/wallets`, `/currencies`, `/pricing`, `/seals`, `/reconciliation` with
`differences`, `proof` and `mailbox/read`, and the actions (`/close`, `/reopen`, `/cancel`, `/approve`, `/reject`,
`/withdraw`, `/pause`, `/resume`, `/disable`, `/revoke`, `/capture`, `/release`, `/reverse`, `/return`, `/deactivate`,
`/resend`), one verb per action. Not changed, because a written migration, a topic, a type or a field of an event holds
them: the origin type `reconciliation_resolution` of an adjusting entry (and of the trail), the events' field
`resolutionId`, the event types and topics, and the permission codes `keys.view`, `keys.manage` and `events.view`, which
API tokens keep as scopes.

In the panel, the screens whose route carried an old name follow it: a settlement file moves from
`/reconciliation/files/{id}` to `/reconciliation/settlement-files/{id}`, an adjustment from
`/reconciliation/resolutions/{id}` to `/reconciliation/adjustments/{id}`, and the print view of a withholding summary
from `/wallets/{id}/withholding-summaries/{year}` to `/reports/withholding-summary?walletId=&year=`; the panel's own
names for an adjustment (its route's parameter, its type, its query, its translation keys) say adjustment. The payout
batches' screens already lived at `/payouts/batches`.

## Consequences

- A reader finds the payouts' batches and destinations' siblings under payouts, the reports under reports, and one word
  for adjustments and settlement files across the API and the panel, the word the events' types already used.
- What it costs: every client of the old names would break; there is none yet, and the guide says that the policy of not
  breaking what is published applies from the first release. Some old names stay in the ADRs before this one (41, 56, 61
  and 85, marked in the index as amended by this one), which are not rewritten.
