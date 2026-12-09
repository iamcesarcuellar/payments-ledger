# 29. A hold is captured once, all of it or less, by an entry that names it

[Español](../es/adr/0029-single-partial-capture.md)

- Status: accepted; amended by [ADR 30](0030-hold-expiry.md), [ADR 33](0033-capture-by-the-side-that-lowers.md) and [ADR 57](0057-operations-resolve-their-own-holds-and-entries.md)
- Date: 2026-11-26

## Context

A hold ends with money moving or not. The final amount is often less than what was held: a price that
turned out lower, an order that shipped incomplete. Card networks also allow several partial captures of
one authorization. Whatever the capture is, the entry it records and the hold must agree, the rest of
the hold must not stay locked, and a capture and a release that arrive together must leave one outcome.

## Considered options

1. Several partial captures until the hold is used up or expires.
2. One capture, of the whole hold or less, with the rest released at the same instant.
3. Only the exact held amount; any change is a release and a new hold.

## Decision

Option 2.

- **The capture.** One entry of a new kind, `hold_capture`, whose origin is the hold (`hold`, its
  identifier): it debits the held account by the captured amount and credits 1 to 99 destinations, posting
  accounts in the hold's currency other than the held one, each named once, whose amounts add up to the
  capture. Without an amount, the capture takes the whole hold; more than the hold is
  `capture-exceeds-hold`, destinations that do not add up are `capture-destinations-mismatch`. The entry
  obeys every rule of an entry; without a description it takes the hold's.
- **One move.** The held account's debit and the release of the whole hold are a single update of its
  balance, so what was not captured is available again at the instant of the capture and the available
  balance never dips in between.
- **Named both ways, checked by the database.** The hold keeps the entry's identifier; the entry's origin
  is the hold. When a hold becomes captured, a trigger checks that its entry is a `hold_capture` from this
  hold, of its organization, recorded at the instant of the capture, whose lines take exactly the captured
  amount out of the held account. When the entry commits, the deferred check of every entry also requires
  the hold that names it. `Ledger.record` refuses entries of this kind: they come only from `Holds.capture`.
- **Once.** A captured, released or expired hold is not captured again (409 `hold-not-active`, with
  `holdStatus`). Capturing requires an `Idempotency-Key`. Releasing is idempotent by nature and takes none:
  releasing a released hold answers it as it is, a captured or expired one is 409 `hold-not-active`.
- **Together.** A capture and a release of the same hold, arriving at once, both take the hold's row
  first (ADR 31): the first resolves it, the others find it resolved.

## Consequences

- A hold has one outcome and one entry at most; balances and the journal always agree on it.
- Incremental captures are not possible; a module that needs them needs a new decision.
- The capture's entry is reversed like any other entry (a refund); the hold stays captured.
- Entries of kind `hold_capture` can be listed and filtered like the others.
