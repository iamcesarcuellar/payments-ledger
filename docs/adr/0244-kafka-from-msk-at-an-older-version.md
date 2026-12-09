# 244. Kafka from MSK, at an older version

[Español](../es/adr/0244-kafka-from-msk-at-an-older-version.md)

- Status: accepted
- Date: 2026-12-06

## Context

Every fact of the ledger leaves through Kafka, whose topics never expire (ADR 78): a projection is rebuilt from them. The
product runs Kafka 4.4.0. MSK, AWS's managed Kafka, offers up to 4.2 (its list of versions, read on 2026-12-06).

## Considered options

1. Kafka 4.4 in the cluster, with the Strimzi operator: the same version, and its disks, its replicas and its changes of
   version the product's to look after.
2. MSK at 4.2, with brokers of a chosen size.
3. MSK Serverless: no brokers to choose, but it only admits AWS's own identities, which would put a library of AWS's
   inside the services (ADR 238 left it out).

## Decision

Option 2: MSK at 4.2, in KRaft mode.

- **Clients of one version, brokers of another.** Kafka is made for a newer client to talk to an older broker, and what
  the product asks of it is old: an idempotent producer, consumer groups, and topics its own services declare.
- **Only over TLS and with a user** (ADR 238): the API has one and the worker another. MSK reads their passwords from
  Secrets Manager (ADR 245).
- **Private and encrypted**: no public address, in the subnets with no way out, open to the nodes alone, its disks with
  the environment's key.
- **No event is lost with a broker**: the production size keeps three replicas of each, and a write is done when two have
  it; the small size, two and one. No replica that fell behind ever leads.

## Consequences

- Nothing here has run against a broker of 4.2: it is the first thing to try, and trying it takes no account.
- MSK documents the `.kraft` ending of a version for 3.7 only: `4.2.x.kraft` is a value, for the first deployment to
  confirm.
- Until somebody writes who may do what, either user may do everything, as on the laptop everybody may. The setting that
  would close it, `allow.everyone.if.no.acl.found=false`, comes after those rules, or nobody could write them
  ([deployment](../operations/cloud-deployment.md)).
- The topics never expire and MSK's disks do not grow by themselves: growing them is an apply.
