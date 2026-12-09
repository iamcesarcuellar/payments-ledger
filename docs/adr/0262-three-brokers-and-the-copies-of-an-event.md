# 262. Three brokers, and the copies of an event

[Español](../es/adr/0262-three-brokers-and-the-copies-of-an-event.md)

- Status: accepted; amends [ADR 199](0199-one-postgresql-and-one-kafka-of-the-environments-own.md)
- Date: 2026-12-07

## Context

Every local Kafka was one broker, so nothing the product says of an event Kafka confirmed had met the loss of a broker, and
no Kafka it had reached asked for TLS or a user (ADR 238, 244). A broker can be lost without losing an event only if each
event is on more than one, and if a write is not confirmed until it is.

## Considered options

1. Three brokers that are controllers too: three processes, the smallest that has both.
2. Three brokers and three controllers apart: six processes, as a managed Kafka keeps them.
3. Three copies and a write confirmed once one broker has it: faster, and a leader lost takes with it what only it had.

## Decision

Option 2, on request and off by default (`CLUSTER_NODES=3`, ADR 264), at the version the cloud offers, 4.2 (4.2.2 here): the
chaos experiments run on it (ADR 266). One broker of 4.4 stays what the other commands bring up, the load's among them.

| Setting | Value | Why |
| --- | --- | --- |
| Copies of each topic | 3 | one on each broker |
| Copies a write waits for | 2 (`min.insync.replicas`), with `acks=all` | one broker lost, and the two that are left go on taking writes; two lost, and the producers wait instead of writing what a single broker holds |
| A copy that fell behind as leader | never (`unclean.leader.election.enable` false, Kafka's own default) | it would lead without the events it lacks |
| Who may connect | TLS, and a user and password for each service, each with the rules it needs | as the cloud's Kafka |

- **Two, not one, and not three.** With one, the leader confirms alone, and its loss is the event's; with three, the loss
  of any broker stops every write.
- **The controllers apart.** A broker lost takes no vote of the quorum with it, so the experiments that take brokers away
  (ADR 266) measure the brokers.
- **Small.** 1 GiB for a broker, 384 MiB of it for its heap, and 512 MiB for a controller, with volumes that die with the
  cluster. With 768 MiB, the kernel killed a broker in the middle of an experiment: its JVM had taken about as much beside
  its heap as in it.

## Consequences

- With one broker of the three away, the product writes and reads as before; with two, its operations go on, their events
  wait in the outbox, and nothing is confirmed.
- The topics the local stacks use keep one copy: only this form asks for three.
- Six processes of Kafka, and the operator's two, may take 5.1 GiB of the machine: a run of this form is for a laptop with
  24 GB, not the CI's runner (ADR 268).
