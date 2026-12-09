# 159. The CSRF token is read only from its header

[Español](../es/adr/0159-the-csrf-token-is-read-only-from-its-header.md)

- Status: accepted; amends [ADR 139](0139-the-csrf-token-lasts-as-long-as-its-session.md)
- Date: 2026-12-02

## Context

ADR 139 made the CSRF token last as long as its session. Read again as an attacker would:

- A page of another site cannot read the cookie, and cannot send the `X-XSRF-TOKEN` header to the API: a header of its
  own makes the browser ask first, and the API allows no other origin. The session cookie, SameSite=Strict, does not
  travel with a request started by another site in the first place.
- A token that lasts as long as its session is worth stealing for longer. The ways to steal it are a script running in
  the panel's origin, which can do anything the person can with or without the token, and the token written where
  others read it: a URL, a log, a Referer header.
- The framework's handler also took the token from a request parameter, `_csrf`, of the query or of a form. A token in
  an address ends in the server's and the proxies' logs, the browser's history and the Referer of the next request.
- A sibling domain can plant a token cookie of its choosing (ADR 158).
- Signing in sets a new token and signing out clears it, so a token planted before sign-in does not survive it.

## Considered options

1. Keep ADR 139 as it is.
2. Keep the token's life, take it only from the `X-XSRF-TOKEN` header, and give its cookie the `__Host-` prefix over
   TLS.
3. A token per request, bound to the session on the server.

## Decision

Option 2. The double submit is enough against another site, which can neither read the cookie nor send the header; what
was left was the token travelling where it is logged, now refused, and a planted cookie, which the prefix prevents. A
token per request would bring back the conflicts ADR 139 removed and would stop nothing a script in the origin cannot
do anyway; the content security policy (ADR 163) is what keeps such a script out.

## Consequences

- A write with the token in the query or in a form, and not in the header, is refused with `403 csrf-token-invalid`.
- Requests with an API token carry no cookie and need no CSRF token, as before.
