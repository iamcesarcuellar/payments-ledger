# 130. One test application: the API and the worker's jobs, with doubles at the ports

[Español](../es/adr/0130-one-test-application.md)

- Status: accepted
- Date: 2026-11-28

## Context

The tests drive the product through its HTTP API, need the worker's jobs to run when a test says so, and must decide
what the rail, the bank and Kafka answer, including the answers that are slow, lost or repeated.

## Considered options

1. Start the three services and Kafka for every run.
2. One Spring context per test run, with the API and the worker's jobs as beans, and doubles at the ports.

## Decision

Option 2. The context starts once per run, on a free port, against the test database. The worker's jobs are there but
are not scheduled: a test runs one by hand (`Jobs`). The rail, the bank and the settlement files are doubles at the
ledger's own ports, scripted by each test (settle, reject, answer late, lose the answer, answer twice); they build and
read their files with the product's own readers and writers. The rail's orders reach the API as signed messages, as the
rail sends them. Kafka is replaced by a publisher that hands each event of the outbox to the worker's own processors and
inboxes. The services' application classes, the worker's Kafka consumers and the simulator stay out.

## Consequences

- Every answer of the outside world can be produced on demand, and a test sees the whole operation through the API.
- What it does not show: the services as separate processes, real Kafka, and the simulator's own API. Those are tested
  in real containers later (ADR 123).
