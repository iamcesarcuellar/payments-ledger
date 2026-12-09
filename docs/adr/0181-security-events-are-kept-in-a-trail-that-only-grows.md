# 181. Security events are kept in a trail that only grows

[Español](../es/adr/0181-security-events-are-kept-in-a-trail-that-only-grows.md)

- Status: accepted; amends [ADR 102](0102-what-only-a-person-does.md) and [ADR 111](0111-lock-order-with-tokens-and-seals.md)
- Date: 2026-12-02

## Context

The product kept no record of who signed in or failed to, when a failure imposed a wait, who signed out, who created
or revoked a token, who invited, removed or changed the role of a member, or who approved or rejected an adjustment.
Some of these changes leave nothing in their own rows: a removed membership is deleted, a changed role keeps only its
time, a cancelled invitation does not say by whom. The logs carry no person's data (ADR 179) and are not kept.

## Considered options

1. Write these events to the logs.
2. Publish them through the outbox (ADR 70), as facts of the ledger.
3. A table of identity's own, only ever inserted, written in the transaction of the change it records, and read by
   the organization's owners and admins through the API and the panel.

## Decision

Option 3. The logs may not carry an address or an identifier of a person, and keep nothing anyone can ask for later;
the outbox would take people's addresses to Kafka, to the webhooks and to their destinations, and these are not facts
of the ledger.

- **What is kept.** `identity.security_events`: sign-ins that succeeded, a registration's included, and those that
  failed; the waits a failure imposed (ADR 155); sign-outs; tokens created and revoked, those revoked with their
  creator's removal included; invitations sent, cancelled and accepted; roles changed; members removed; adjustments
  approved and rejected (ADR 95).
- **Who, when, from where.** Each row says who acted (a person, a token or the system, ADR 103), whom it concerns,
  when (its identifier, of version 7), and the client's address as the API sees it: the one the panel's web server
  passes on, believed only from the trusted proxies (ADR 155). The address is kept whole, unlike the counts of
  attempts, which only compare digests: whoever looks into a sign-in needs to know where it came from.
- **Whose.** A change inside an organization belongs to it. Sign-ins and sign-outs belong to the person: an
  organization sees those of its members. A failed sign-in of an address nobody registered belongs to no one, and no
  organization sees it.
- **What is not kept.** An attempt refused while its wait lasts costs nothing more (ADR 155), the request limits bound
  it (ADR 161) and a metric counts it: a row for each would let anyone fill the table. Neither is the address typed in
  a failed sign-in kept, nor the session a new sign-in replaces.
- **How it is kept.** A trigger refuses any update, delete or truncate, and the API's role may only insert and read
  (ADR 176). A row is written in the transaction of the change it records: a change that rolls back leaves none, and a
  write replayed under its idempotency key, which runs nothing (ADR 24), leaves none again.
- **Who reads it.** `GET /api/v1/organization/security-events`, newest first, by pages, with the permission
  `security.view`, held by owners and admins, and only by a person: a token never reads it. The panel shows it as the
  Security trail, in the organization's group.

## Consequences

- An organization's owners and admins can answer who changed its access or decided an adjustment, when, and from
  where.
- The trail holds people's addresses for as long as the database keeps it; `docs/security/data.md` says who sees
  them, and how an erasure would be handled outside the services' rights.
- A new kind of change of access needs a kind of its own, in the table's check and in the panel's names.
