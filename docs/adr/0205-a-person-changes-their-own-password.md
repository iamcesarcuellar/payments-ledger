# 205. A person changes their own password

[Español](../es/adr/0205-a-person-changes-their-own-password.md)

- Status: accepted; amends [ADR 119](0119-the-menu-and-the-shared-components.md) and [ADR 185](0185-a-second-factor-other-providers-and-password-recovery-wait.md)
- Date: 2026-12-04

## Context

A person chooses a password when they register (ADR 157), and until now nobody could change it afterwards: not the
person, not an owner. A password that leaked, or one the person no longer trusts, stayed until the account was given
up. A forgotten password is a different matter, which needs a channel that proves who asks, and stays out (ADR 185).

A change of password asks for the same care as a sign-in. Whoever holds a session that is not theirs (a computer left
open) should not be able to take the account over with it, nor guess the password through it faster than through the
sign-in form; and a password that leaked is usually changed because someone else may be signed in with it.

## Considered options

1. Change it with the session alone.
2. Change it with the session and the current password, counting a wrong current password as a failed sign-in, and end
   the person's other sessions.
3. Option 2, with a message sent to the person's address, as a second proof.

## Decision

Option 2, as `PUT /api/v1/me/password`, for a person signed in (never an API token), with the CSRF token as any write
of the panel:

- The body carries `currentPassword` and `newPassword`. A wrong current password is answered `403
  current-password-incorrect`, never `401`, which would tell the panel the session ended; it is counted as a failed
  sign-in of the account and of the address (ADR 155), so that past a few each attempt waits, and during a wait the
  answer is `429` with `Retry-After`, even with the right password, as a sign-in's is.
- The new password meets the policy (ADR 157), with the same problems as at registration. It is hashed with Argon2id
  outside any transaction, as at registration.
- In one transaction the hash is replaced, every other live session of the person ends, and the security trail keeps a
  `password_changed` row (ADR 181); a wrong current password leaves a `password_change_failed` row, and the wait it
  imposed, if any, as a sign-in's failure does. The session the change was made from goes on, and the answer is `204`.
- The sample accounts of the local stack keep the password the demo publishes (ADR 160): their change is answered `403
  sample-account`, since the demo's data, its rehearsals and the panel's tests sign in with it.
- The panel has a screen for it, reached from the account menu, which asks for the new password twice, so that a typing
  mistake is caught before it locks the person out. The panel says a refusal of this kind in its own words: a `403` is
  shown as a permission the role lacks only when its problem is about permissions.
- `ledger.identity.password.changes` counts the changes by outcome: changed, failed and limited.

Option 3 needs an outgoing mail channel the product does not have, and a person who still holds their password and a
session is already proven twice. Option 1 lets a session left open take the account over.

## Consequences

- A person can replace a password they no longer trust, and ending their other sessions closes those that may have used
  it.
- Guessing a password through a stolen session is no faster than through the sign-in form, and leaves the same trail.
- The demo's sample accounts cannot change their password, by design; an account of one's own can.
- A forgotten password still has no way back (ADR 185).
