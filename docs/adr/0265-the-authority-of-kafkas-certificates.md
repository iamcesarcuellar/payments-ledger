# 265. The authority of Kafka's certificates, by configuration

[Español](../es/adr/0265-the-authority-of-kafkas-certificates.md)

- Status: accepted; amends [ADR 238](0238-kafka-over-tls-with-a-user-by-configuration.md)
- Date: 2026-12-07

## Context

Over TLS the product's Kafka clients checked the brokers' certificates against the authorities the Java runtime trusts
(ADR 238), with no value for another. An operator such as Strimzi signs its brokers' certificates with an authority of
that cluster's own, which nothing trusts until it is told.

## Considered options

1. Trust the operator's authority in the images: each cluster's is different, and an image would be of one cluster.
2. A trust store in a file, mounted in the pods: a Secret, a volume and a mount the chart does not have.
3. The authority's certificate, in PEM, as a value: an environment variable, as every other setting.

## Decision

Option 3: `LEDGER_KAFKA_AUTHORITY`, empty by default. When it has a certificate, every Kafka client of the service trusts
that authority alone for Kafka, and no other; when empty, as before. A value that is not a certificate stops the worker at
its start; the API starts, and its relay sends nothing, and says why in its log, until the value is right. The chart does not
change shape: the variable comes through the environment's own values for the API and the worker.

## Consequences

- The product entered a Kafka with TLS and a user for the first time: the one with three brokers (ADR 262).
- A certificate is public: it is a setting, not a secret. An authority that is replaced is a change of that value, and a
  new start of the services.
- The cloud's Kafka keeps its own certificates, signed by a public authority: it needs no value here.
