# 38. A return sets the money apart with a hold until the rail answers

[Español](../es/adr/0038-returns-with-a-hold.md)

- Status: accepted; amended by [ADR 55](0055-a-return-undoes-the-charges.md), [ADR 57](0057-operations-resolve-their-own-holds-and-entries.md) and [ADR 65](0065-refunds-are-partial-returns-that-keep-the-charges.md)
- Date: 2026-11-26

## Context

A completed or unapplied payment may go back to its payer, whole and once, with a reason, through the rail
(pacs.004). The rail decides: it may settle the return, reject it, or its answer may be lost. Meanwhile the money
must not be spent, the wallet must not go negative, no peso may leave twice, and no transaction may wait for the
rail (ADR 35).

## Considered options

1. Debit the wallet at once and credit it back if the rail rejects.
2. Send first and move the money only when the rail answers.
3. Set the money apart in a hold, send outside any transaction, and capture or release the hold with the answer.

## Decision

Option 3, in three steps.

1. **Prepare.** The payment's row is locked; it must be completed or unapplied, with no other return pending or
   completed (a partial unique index). For a completed payment, a hold of the whole amount is placed on the wallet
   (ADR 28), from the return (`payment_return`), lasting 30 days: longer than any return takes to be resolved. If
   the wallet no longer has the amount available, the request is refused with 422 and nothing is sent. The return
   is written pending. An unapplied payment's money is in 2600 already.
2. **Send.** The return message goes to the rail with no transaction open.
3. **Resolve.** Settled: the hold is captured whole into the rail's clearing account (1100), one entry of kind
   `hold_capture`; for an unapplied payment, an entry of kind `payment_return` moves 2600 to 1100. The return is
   completed and the payment returned. Rejected: the hold is released, the return is rejected and the payment may
   be returned again. No answer: nothing changes; the worker asks the rail after 30 seconds and resolves it, or,
   if the rail never got it, sends the very same message again.

The return names its hold and its entry through composite foreign keys on their organization and origin, so the
database checks that the hold comes from this return and that the entry comes from its hold (or from the return
itself). A trigger lets a return be born pending and resolved once; a deferred check keeps a completed return and
its returned payment together. Returning requires an Idempotency-Key and the `payments.return` permission (owner
and admin).

## Consequences

- The money of a pending return can be neither spent nor returned twice; a rejection gives it back at once.
- A return whose answer is lost resolves on its own, a few seconds after the worker asks.
- If the rail stayed silent for longer than the hold's 30 days, the hold would expire with the return still pending.
