# 72. A cut makes one batch of the payouts it sees when it begins

[Español](../es/adr/0072-a-cut-batches-what-it-sees.md)

- Status: accepted; amends [ADR 61](0061-batches-with-a-fixed-file-and-a-cutoff.md)
- Date: 2026-11-27

## Context

A cut took, round after round, the payouts requested before its instant whose request had committed by then. While
payouts were being requested at the same time, each round found the few that had committed since the round before, and
one manual cut made batches of 49, 9, 2, 1, 1 and 1.

## Considered options

1. Keep the rounds, and take only payouts requested some time before the cut.
2. Read once, when the cut begins, which payouts are requested, and batch exactly those.

## Decision

Option 2. A cut reads the organization's requested payouts in one statement (those whose request has committed by then),
oldest first, and makes one batch of them; only when they are more than the size of a batch does it make more, each of at
most that size. Each batch is still one transaction that locks the counter and then those payouts (ADR 66); a payout
cancelled meanwhile is left out, and a batch left with none is not made. A payout whose request commits after the cut
began waits for the next cut.

## Consequences

- A cut makes the fewest batches its payouts need.
- What it costs: a payout requested a moment before a cut, whose transaction had not committed, waits for the next cut
  (or a member's "close now").
