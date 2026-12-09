# 139. The CSRF token lasts as long as its session

[Español](../es/adr/0139-the-csrf-token-lasts-as-long-as-its-session.md)

- Status: accepted; amends [ADR 4](0004-panel-session-same-origin-cookie.md); amended by [ADR 159](0159-the-csrf-token-is-read-only-from-its-header.md)
- Date: 2026-11-28

## Context

Writes with the panel's session carry the CSRF token twice: in the `XSRF-TOKEN` cookie and in the `X-XSRF-TOKEN`
header, and the API compares the two (ADR 4). The API keeps no HTTP session, so every request authenticates again, and
Spring Security's own session strategy took each of them for a new sign-in: every answer cleared the token and set a
new one. The panel reads the token when it builds a write, and the browser sends the cookie it holds when the write
leaves. A write built while another request of the same session was on its way went out with a header the cookie no
longer matched, and was refused with 403; the panel asked for a new token and sent the write again.

## Considered options

1. Keep a new token in every answer, and the panel's retry.
2. Keep one token for the whole session: set when the session begins, cleared when it ends.
3. Bind the token to the session on the server.

## Decision

Option 2. The API chain's CSRF protection has no session strategy of its own; signing in sets a new token and signing
out clears it, as they already did. Option 3 needs state the API does not keep, and the double submit already rests on a
cookie that a page of another site cannot read.

## Consequences

- Requests of one session at once, from one tab or several, carry a token that matches its cookie.
- An answer no longer carries the token's two cookies. The panel still asks for a new token and sends a write again
  when it is refused for its token, which happens now only when the session changed in between.
