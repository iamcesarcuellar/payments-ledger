# 158. Over TLS, both cookies are Secure and carry the __Host- prefix

[Español](../es/adr/0158-host-prefixed-cookies-over-tls.md)

- Status: accepted; amends [ADR 4](0004-panel-session-same-origin-cookie.md)
- Date: 2026-12-02

## Context

The session cookie (`ledger_session`, path `/api`, HttpOnly, SameSite=Strict) and the CSRF cookie (`XSRF-TOKEN`, path
`/`, SameSite=Strict, readable by the panel) became Secure by a setting, which the local stack turns off because it is
plain HTTP. A page of a sibling domain can set a cookie for its parent domain, and with it plant a CSRF token of its
choosing or a session of its own; a browser refuses that for a cookie named with the `__Host-` prefix, which must be
Secure, have the path `/` and no domain.

## Considered options

1. Keep the names, and Secure by the setting.
2. With the setting on (its default), name both cookies with `__Host-`, path `/`, no domain; with it off, the plain
   names.

## Decision

Option 2. Where cookies are Secure, the session is `__Host-ledger_session` and the CSRF token `__Host-XSRF-TOKEN`, both
with the path `/`; on the local stack's plain HTTP they keep their names, and the session its path `/api`. The session
stays HttpOnly and both stay SameSite=Strict. The panel reads the CSRF token from either name. A session still ends
after 2 hours unused or 12 hours in all, signing out revokes it on the server, and the role and the membership are read
again on every request, so a change counts from the next one.

## Consequences

- Over HTTPS no sibling domain can plant or replace either cookie.
- Over HTTPS the session cookie travels with every request of the origin, not only the API's; it stays out of reach of
  scripts and of other sites.
- The local stack, being plain HTTP, has neither the prefix nor Secure: a real operator serves the panel over TLS and
  keeps the setting on.
