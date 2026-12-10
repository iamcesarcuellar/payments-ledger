# 291. A retry that meets the key its twin registered answers it

[Español](../es/adr/0291-a-retry-that-meets-its-twins-key-answers-it.md)

- Status: accepted; amends [ADR 40](0040-payment-keys-and-holder-documents.md)
- Date: 2026-12-10

## Context

A payment key is registered in three steps ([ADR 40](0040-payment-keys-and-holder-documents.md)): the ledger writes it
pending, with the request's `Idempotency-Key`; the rail registers it in its directory; the ledger makes it active. A retry
of the same request finds its own pending key by that `Idempotency-Key` and goes on with it, and the idempotency of the
answer is stored only once the key is active, so that a retry is never told a result that did not happen.

Two retries of one request can arrive together, before either found anything of its own. Both try to write the pending
key; the database lets one, and the other finds the key taken. The tests' random seeds found the case that remained: the
other retry's key, already active by then, answered `409 key-already-registered`, naming the very wallet that asked. The
key was registered, once, as the request wanted, and the client was told it was not.

## Considered options

1. Serialize the requests of one `Idempotency-Key` before they reach the key: a lock on the key while the rail answers.
2. Answer as a replay would: a key that is the wallet's own, active and registered under the same `Idempotency-Key`, is the
   key this request asked for.
3. Leave it, and say in the catalogue that a retry may be told the key is taken.

## Decision

Option 2. When writing the pending key fails, the key found is the wallet's own, active, and its `Idempotency-Key` is the
request's, the request answers `201` with that key, as the replay of the first one does. A key pending under another
request is still `key-registration-in-progress`; any other is still `key-already-registered`. A lock while the rail
answers would hold a database row across a call to another system, which the registration was built to avoid: nothing
of the ledger is held while the rail registers the key.

## Consequences

- Retrying a registration has one answer, however the retries meet.
- The test that found the case stays as it was; a test of its own makes the meeting happen on purpose, with the other
  retry's key held uncommitted until this one waits for it.
- The rare case where the refusal of a key and its activation race each other, with the ledger and the rail's directory
  disagreeing, is not this one: it stays a known limit, in [the roadmap](../roadmap.md#known-limits-and-what-would-lift-them).
