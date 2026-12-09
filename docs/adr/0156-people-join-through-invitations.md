# 156. People join through invitations, and registrations are counted per address

[Español](../es/adr/0156-people-join-through-invitations.md)

- Status: accepted; amends [ADR 24](0024-idempotency-by-header-and-fingerprint.md)
- Date: 2026-12-02

## Context

A member was added by the address of an existing account, and an address nobody had registered was refused with
`422 user-not-registered`. Every registered person owns an organization of their own, where they may add members, so
anyone could ask whether any address had an account. Registering also tells it, with `409 email-already-registered`:
without a confirmation e-mail, which the first version does not send, there is no way to answer a registration without
saying whether its address is taken.

## Considered options

1. Keep adding members by the address of an account.
2. Invite an address with a role, answered the same whether or not anybody registered with it; the invitation becomes a
   membership when that person registers, signs in or asks who they are.
3. Confirm addresses by e-mail before saying anything, which needs an e-mail service.

## Decision

Option 2, and registrations counted per address. `POST /api/v1/organization/members` no longer exists;
`/api/v1/organization/invitations` lists, creates and cancels invitations. An organization has at most one open
invitation per address; only whoever manages owners invites an owner or cancels an owner's invitation. Accepting is
one transaction that locks the person's open invitations: requests at once make one membership. Inviting the address of
a member answers `409 already-a-member`, which tells only what the member list already shows.

Registration keeps answering `409 email-already-registered`, and is counted per address as failed sign-ins are (ADR
155): 10 registrations free, then a wait of 1 minute that doubles up to an hour, forgotten after 24 hours.

## Consequences

- Nobody learns from the members' operations whether an address has an account.
- Registering still tells it, at most ten times a day from one address before the waits begin. Confirming addresses by
  e-mail, which would end it, is on the roadmap.
- The API changes: an operation removed and three added, declared in [the API's changes](../api/declared-changes.md).
- The panel invites instead of adding, and lists the open invitations with a way to cancel them.
