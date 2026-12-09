# 164. Secrets, digests and signatures are compared in constant time

[Español](../es/adr/0164-secrets-and-digests-are-compared-in-constant-time.md)

- Status: accepted
- Date: 2026-12-02

## Context

A comparison that stops at the first byte that differs takes longer the more of a guess is right; measured many times,
the time tells an attacker how much of a signature or a digest they have. The rail's, the bank's and the webhooks'
signatures and the idempotency fingerprints were compared with `MessageDigest.isEqual`, which does not stop early, but
the seals' digests were compared with `Arrays.equals`, which does, and nothing kept the rule.

## Considered options

1. Compare each secret carefully, by review.
2. Compare every array of bytes with `MessageDigest.isEqual`, and an architecture test that fails on any product class
   that compares arrays of bytes or characters with `Arrays.equals`, `Arrays.compare` or `Arrays.mismatch`.

## Decision

Option 2. Session cookies and API tokens are found by the SHA-256 of their secret, so the secret itself is never
compared; passwords are compared by their encoder, and CSRF tokens by the framework, both in constant time.

## Consequences

- The seals' digests are compared in constant time.
- A secret compared as text (`String.equals`) is not caught by the test: secrets are kept and compared as bytes.
