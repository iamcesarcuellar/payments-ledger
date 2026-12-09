# 95. Two people for every adjustment, and the database refuses one

[Español](../es/adr/0095-two-people-for-every-adjustment.md)

- Status: accepted
- Date: 2026-11-27

## Context

An adjusting entry changes what the ledger says the organization holds. No adjustment should be recorded by one person
alone, and that rule must hold even if the code above the database had a defect.

## Considered options

1. One member with a permission records the adjustment.
2. A member proposes and another approves, checked by the service.
3. As 2, and the database refuses a resolution decided by whoever proposed it.

## Decision

Option 3. "Dual approval" here means this and nothing more: one member proposes, another approves, and the database
refuses that they be the same.

- **Propose.** A member with `reconciliation.resolve` (owner, admin and operator) proposes the adjustment of an open
  difference, with a note of up to 500 characters; the proposal names the entry's two accounts and amount, fixed by the
  difference (ADR 94). One pending proposal per difference at most (a partial unique index).
- **Decide.** Another member with `reconciliation.approve` (owner and admin) approves (the entry is recorded at once) or
  rejects with a note. Whoever proposed gets 403 own-proposal, and the table refuses it too: an approved or rejected
  resolution's decider differs from its proposer (a check constraint). Rejected or withdrawn, the difference stays open
  and takes another proposal.
- **Withdraw.** Only whoever proposed it, while it is pending (403 not-the-proposer otherwise).
- **Cancel.** A pending proposal of a difference that closes on its own is cancelled by the system, with the reason.
- **Retries.** Proposing, approving, rejecting and withdrawing carry an Idempotency-Key; every change locks the
  organization's reconciliation row first, so ten approvals at once leave one entry (and the ledger keeps one entry per
  resolution).
- **One member.** An organization with a single member cannot approve anything: that is the rule.

## Consequences

- No adjustment exists that one person decided alone, whatever the code does.
- What it costs: an organization needs two members with the right roles to settle differences, and every proposal waits
  for the second. Option 2 would rest the rule on code alone.
- It is not presented as compliance with any rule or standard of control.
