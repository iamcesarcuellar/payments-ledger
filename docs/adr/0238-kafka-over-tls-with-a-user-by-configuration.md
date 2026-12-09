# 238. Kafka over TLS with a user, by configuration

[Español](../es/adr/0238-kafka-over-tls-with-a-user-by-configuration.md)

- Status: accepted; amends [ADR 190](0190-the-charts-shape-and-what-it-leaves-outside.md); amended by [ADR 265](0265-the-authority-of-kafkas-certificates.md)
- Date: 2026-12-06

## Context

The API's relay and the worker's consumers took where Kafka is and nothing else: every client connected in the clear and
with no user, as the local stacks' broker listens on a network of its own. A managed Kafka encrypts what its clients
send by default and asks them who they are, so the product could not have reached one as it should be reached.

## Considered options

1. Leave it: a managed Kafka would have to be opened in the clear.
2. TLS alone, with the network as the only lock.
3. TLS with a user and a password for each service (SASL with SCRAM-SHA-512).
4. The cloud's own identities as Kafka's users, through a library of the cloud's inside the services.
5. Any setting of Kafka's clients, passed through from the environment.

## Decision

Option 3, switched on by configuration: `LEDGER_KAFKA_PROTOCOL` (`PLAINTEXT`, the default, or `SASL_SSL`),
`LEDGER_KAFKA_USER` and `LEDGER_KAFKA_PASSWORD`. Every client of the product takes them: the relay's producer and the
client that declares its topics, the consumers, the producer that forwards to the retry topics, the lag's and the
health check's. `SASL_SSL` without its user or password stops the service at its start. The chart sets them from
`kafka.protocol` and one Secret for each of the two services; by default it draws what it drew before.

## Consequences

- Nothing changes on the local stacks, in the tests or on the local cluster.
- The brokers' certificates are checked against the authorities the Java runtime trusts. A Kafka whose certificates an
  authority of one's own signs would need that authority too, and there is no value for it yet.
- No broker that asks for TLS and a user has been tried: the tests show that Kafka's own clients start with these
  settings, not that they connect.
- A library of a cloud's inside the services was left out (option 4): the product would depend on one cloud, and no
  password would leave its Secret anyway.
