# 42. Every message between the rail and the ledger is signed with a secret shared per participant

[Español](../es/adr/0042-signed-rail-messages.md)

- Status: accepted; amended by [ADR 174](0174-each-participant-brings-its-own-key-to-the-rail.md)
- Date: 2026-11-26

## Context

The rail delivers orders and settlement notices to the ledger's participants, and the ledger sends the rail
returns, key registrations and queries. A message nobody signed, signed by someone else, or captured and played
again later must never move money. The panel's session must open nothing on these endpoints. The local stack has
no secret store, and participants are enrolled on the fly, one per organization.

## Considered options

1. Mutual TLS with a certificate per participant.
2. One bearer token for all participants.
3. HMAC-SHA256 of each message with a secret per participant, a signing instant and a short window.

## Decision

Option 3.

- **Secrets.** Each participant's secret is HMAC-SHA256 of a signing root and "participant:" plus its identifier,
  so each participant has its own and none can sign for another. Both services read the root from compose
  (`LEDGER_RAIL_SIGNING_SECRET`); its default value is for the local stack only. Elsewhere, each participant's secret
  would be issued at enrollment and kept in a secret store.
- **Requests** carry `Rail-Participant`, `Rail-Timestamp` (Unix seconds) and `Rail-Signature` (`v1=` and the URL-safe
  Base64 of the HMAC) over "rail-v1", the participant, the timestamp, the method, the path and the hexadecimal SHA-256
  of the body, one per line. **Answers** carry the same headers over "rail-v1-response", the participant, their own
  timestamp, the HTTP status, the request's signature and the SHA-256 of their body, so an answer belongs to its
  request only.
- **Refusals.** Neither side accepts a message, nor an answer, without a valid signature of the expected participant
  or signed more than 30 seconds away from its own clock: 401 rail-signature-invalid. A repetition inside the window
  is the same message and has no second effect (ADR 36). An answer that fails the check is taken as no answer.
- **Endpoints.** The ledger's rail endpoints live under `/rail/v1`, outside the panel's `/api`, in a security chain of
  their own without sessions or CSRF; the panel's web server does not forward them. The simulator's participant
  endpoints are under its own `/rail/v1`.

## Consequences

- Tampered, foreign, stale or replayed-later messages are refused before they are read.
- The two clocks must agree within the window; on one laptop they do.
- Losing the root exposes every participant's secret: it belongs in a secret store anywhere but locally.
