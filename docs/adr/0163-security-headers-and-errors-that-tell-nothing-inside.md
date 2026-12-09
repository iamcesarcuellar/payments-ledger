# 163. Security headers, and errors that tell nothing of the inside

[Español](../es/adr/0163-security-headers-and-errors-that-tell-nothing-inside.md)

- Status: accepted
- Date: 2026-12-02

## Context

The panel's web server sent `X-Frame-Options`, `nosniff` and a referrer policy; the API, the framework's defaults.
Neither had a content security policy, so a script that found its way into the panel could load anything and send
anything anywhere. Some errors carried the framework's own words, which name how the service looked for an address, and
the open health endpoint listed the parts of each service.

## Considered options

1. The same headers from the web server for everything behind it.
2. Each answer's headers from whoever writes it: the panel's from its web server, the API's from the API, so that the
   API keeps them however it is reached; and errors with fixed sentences.

## Decision

Option 2.

- The panel: a policy that runs only its own files (`script-src 'self'`, `style-src 'self'`, no inline code, no
  `eval`), connects only to its own origin, takes images only from itself or `data:`, has no plugins and may not be
  framed; `nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: same-origin`, a permissions policy that turns off
  camera, microphone, location, payment and the other features it never uses, and the opener and resource policies of
  the same origin. Its menus render without the style elements a modal menu inserts, and the browser check fails on
  any refusal of the policy.
- The API: a policy that runs nothing (`default-src 'none'`, not framed), `nosniff`, `DENY`, `no-referrer`, the same
  permissions policy and the resource policy of the same origin.
- Strict transport security, a year without subdomains, only on an answer to a request that arrived over TLS: as the
  server saw it, or as a trusted proxy in front says it (`X-Forwarded-Proto`). The API's length is a setting
  (`ledger.http.strict-transport.max-age`). The web server does not say its version.
- Errors: every problem carries a fixed sentence, never an exception's message, a class, SQL or a path of the server;
  an address no operation answers says only that nothing is there. An unexpected error is logged with its trace and
  answered with a sentence. The open health endpoint says only `UP` or `DOWN` and the names of its two probes,
  `liveness` and `readiness`; the parts each service is made of are for the metrics.

## Consequences

- A script injected into the panel could not load another script, nor send what it reads to another origin.
- Strict transport needs TLS in front, which a real operator adds; on the local stack's plain HTTP it is never sent.
- A body refused for its length before the security filters run carries `nosniff` itself.
