# 190. The chart's shape, and what it leaves outside

[Español](../es/adr/0190-the-charts-shape-and-what-it-leaves-outside.md)

- Status: accepted; amends [ADR 47](0047-panel-and-simulator.md); amended by [ADR 225](0225-versions-change-blue-green-not-by-percentages.md) and [ADR 238](0238-kafka-over-tls-with-a-user-by-configuration.md)
- Date: 2026-12-03

## Context

The product runs on a laptop with compose (ADR 1, 10). To run it in a Kubernetes cluster it needs its manifests: the
same services, with the same roles, secrets and limits that compose gives them (ADR 176, 173, 174, 177, 178), the
migrations as a step before them (ADR 191), and nothing that the cluster or its operator owns. The chart is written and
validated without a cluster (ADR 193); a local cluster comes later.

## Considered options

1. Plain manifests, with an overlay per environment (Kustomize).
2. A Helm chart of the product, with its values checked by a schema.
3. A chart that also brings PostgreSQL and Kafka, as dependencies from other charts.

## Decision

Option 2: one chart, `deploy/chart`. Helm's hooks carry the migrations as a step of their own, the values have a schema
that refuses a wrong one by name, and one chart serves a local cluster and any other, told apart by a required value.

- **What it deploys.** The API (a Deployment, its Service on 8080 and a disruption budget); the worker, as one
  Deployment, or one per group of consumers (`worker.groups`, each with its disruption budget), as compose's stack
  under test splits them (ADR 144); the panel's web server (a Deployment, its Service, a disruption budget, and a
  ConfigMap with its two files of `conf.d`, which name the API's Service by its full name and the cluster's DNS
  service); and, only with `simulator.enabled`, the simulated rail and bank, one instance, annotated as a
  demonstration with synthetic data that connects to no real rail or bank. Each with its service account, its network
  policies, and the migration jobs before them (ADR 191).
- **What it leaves outside.** PostgreSQL and Kafka: the chart takes where they are (`database.url`, `kafka.*`). A
  PostgreSQL in a pod needs a memory-backed `/dev/shm` for its parallel queries, as compose gives the local one. No
  Secret (ADR 192), no Ingress or TLS, no autoscaler, no collector of telemetry, and no other chart.
- **Probes.** The Java services: a start probe on their liveness, given two minutes as compose gives them; a liveness
  probe that asks nothing of their dependencies, so that a database that is away never restarts them; and a readiness
  probe that asks the database (and Kafka, for the worker), which takes a pod out of its Service while they are away.
  The panel's web server: its own health (`/healthz`) for all three; its readiness does not follow the API's, since it
  serves the panel's files from its image and asks the API at each request, where the API's own readiness already
  decides which API pod answers.
- **Stop.** A Java pod leaves its Service's endpoints, ten seconds later gets its stop signal, and Spring Boot's
  graceful phase has thirty seconds to finish what is running; its grace period is fifty. The images have no shell
  (ADR 188): the ten seconds are the kubelet's own `sleep` action, which is why the chart asks for Kubernetes 1.34 or
  later. The panel's web server waits five seconds and stops on `SIGQUIT`.
- **Resources and security.** Every container has its requests and limits (the memory request equal to its limit, as
  compose sets it) and compose's security context (ADR 177): its image's user, a read-only root with a memory-backed
  `/tmp` of a bounded size, no capability, no escalation of privileges, and the runtime's default system-call profile.
  Compose's limit of processes per container (`pids_limit`) has no field in a pod: it is the kubelet's `podPidsLimit`.
- **More than one replica.** Two replicas of the API and of the panel by default, spread across the nodes as far as
  there are nodes, and a disruption budget of one unavailable pod for each workload. Several API instances relay the
  same outbox (ADR 74) and several workers of one group share a consumer group (ADR 144), as compose's stack under test
  runs them; in a cluster this is configuration that no cluster has put to the test yet.
- **Network.** Every pod of the release refuses all traffic, in and out, but what its policies open: the panel takes
  traffic from `networkPolicy.webFrom` only; the API from the panel, the simulator and `networkPolicy.apiFrom`; the
  worker from nobody; the simulator from the API, the worker and the panel. Out: the DNS service; the database, Kafka
  and the telemetry's collector where `networkPolicy` names them; the rail (the simulator, or the peers named); and,
  for the worker's webhooks, public addresses only, on the ports named (ADR 170 refuses the rest inside the product).
  No service account mounts the cluster's credentials: no pod asks the cluster's API for anything.
- **Values.** Their names follow compose's: the settings that compose names by environment variable are the ones the
  chart sets from its values, and a service's `environment` map takes any other by compose's name, refusing one that
  ends like a secret's name or one the chart sets itself. `docs/operations/chart.md` puts them side by side. Each image
  is named by its tag and, optionally, its digest (`images.<image>.digest`), which then decides what runs.

What it leaves ready, without building it:

- **An entrance with TLS.** An Ingress or a Gateway in front of the panel's Service. The proxy the API trusts for the
  client's address is a value (`api.trustedProxies`, ADR 161), as the cookies' TLS setting is (`api.secureCookies`, on
  by default, ADR 158); the panel's web server would take the client's address from the entrance as it forwards it to
  the API.
- **Metrics and traces.** They leave by OTLP, as on the local stack: `telemetry.enabled` and `telemetry.otlpEndpoint`,
  with the collector's address in `networkPolicy.telemetry`.
- **Two versions at once, with a switch of traffic.** Two releases of the chart side by side, each with its own
  Services, and the switch in the entrance's route; the migrations of the newer version have to leave a database that
  the older one still runs on.

## Consequences

- The chart says only what is validated without a cluster (ADR 193); installing it on a cluster is still to come.
- A cluster whose network plugin does not enforce network policies runs the pods with no such boundary; nothing in
  the chart can tell.
- The operator brings PostgreSQL, Kafka, the Secrets, the entrance and the telemetry's collector.
