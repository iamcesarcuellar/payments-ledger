# 111. One lock order with tokens and seals

[Español](../es/adr/0111-lock-order-with-tokens-and-seals.md)

- Status: accepted; amends [ADR 99](0099-lock-order-with-reconciliation.md); amended by [ADR 181](0181-security-events-are-kept-in-a-trail-that-only-grows.md)
- Date: 2026-11-27

## Context

API tokens add a row that requests touch (their last use) and that people revoke; seals add the head of each
organization's chain and new rows that refer to entries. Neither may make the money path wait.

## Considered options

1. Take the new locks wherever each path needs them, and retry deadlocks.
2. ADR 99's order, with the new rows placed where no money path meets them.

## Decision

Option 2, in READ COMMITTED.

- **A token's row** is written alone: its last use in a transaction of its own, during authentication and before the
  request's own transaction; its revocation by a person locks it (`FOR UPDATE`) and nothing else; a member's removal
  locks the organization's row first, as every change of membership does, and then revokes that member's tokens.
- **A seal** locks its organization's chain head (`FOR UPDATE`), then reads entries and lines without locks, then inserts
  the seal, its totals and its members (the members' foreign key to the entries takes key-share locks, which nothing on
  the money path conflicts with: entries are never updated) and its event (a new row, ADR 84). It takes no balance,
  hold, payment, payout or reconciliation lock, and no money path takes a seal's lock.
- **Reports** take no lock at all: they read in a REPEATABLE READ snapshot.

## Consequences

- No deadlock between tokens, seals, reports and everything ADR 99 orders, by construction; no money transaction waits
  for a seal or a report.
- What it costs: two sealers of one organization take turns; a revocation and a last use of the same token may wait
  for each other for an instant.
