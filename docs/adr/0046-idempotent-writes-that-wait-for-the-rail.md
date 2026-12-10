# 46. Idempotent writes that wait for the rail store their answer after the rail's answer

[Español](../es/adr/0046-idempotent-writes-that-wait-for-the-rail.md)

- Status: accepted; amends [ADR 24](0024-idempotency-by-header-and-fingerprint.md)
- Date: 2026-11-26

## Context

ADR 24 keeps the key, the effect and the answer of a write in one transaction. Registering a key and returning a
payment cannot: their effect needs the rail's answer, and no transaction may stay open while the rail is asked. Yet
both require an Idempotency-Key, a retry must never ask the rail again for an operation that is done, and its answer
must be the first one, byte for byte.

## Considered options

1. Answer 202 at once with a pending resource, and let the client poll.
2. Claim the key in a first transaction and store the answer in a later one.
3. Look up a stored answer first; then prepare the effect in a transaction of its own, ask the rail with none open,
   and store the answer under the key, with ADR 24's piece, in the transaction that completes the effect.

## Decision

Option 3. `Idempotency.replay` returns the stored answer of an earlier request with the same key and fingerprint
(422 idempotency-key-reused with another fingerprint), without claiming the key. When there is none, the operation
prepares its effect in a transaction of its own that a retry recognizes (the pending key or return carries the
request's key), asks the rail, and calls `Idempotency.execute` to complete the effect and store the answer together.
Two identical requests at once meet on the key's unique index in that last step, as in ADR 24. Failures are never
stored: a refused key is refused in a transaction of its own and answered with its problem.

## Consequences

- The answer is the outcome the rail gave (a key active, a return completed, rejected or still pending), and a
  retry repeats it without calling the rail.
- Between the prepare step and the answer, the operation is visible as pending; the worker settles it if the
  request dies there (ADR 38, 40).
- Writes that complete inside one transaction keep using `execute` alone.
