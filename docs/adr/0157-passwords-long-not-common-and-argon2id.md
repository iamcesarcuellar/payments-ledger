# 157. Passwords: long, not among the commonest, hashed with Argon2id

[Español](../es/adr/0157-passwords-long-not-common-and-argon2id.md)

- Status: accepted
- Date: 2026-12-02

## Context

A password had 8 to 72 bytes, the most bcrypt reads, and any of them was accepted, the commonest included. Rules of
composition (an upper case letter, a digit, a symbol) make passwords harder to remember without making them much harder
to guess, and current guidance prefers length and a list of known passwords. The first version has no second factor:
the password is the whole of a person's credential.

## Considered options

1. Keep 8 to 72 bytes and bcrypt.
2. Rules of composition.
3. At least 15 characters and at most 128, no rule of composition, a list of the commonest passwords refused, and a
   memory-hard hash.

## Decision

Option 3. A password has 15 to 128 characters, of any kind. It is refused when it is one of 17,950 passwords people use
most, a list that ships with the product (`identity/common-passwords.txt`, taken from @zxcvbn-ts/language-common, MIT,
which built it from published lists); when it repeats a short or common piece; or when it is the person's address, its
first part, their name or the product's name, whatever the case. `GET /api/v1/auth/settings` gives the limits, so that
the panel can say them before a form is sent.

New hashes are Argon2id with 19 MiB of memory, 2 passes and 1 lane, the smallest of the settings commonly recommended,
from Bouncy Castle (MIT licence). At most 4 are computed at once in an instance, so that sign-ins cannot take more than
76 MiB of a container of 768 MiB. A bcrypt hash is still verified, and replaced by an Argon2id one at the person's next
successful sign-in.

## Consequences

- People who chose a short password before keep signing in with it; the policy applies to the passwords chosen from now
  on, and their hash is replaced at their next sign-in.
- `password-too-short` and `password-too-common` are new problem types; `password-too-long` says 128 characters instead
  of 72 bytes.
- A sign-in costs about as much memory and time as a bcrypt one did, and a fifth one at once waits for one of four.
