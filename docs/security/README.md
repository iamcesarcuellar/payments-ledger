# Security

[Español](../es/security/README.md)

What the product does for its security and what it leaves to whoever runs it, for whoever reviews it.

- [Threat model](threat-model.md): what the product protects, from whom, through which doors, and for each boundary the
  control and what is not covered.
- [Controls and their tests](controls.md): controls, each with where it lives, its test and the decision that
  explains it.
- [People's data](data.md): what the product keeps about people, where, who sees it, how long it stays, and how a
  correction or an erasure would be handled.
- [Reporting a vulnerability](../../SECURITY.md).

Nothing in these documents is a certification or a claim of conformance with any standard. The product runs against
simulators with synthetic data; what a real operator must add is listed at the end of the threat model.

## What there is

Each with a test that fails when it is taken away, except the search of the logs and the telemetry, and the CI's checks,
which are their own tests:

- **Signing in**: growing waits after failed sign-ins; invitations; long passwords that are not common ones; a password
  changed only by whoever gives the current one, which ends their other sessions; sessions that end on the server;
  strict cookies and a CSRF header.
- **The API**: requests counted per session, token and address; bounded bodies; errors that tell nothing of the inside.
- **The browser**: a content security policy on the panel and the API.
- **Webhooks** that never point inside a network, but for the receivers that a local stack or the tests name.
- **Secrets**: the ones the product reads back kept sealed, under keys that can be rotated.
- **The database**: a role of its own for each service, which owns nothing.
- **The product's containers**: no privileges, on read-only file systems.
- **People's data**: documents and bank accounts masked in the API's answers, whole only where the work needs them (a
  merchant's withholding summary, with a permission of its own, the batch file for the bank and a key's QR code); and
  logs, and the telemetry of the stack under test, searched for the secrets, documents and accounts a test run used
  ([which ones](../testing.md#the-full-stack-under-test)).
- **A trail** of security events, for owners and admins.
- **The CI** stops on a known vulnerability of high or critical severity, a binding license, a secret in the history or
  an alert of a passive scan of the stack.

## What there is not

- A second factor, sign-in through another provider and password recovery
  ([ADR 185](../adr/0185-a-second-factor-other-providers-and-password-recovery-wait.md)).
- Row-level security in the database ([ADR 184](../adr/0184-row-level-security-is-not-in-this-version.md)).
- TLS beyond the local cluster's entrance, and beyond a database and a Kafka configured for it; the custody of the keys
  and the watch over attacks: [for whoever runs the product to add](threat-model.md#what-a-real-operator-must-add). The
  [cloud environment](../operations/cloud.md) that describes some of it for AWS was never applied.
- Signatures on images other than a version's: only the four images that a version publishes are signed and attested,
  by its release workflow on the version's tag
  ([ADR 194](../adr/0194-the-images-are-signed-and-attested-with-the-first-version.md)).

The chart's network policies are enforced on the local cluster, whose rehearsal proves them
([ADR 202](../adr/0202-the-network-policies-are-enforced-and-proven.md)).
