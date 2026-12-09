# 249. The cloud's state in a bucket of the account

[Español](../es/adr/0249-the-clouds-state-in-a-bucket-of-the-account.md)

- Status: accepted
- Date: 2026-12-06

## Context

Terraform's state says what it created, and what it would change next. On the laptop it is a file that goes with the
cluster (ADR 198). An environment in a cloud outlives the machine it was applied from, and several people may apply it,
never two at once.

## Considered options

1. A file on somebody's machine.
2. A service that keeps states: another account, with a company more.
3. A bucket of the account, S3, with a table of DynamoDB for the lock: one more resource, for what the bucket does now.
4. A bucket of the account, with the lock as a file beside the state.

## Decision

Option 4: Terraform's `s3` backend with `use_lockfile`. The code says only that the state is in a bucket; which one is in
a file that git ignores, as `examples/backend.hcl` shows. The bucket is made by hand, once, versioned, encrypted and
closed to the public: it cannot be created by the Terraform whose state it keeps.

## Consequences

- The state holds no secret (ADR 245), but it names everything: whoever reads it knows the environment.
- Versions are the way back from a state spoilt by an apply that died.
- Every check of the repository runs without a state (`terraform init -backend=false`), and none can reach one.
- Nobody has created the bucket.
