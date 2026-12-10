# 295. Every answer says what happened, the same on every path

[Español](../es/adr/0295-every-answer-says-what-happened.md)

- Status: accepted; amends [ADR 7](0007-api-errors-problem-types.md)
- Date: 2026-12-10

## Context

Writing the API's reference from its code ([ADR 287](0287-the-api-is-described-beside-its-code.md)) read every answer
beside the paths that give it, and found answers that said something other than what happened: texts written for the
first path that raised them, members that pointed where the request had nothing, a `401` without its challenge, a body
read without its declared rules, figures of zero where the ledger held money, and one rule applied by two operations in
two ways. Each was documented as it was, and none moved money.

## Considered options

1. Leave each as the reference describes it.
2. Change what each says, so that the answer is true on every path that gives it, and keep what the API answers otherwise.

## Decision

Option 2, case by case:

- **Texts.** `idempotency-key-required` says the operation requires the header, not that it moves money;
  `system-account-locked` names reopening; `currency-mismatch` speaks of the amount, which a hold has too;
  `key-already-registered` says when the key is already the asking wallet's; `key-registration-in-progress` no longer
  says another request has it; a registration whose key was refused meanwhile gets a `key-not-active` of its own, which
  says so; `hold-from-operation` says the hold expires; `not-a-rail-participant` names every way of becoming one;
  `webhook-url-invalid` names spaces; `webhook-event-type-not-offered` names reconciliation.
- **Members.** `document-invalid` points where the request carried the number (`#/holder/document/number` when a wallet
  is created); `payment-amount-out-of-range`, about the QR code's query parameter, names it in `parameter` instead of
  `pointer`; the movements summary with a start at or after the present and no end refuses `from`, the parameter sent.
- **Challenges.** Every `401` carries `WWW-Authenticate`: `invalid-credentials` the API's Bearer challenge, and
  `rail-signature-invalid` the scheme of the rail's endpoints, `Rail-Signature realm="rail"`.
- **Rules.** `POST /api/v1/webhooks` checks its body as declared: a missing field is `400 invalid-request`. The trial
  balance reads its currency as a hold does, in any case.
- **Figures.** The proof of balance before the first read of the mailbox shows what the clearing account holds, all in
  transit, instead of zeros. A payout cancelled after its wallet closed shows its step in the merchant's settlement. A
  cut of payouts with nothing requested asks the simulator nothing, so it cannot fail for its sake.
- **What stays.** `access-denied` stays as the security filters' last answer, with the unit test that reaches it.
  Withdrawing a proposal stays with whoever proposed it, exactly, as the database also requires, while deciding one
  excludes the creator of the token that proposed it too: one is an act of the proposer, the other keeps two people
  apart. These stay as the reference describes them, because changing them would break or add to what clients read, or
  because they are true and their descriptions say so: the seals' `before` and `nextBefore`; `stale` always false on
  the outbox; the activity's `fees` counted in fee lines; an incomplete statement's reason in its CSV's `entry_kind`
  column; the statement's equality, which holds by construction and says so; the counts in `left` and `right` of two
  checks; a trial balance with no rows for a currency the organization does not use; the newest 50 failure periods of an
  invariant; the limits of 1,000 and 10,000 on a settlement file's differences; a difference's `fileLine`, whose `role`
  and `openDifferenceId` are null there; a mailbox read's `answered`, and a read that stops at an entry, which shows as
  `entries` larger than its counters and is read again by the next one; the notes' length checked with their spaces; an
  invitation that becomes a membership on signing in; a wallet for an existing holder that keeps the holder as it is; a
  payment's `settledAt` as the ledger recorded it; the trail's rows of no organization; a fee version switched off whose
  bounds are still checked; and the list of banks, which asks the rail.

## Consequences

- An answer read on any path that gives it says what happened there.
- The changes to members and to the webhook's body are declared as changes of the contract, in
  [the declared changes](../api/declared-changes.md); the texts are not part of the contract.
- Each change has a test that fails without it.
