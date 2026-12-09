# 173. The secrets the product reads back are sealed by the application

[Español](../es/adr/0173-secrets-the-product-reads-back-are-sealed-by-the-application.md)

- Status: accepted; amends [ADR 6](0006-plain-sql-migrations.md), [ADR 81](0081-webhooks.md) and
  [ADR 160](0160-example-secrets-stop-the-start-outside-the-local-stack.md)
- Date: 2026-12-02

## Context

Some secrets are only compared: passwords, API tokens and sessions are kept as hashes, and a copy of the database gives
none of them. Others the product must read back whole, to sign with them: each webhook destination's secret, each
organization's key with the rail (ADR 174), and, in the simulator, each participant's key and each test receiver's
secret. They were kept as they are, so whoever reads the database or one of its backups could sign webhooks and rail
messages for any organization.

## Considered options

1. Keep them as they are and rely on the encryption of the storage.
2. Encrypt them in the database (pgcrypto), with a key the database receives.
3. Seal them in the application with AES-256-GCM, under a key that comes from the configuration and carries an
   identifier, so that keys can be rotated.
4. Keep them in a key service and fetch them when needed.

## Decision

Option 3, with keys of each side's configuration: the ledger's (`LEDGER_SECRETS_KEYS`, `LEDGER_SECRETS_ACTIVEKEY`),
given to the API, the worker and the ledger's migration job, and the simulator's own (`RAIL_SECRETS_KEYS`,
`RAIL_SECRETS_ACTIVEKEY`).

- **Form.** A sealed value is `v1.<key id>.<base64url of a 12-byte nonce, the ciphertext and a 128-bit tag>`. A fresh
  random nonce seals every value. The associated data names the value's place, `table.column:row`, so a value copied
  into another row or column does not open there.
- **Keys.** A setting lists keys as `id:value`, separated by commas, each 32 random bytes in Base64; the active one
  seals and every listed one opens. A wrong list stops the service before it starts, and no message names a key's
  value. Outside a local stack or the tests, the repository's example keys stop the start too (ADR 160).
- **Rotation.** Add a key, make it active, and run the migration jobs: each seals again, in one transaction, every value
  sealed under another key. Once they have, the old key may be removed from the list.
- **What was kept before** is sealed once, at the first run of the jobs, by a migration of the ledger's set and one of
  the simulator's, in the transaction of each migration; the migration after each refuses, by a check of the database,
  any value that is not sealed. A sealed value is longer than any 32-character secret, so the old rule on the length of
  a webhook's secret gives way to that check, and the application still makes every secret.
- **Hashes stay hashes.** Passwords, API tokens and sessions are not touched: they are never read back.

Encrypting in the database (option 2) would send the key to the server with every statement, where its logs and its
statistics can keep it. A key service (option 4) is the infrastructure's, with the custody of keys (ADR 175).

## Consequences

- A copy of the database, or a backup, signs nothing without the configuration's key; the services hold the key, so
  whoever reads their configuration reads it: keeping it apart, in a key service or a secret store, is the operator's.
- The ledger's key and the simulator's are different, as a real rail would never hold the ledger's key.
- The tests prove that each sealed value opens only in its place, that an altered one does not open, that a rotation
  keeps every value, and that a database as the services left it is sealed once with nothing lost.
