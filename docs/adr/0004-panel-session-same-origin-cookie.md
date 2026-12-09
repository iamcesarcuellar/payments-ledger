# 4. Panel sessions: a same-origin cookie, not tokens in the browser

[Español](../es/adr/0004-panel-session-same-origin-cookie.md)

- Status: accepted; amended by [ADR 139](0139-the-csrf-token-lasts-as-long-as-its-session.md) and [ADR 158](0158-host-prefixed-cookies-over-tls.md)
- Date: 2026-11-26

## Context

The panel needs to keep a person signed in. Whatever proves the session must not be readable by
scripts (an injected script must not be able to steal it), must not be sent by other sites, and
must be revocable at once from the server.

## Considered options

1. A bearer token (for example a JWT) kept by the panel in local storage and sent in a header.
2. The servlet HTTP session, or Spring Session with its own tables.
3. An opaque random token in an HttpOnly, SameSite=Strict cookie, stored hashed in PostgreSQL,
   with the panel and the API on one origin.

## Decision

Option 3. Sign-in creates 256 random bits; the browser keeps them in the `ledger_session` cookie
(HttpOnly, SameSite=Strict, Secure outside the plain-HTTP local stack, path `/api`) and the database
keeps only their SHA-256. A session ends after two idle hours or twelve hours in total, and sign-out
revokes it. The panel's web server forwards `/api` to the API, so the cookie is first-party.
Writes also carry a CSRF token (double submit: the `XSRF-TOKEN` cookie echoed in `X-XSRF-TOKEN`).
Every credential goes through one filter with pluggable resolvers, so the scoped API tokens for
machine clients arrive as a second resolver, not as a second security setup.

## Consequences

- No token is ever exposed to scripts, and a stolen copy of the sessions table cannot be replayed.
- Revocation is immediate; the cost is one indexed query per request.
- The API keeps no server-side HTTP session: any instance can serve any request.
- Cookie authentication requires CSRF protection and a same-origin deployment; both are in place.
