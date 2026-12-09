# 248. The observability in the cloud is the same

[Español](../es/adr/0248-the-observability-in-the-cloud-is-the-same.md)

- Status: accepted
- Date: 2026-12-06

## Context

The dashboards, the rules, the objectives and the alerts are code of this repository, for Prometheus, Tempo, Loki and
Grafana, all in one container (ADR 216) that also runs inside the local cluster (ADR 217). The changes of version ask its
Prometheus whether a new version may serve (ADR 228): without it there is no blue-green.

## Considered options

1. AWS's: CloudWatch for the logs and the metrics, its traces, its alarms. The dashboards and the rules would be written
   again, in another language, and the analyses with them.
2. AWS's managed Prometheus and Grafana: the rules would serve, the traces and the logs would not, and each is paid by
   what it receives.
3. A service of a third party, with its account.
4. The same container, inside the cluster, by the same module.

## Decision

Option 4 for what the product says. What AWS's services say of themselves (the control plane with its audit, the
database, Kafka, the network and the load balancer) goes to CloudWatch and to a bucket, encrypted, for as many days as
`log_days` says.

## Consequences

- The dashboards, the rules and the analyses are the ones the laptop proves.
- It is one pod, with its data in it: if the node goes, its history goes. While it is away no change of version is judged
  good, and the product goes on.
- Nobody is told of an alert: the notifications go to a test receiver inside the pod (ADR 214). Whoever deploys names a
  real one ([alerts](../operations/alerts.md)).
- Grafana is reached from an operator's machine, by a port-forward, as on the local cluster: nobody else can open it.
- The machines of the database and of Kafka are not on those dashboards: their figures are in CloudWatch.
