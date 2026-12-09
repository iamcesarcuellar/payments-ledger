# 101. API tokens: a secret kept as its SHA-256, with scopes, not an authorization standard

[Español](../es/adr/0101-api-tokens-with-a-fingerprint-and-scopes.md)

- Status: accepted; amended by [ADR 161](0161-requests-are-counted-per-credential-and-per-address.md)
- Date: 2026-11-27

## Context

Until now only a person with a session used the API. A system of an organization (its back office, a script) must use the
same API without a person's session, limited to what it needs, and the organization must be able to see and stop what it
gave out. Secrets must not sit in the database in a form that can be replayed.

## Considered options

1. An authorization standard with an authorization server, client registration, signed access tokens that expire within
   minutes and their refresh.
2. Signed self-contained tokens (the claims in the token, verified by a key), revoked through a list.
3. A bearer credential of this product's own: a random secret, kept as its SHA-256, looked up on every request, with
   scopes that are permissions of the existing table.

## Decision

Option 3. A token belongs to one organization and carries a name, its scopes and an optional expiry (at least a minute,
at most `ledger.identity.tokens.max-lifetime`, 366 days); it remembers who created it and when, and is revoked, never
deleted (the database refuses a delete and lets only the last use and the revocation change, the revocation once).

- **The secret** is `plt_` followed by 32 random bytes in URL-safe Base64 (43 characters). It is shown once, in the answer
  that creates the token; a repetition of that creation with the same Idempotency-Key answers without it (ADR 86). The
  database keeps its SHA-256 (unique) and its first 12 characters, to tell tokens apart in a list.
- **Why a fast hash suffices.** A slow, salted hash protects passwords, which people choose and which are guessed from
  dictionaries. A secret of 256 random bits cannot be guessed: a copy of the table gives SHA-256 digests whose preimages
  are as hard to find as the secrets themselves. A fast hash lets every request be resolved by one indexed lookup.
- **Authentication.** `Authorization: Bearer plt_...`. A request with that header is authenticated by the token alone;
  a session cookie that comes with it is ignored, so the request needs no CSRF token. An unknown, revoked, expired or
  malformed token, or one whose creator is no longer a member, is answered 401 `token-invalid`, the same for every reason;
  the reason is only counted (`ledger.identity.tokens.rejected`). Every 401 names the Bearer scheme in `WWW-Authenticate`.
- **Scopes and bounds.** A token acts only within its organization (the `Organization-Id` header may be left out; any
  other is a 404, as for a non-member). It may do what its scopes include and its creator's role grants now: a creator
  who loses a permission takes it from their tokens, and a member removed from the organization has their tokens revoked
  in the same transaction. Its creator gives only scopes they hold (403 `token-scope-not-held`).
- **Last use**, without writing on every request: each instance writes it at most once per `touch-interval` (a minute)
  per token, remembered in memory first, then with an update that only moves it forward.
- **Management**, under `/api/v1/organization/tokens`: create, list, see, revoke and list the scopes a token may have,
  by an owner or an admin in person (ADR 102).

## Consequences

- A system uses the one API (no second set of routes), with at most what it needs; revoking a token stops it at once.
- The database never holds a usable secret; a leaked table gives nothing to replay.
- What it costs: no expiry by default and no rotation (both are the owner's to manage); every request with a token reads
  the token and its creator's membership; a lost secret cannot be recovered, only replaced; and there is no limit on
  requests yet. It is not OAuth nor any other standard, and does not interoperate with clients built for one.
