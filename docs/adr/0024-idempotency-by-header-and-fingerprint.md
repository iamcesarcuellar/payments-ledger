# 24. Idempotency by header and fingerprint, stored with the effect

[Español](../es/adr/0024-idempotency-by-header-and-fingerprint.md)

- Status: accepted; amended by [ADR 46](0046-idempotent-writes-that-wait-for-the-rail.md), [ADR 86](0086-replays-without-the-secret.md), [ADR 134](0134-rules-the-database-takes-over.md) and [ADR 156](0156-people-join-through-invitations.md)
- Date: 2026-11-26

## Context

Clients retry: a lost answer, a double click, a timeout. A retried write must never move money twice,
and a retry must get the same answer as the first attempt. The rule is needed by every module that
writes (identity, accounts and the ledger today; payments, payouts and fees next) without making them
depend on each other. The header is the subject of an IETF draft, draft-ietf-httpapi-idempotency-key-header,
an active Internet-Draft (revision 09, November 2026), not an RFC.

## Considered options

1. Natural keys per resource only (one wallet per holder and currency, and so on).
2. An `Idempotency-Key` header with the keys kept in a cache outside the database.
3. An `Idempotency-Key` header with the key, the request's fingerprint and the response written in the
   same database transaction as the effect, by a piece of the common module.

## Decision

Option 3, in `common` (`Idempotency`, `IdempotencyKey`), with its table `common.idempotency_keys` in a
schema of its own, created by migration V004.

- **Which writes.** Required on recording an entry and reversing one (400 `idempotency-key-required`
  without it); accepted and honoured on creating organizations, members, accounts and wallets. Actions
  that are idempotent by nature (close, reopen, rename, change a role) take none.
- **Shape.** 8 to 128 letters, digits, dots, underscores, colons or hyphens; bare or as a Structured
  Field string, as the draft defines the header. Anything else is 400 `idempotency-key-invalid`.
- **Scope.** The active organization, or the user where there is none (creating an organization).
- **Fingerprint.** SHA-256 of the caller, the method, the path and the body in canonical JSON (members
  sorted by name, no insignificant whitespace), so that spelling differences do not count and any change
  of caller, operation or content does.
- **Same transaction.** The key is claimed by inserting its row first; the response is stored before
  commit. Either the key, the response and the effect all remain, or none of them: a request that fails
  leaves nothing, and repeating it executes again. Only 2xx responses are kept (a check constraint).
- **Answers.** The same key with the same fingerprint answers the stored status, Location and JSON body,
  byte for byte, with `Idempotent-Replayed: true`, and executes nothing. Another fingerprint answers 422
  `idempotency-key-reused` and executes nothing. Two identical requests at once: the second waits on the
  key's unique index until the first ends, then replays its answer (or executes, if the first failed),
  where the draft suggests a 409; the claiming transaction is short, so waiting is the better answer.
- **Lifetime.** A key is honoured for 24 hours from its first use; after that the same key starts a new
  request. The worker deletes expired keys in batches.

## Consequences

- A retry can never record an entry twice, and never sees a 500 for arriving at the wrong moment.
- Every keyed write costs one insert and one update of the key row, and holds a connection while a
  duplicate waits.
- The first answer and its replays are the same bytes; only those three parts of a response are kept.
- Natural keys (ADR 15) still guard writes sent without a key.
