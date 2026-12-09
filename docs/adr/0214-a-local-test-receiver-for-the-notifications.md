# 214. A local test receiver for the notifications

[Español](../es/adr/0214-a-local-test-receiver-for-the-notifications.md)

- Status: accepted
- Date: 2026-12-04

## Context

Alerts need somewhere to go. The real places (a paging service, a chat, e-mail) ask for an account, a key or a server,
and would send what the stack does to a third party. Nothing in this repository may need an account, cost anything or
leave the machine. Still, the path from a rule to a notification must be real and proven (ADR 213).

## Considered options

1. No Alertmanager: look at Prometheus's alerts page.
2. Alertmanager with a receiver of a third-party service.
3. Alertmanager with a receiver inside the machine that keeps every notification where Grafana shows it.

## Decision

Option 3. Prometheus sends its alerts to an Alertmanager of the stack's own (`prom/alertmanager`, pinned in
`compose.yaml`, with no privileges and a read-only root), which groups them by alert and sends each notification,
firing and resolved, as a webhook to the observability container's collector (`deploy/observability/alertmanager.yaml`:
`http://observability:8088/alerts`). The collector's webhook receiver turns each into a log record of the service
`alert-receiver`, kept in Loki: Grafana's Explore shows them, and the rehearsal reads them to prove each notification
arrived. Nothing leaves the machine.

What an operator of a real deployment would put in its place is written in `docs/operations/alerts.md`, not built: a
route by severity, `critical` to a paging channel that wakes a person and `warning` to a channel read during the day,
each with its secrets read from files, and the same grouping.

Option 1 proves nothing past Prometheus. Option 2 needs an account and sends data out.

## Consequences

- Every notification of the rehearsal can be found by its alert's name and its status in Loki.
- The receiver is a test receiver: the repository never says that an alert reached a person.
- Alertmanager keeps its silences and its state in memory only: they are lost with its container, which is a local
  tool's choice.
