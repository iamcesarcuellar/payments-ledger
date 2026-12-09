# 185. A second factor, other providers and password recovery wait

[Español](../es/adr/0185-a-second-factor-other-providers-and-password-recovery-wait.md)

- Status: accepted; amended by [ADR 205](0205-a-person-changes-their-own-password.md) and
  [ADR 272](0272-a-short-front-page-that-leads-to-its-proofs.md)
- Date: 2026-12-02

## Context

A person signs in with an address and a password alone (ADR 157). Three things usually stand beside a password: a
second factor (a code from an authenticator application, a security key), signing in through another provider (an
organization's identity provider, by OpenID Connect or SAML), and recovering a forgotten password through a link sent
by e-mail.

## Considered options

1. Build them now.
2. Leave them for after this version, in the roadmap, and make the password and the sessions as strong as they can be
   alone.

## Decision

Option 2.

- **Recovery by e-mail** needs an e-mail sender, its domain and its deliverability, and an address confirmed first;
  this version sends no e-mail and confirms no address. Until then, a person who forgets their password is helped by
  whoever operates the product, outside the API.
- **Another provider** needs an identity provider to trust, its configuration per organization and the mapping of its
  people to members and roles; this version runs none, and adding one to the local stack would test only a simulation
  of it.
- **A second factor** by authenticator codes needs no outside service, but brings a whole flow: enrolling, codes for
  recovery, the session's step up, and what happens when the device is lost, which ends again at recovery.
- What protects the password alone today: long passwords that are not among the commonest, hashed with Argon2id
  (ADR 157); failed sign-ins that wait longer each time, per account and per address (ADR 155); sessions that expire and
  end on the server (ADR 158); and a trail of every sign-in, failure and wait, that owners and admins read (ADR 181).

The roadmap in the README names all three, with these reasons.

## Consequences

- A stolen password is enough to sign in as its person. The API has no change of password in this version either: the
  operator replaces the hash, and the security trail shows where each sign-in came from. Changing one's own password
  from the panel joins the roadmap with the three.
- A person who forgets their password depends on the operator.
- Adding a second factor later changes the sign-in's answers: it is a change of the API to declare.
