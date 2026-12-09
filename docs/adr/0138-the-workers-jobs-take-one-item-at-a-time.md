# 138. The worker's jobs take what waits one item at a time

[Español](../es/adr/0138-the-workers-jobs-take-one-item-at-a-time.md)

- Status: accepted; amends [ADR 40](0040-payment-keys-and-holder-documents.md) and [ADR 62](0062-files-through-an-outbox-and-a-status-query.md)
- Date: 2026-11-28

## Context

Most of the worker's jobs already took their organizations or rows one at a time: one that failed was logged and the
next one went on (the sealer, the batch cutoff, the reconciler, the mailbox reader, the resolvers of pending payments,
returns and refunds). Two did not. The exchange with the bank (ADR 62) stopped a step at the first batch, organization
or file that failed with an error of its own, and the key settler (ADR 40) stopped at the first key. Both start every
run from the oldest rows, so one that fails every time stopped every run before the others.

The exchange also sent the closed batches oldest first, by identifier, a bounded number per run: once as many batches
as that bound were refused for good by the bank, no newer batch would ever be sent.

## Considered options

1. Leave the jobs as they were: an operator fixes the row that blocks the others.
2. Take each item on its own, and send the batches never tried first, then the one tried longest ago.
3. Also move a batch the bank keeps refusing to a state of its own after a number of attempts.

## Decision

Option 2. Each step of the exchange and the key settler try each item on their own: one that fails with an error of
its own is logged as an error and left for the next run, and the step goes on with the next item. A batch whose sending
failed that way is recorded as an attempt (`failed: the worker could not send the file`, counted under the outcome
`failed`), like one the bank refused or did not answer. The batches waiting to be sent go in the order of their last
attempt, those never tried first.

Option 3 changes the batch's states and its events: a batch refused for good stays closed and is tried again in its
turn, and the backlog's gauge, its attempts and its last error show it.

## Consequences

- One batch, organization, file or key that fails does not stop the others, in this run or in the next ones.
- A batch the bank keeps refusing is tried again after every newer one, never before.
- The resolvers of pending payments, returns and refunds and the key settler still take the oldest rows first, and the
  bank's received files go in order of organization: with more rows stuck for good than a run takes, newer ones would
  wait. They have no column of their last look; whether one is needed is measured under load.
