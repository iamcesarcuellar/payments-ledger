# 174. Each participant brings its own key to the rail

[Español](../es/adr/0174-each-participant-brings-its-own-key-to-the-rail.md)

- Status: accepted; amends [ADR 42](0042-signed-rail-messages.md)
- Date: 2026-12-02

## Context

Each participant's key with the rail was HMAC-SHA256 of one signing root, held by the ledger's services and by the
simulator alike (ADR 42). Whoever held the root could sign for every participant, past and future, and the root had to
stay in the configuration of every service for as long as any key was in use.

## Considered options

1. Keep the derived keys, and only move the root to a secret store.
2. The rail issues each participant's key when it enrolls, and answers it.
3. The ledger makes each organization's key, keeps it sealed (ADR 173), and gives it to the rail once, in the
   enrollment, the only call between them that no participant's key signs.

## Decision

Option 3. Before calling the rail, the ledger makes 32 random bytes for the organization and keeps them sealed in
`payments.rail_keys`, one row per organization, so that a crash between the two never loses a key the rail took. The
enrollment carries the key, in URL-safe Base64, in `signingKey`; the simulator keeps it sealed with its own key and
signs and checks that participant's messages with it. A second enrollment of the same reference with another key is
refused, so a key the rail took cannot be replaced by whoever calls the enrollment again.

The organizations enrolled before keep the key derived for them, which both sides still compute alike: the first run of
each migration job derives it once from the old root and seals it, and refuses to go on without the root rather than
lose a key. After that the root is needed by nothing, and no service receives it.

Option 2 is how a real rail would do it; in this repository the simulator is the rail, and its enrollment is an
administrative call of the local stack, so the ledger making the key keeps the simulator's answer as it was.

## Consequences

- No value in any configuration signs for more than one participant; a participant's key opens only with the side's
  own configuration key.
- A real rail would issue and rotate keys by its own procedure; the ledger's side would keep what it received in the
  same table, sealed.
- The simulator's enrollment, which only the ledger calls, asks for `signingKey`; its answer is the same as before, and
  no answer of the simulator carries a key.
