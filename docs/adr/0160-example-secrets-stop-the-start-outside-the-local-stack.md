# 160. Outside the local stack, example secrets and sample accounts stop the start

[Español](../es/adr/0160-example-secrets-stop-the-start-outside-the-local-stack.md)

- Status: accepted; amended by [ADR 173](0173-secrets-the-product-reads-back-are-sealed-by-the-application.md) and
  [ADR 178](0178-the-workers-operations-ask-for-a-token.md)
- Date: 2026-12-02

## Context

The repository publishes the secrets of its local stack and of its tests (the database's password, the secret shared
with the simulated rail) and the demo's sample accounts, all with the password `password`, so that anyone can run it in
a minute. A deployment that kept one of them would run with a secret everyone can read, and the sign-in page offered
the sample account to every visitor.

## Considered options

1. Say in the documentation that they must be changed.
2. Mark every example so a program can tell it, and make every service refuse to start with one outside the local stack
   and the tests.

## Decision

Option 2. Every example secret ends in `-local-only`, `-test-only` or `-tests-only`. Each Java service reads
`ledger.environment` (`LEDGER_ENVIRONMENT`), which the compose stack sets to `local` and the tests to `test`. Anywhere
else, an environment that names nothing included, the service checks every setting whose name ends in `password`,
`secret` or `key`, before anything starts, and refuses to start when one holds an example, naming the settings and never
their values. The API also refuses to start there while any of the sample accounts exists. `GET /api/v1/auth/settings`
says whether the service runs as the local stack, the only place where they may exist; the panel names the sample
account, as synthetic, only there.

## Consequences

- A copy of the stack with its examples does not start as anything but the local stack.
- A new example secret must end in one of the marks; the test of the guard names the ones the repository has.
- The sample accounts keep the password `password` on the local stack, where the README offers them.
