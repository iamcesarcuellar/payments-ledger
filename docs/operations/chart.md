# The chart

[Español](../es/operations/chart.md)

How the product is deployed on a Kubernetes cluster, for whoever installs it.

[deploy/chart](../../deploy/chart) holds the product's Helm chart for a Kubernetes cluster: the API, the worker (as
one workload or split by its consumers), the panel and, only when asked, the simulator, with the migration of the
database as a step before them ([ADR 190](../adr/0190-the-charts-shape-and-what-it-leaves-outside.md),
[ADR 191](../adr/0191-the-migration-is-a-step-of-its-own-in-the-chart.md)). PostgreSQL and Kafka are not in it: the
chart takes where they are. Its workloads are Deployments, replaced one pod at a time; in the blue-green form, a value,
they are Argo Rollouts' Rollouts, and a new version comes up beside the one that serves
([two versions at once](#two-versions-at-once)).

The chart is checked without a cluster by `make chart` ([testing](../testing.md#static-analysis),
[ADR 193](../adr/0193-the-chart-is-checked-without-a-cluster.md)), and installed from nothing on a local cluster of one
node ([cluster](cluster.md)) at every change by `make test-cluster`, in the CI
([testing](../testing.md#the-deployment-rehearsal),
[ADR 203](../adr/0203-the-clusters-commands-and-the-deployment-rehearsal.md)). A Rollout and an AnalysisTemplate have
no schema offline: the chart's own tests assert their fields. The spread across nodes that the chart sets is put to the
test on the same machine alone, by the [chaos experiments](chaos.md), whose cluster has three.

## What an install needs

1. PostgreSQL 18 and Kafka 4 that the cluster reaches. A PostgreSQL run in a pod needs a memory-backed `/dev/shm` for
   its parallel queries, as compose gives the local one (`shm_size`).
2. The Secrets, in the release's namespace, that `secrets.*` names ([ADR 192](../adr/0192-the-charts-secrets-by-reference-and-its-example-values-local-only.md)).
   The chart creates none and takes none of their values.
3. The images, in a registry the cluster pulls from, by tag and, optionally, by digest, which pins each image beyond its
   tag (`images.*`).
4. A values file with what the schema requires. A value misspelled, of the wrong type or missing is refused when the
   chart is drawn, by its name:

```sh
helm install payments-ledger deploy/chart --namespace payments-ledger --values my-values.yaml --timeout 35m
```

The timeout covers the migration jobs, which Helm waits for (`migrations.activeDeadlineSeconds`, thirty minutes). If a
migration fails, the install or the upgrade stops there and no new service starts. `helm uninstall` leaves the last
migration jobs, their service account and their network policy, which are hooks, not objects of the release.

On the local cluster, `make cluster-up` installs it with its example values, `deploy/chart/values-local.yaml` and
`environment=local`, after creating the Secret they name, whose name ends in `-local-only` and is refused anywhere else
([cluster](cluster.md)). With `CLUSTER_OBSERVABILITY=on` it also turns telemetry on, towards the observability
container it brings up inside the cluster, whose collector it names as the peer of `networkPolicy.telemetry`.

## The values, beside compose

The services take the same settings, by the same names, as compose gives them; the chart sets each from a value. A
setting with no value of its own goes in the service's `environment` map, by compose's name (`api.environment`,
`worker.environment`, `simulator.environment`), which refuses a secret's name and a setting the chart sets itself.
The table names the variable each value passes, and what only the chart adds; [configuration](configuration.md) says
what each variable governs and its default in the services.

| Value | In compose | What it sets |
| --- | --- | --- |
| `environment` (required) | `LEDGER_ENVIRONMENT: local` | the environment the services run in: `local` only on a local cluster; `test` is refused |
| `images.registry`, `images.tag`, `images.<image>.repository`, `images.<image>.digest` | `image: payments-ledger-api` (and the others), built on the laptop | the image of each workload: `registry/repository:tag@digest`; the tag defaults to the chart's `appVersion` |
| `images.pullPolicy`, `images.pullSecrets` | — | how the cluster pulls them |
| `database.url` | `SPRING_DATASOURCE_URL`, `LEDGER_DB_URL` | the JDBC URL of the database, for the services and the migration jobs |
| `database.adminUser` | `LEDGER_DB_ADMIN_USER` | the administrator the migration jobs connect as |
| `database.authority` (optional) | — | the ConfigMap, and its key, with the authority that signs the database's certificate, mounted at `/etc/payments-ledger/database/<key>` for a URL that checks it (`?sslmode=verify-full&sslrootcert=...`) |
| `kafka.bootstrapServers` | `SPRING_KAFKA_BOOTSTRAP_SERVERS` | Kafka's brokers |
| `kafka.protocol`, `kafka.apiUser`, `kafka.workerUser` | — (in the clear) | `PLAINTEXT` by default, which sets nothing; `SASL_SSL` sets `LEDGER_KAFKA_PROTOCOL` and `LEDGER_KAFKA_USER`, over TLS with a user each for the API and the worker ([ADR 238](../adr/0238-kafka-over-tls-with-a-user-by-configuration.md)) |
| `kafka.replicationFactor` | — (the services' default, 1) | `LEDGER_EVENTS_RELAY_REPLICATIONFACTOR` and `LEDGER_EVENTS_CONSUMERS_REPLICATIONFACTOR` |
| `kafka.minInsyncReplicas` | — (the relay's default, 1) | `LEDGER_EVENTS_RELAY_MININSYNCREPLICAS` |
| `sealing.ledgerActiveKey`, `sealing.railActiveKey` | `LEDGER_SECRETS_ACTIVEKEY`, `RAIL_SECRETS_ACTIVEKEY` | the key that seals new secrets (ADR 173, 174) |
| `secrets.databaseAdminPassword` | `LEDGER_DB_ADMIN_PASSWORD` (from `LEDGER_DB_PASSWORD`) | the administrator's password, for the migration jobs only |
| `secrets.apiDatabasePassword`, `secrets.workerDatabasePassword`, `secrets.simulatorDatabasePassword` | `SPRING_DATASOURCE_PASSWORD` of each service; `LEDGER_DB_API_PASSWORD`, `LEDGER_DB_WORKER_PASSWORD`, `LEDGER_DB_SIMULATOR_PASSWORD` of the jobs | each service's role's password, which the jobs set (ADR 176) |
| `secrets.ledgerSealingKeys`, `secrets.railSealingKeys` | `LEDGER_SECRETS_KEYS`, `RAIL_SECRETS_KEYS` | the keys that seal the secrets the product reads back |
| `secrets.workerOperationsToken` | `LEDGER_WORKER_OPERATIONSTOKEN` | the token of the worker's operations (ADR 178) |
| `secrets.apiKafkaPassword`, `secrets.workerKafkaPassword` (with `SASL_SSL`) | — | the API's and the worker's `LEDGER_KAFKA_PASSWORD` |
| `secrets.railSigningSecret` (optional) | `LEDGER_RAIL_SIGNING_SECRET` of the jobs | the rail's old signing root (ADR 174) |
| `telemetry.enabled`, `telemetry.otlpEndpoint` | `TELEMETRY_EXPORT_ENABLED` (`make obs-up`), `TELEMETRY_OTLP_ENDPOINT` | with telemetry and the network policies on, `networkPolicy.telemetry.to` must name the collector's pods, the only peer the telemetry leaves towards |
| `rail.url`, `bank.url` | `LEDGER_PAYMENTS_RAIL_URL`, `LEDGER_PAYOUTS_BANK_URL` | the rail and the bank; the simulator's Service when it is deployed |
| `rail.inboundUrl` | `LEDGER_PAYMENTS_RAIL_INBOUNDURL` | where the rail reaches the ledger, the API's Service by default; its host sets the simulator's `RAIL_PARTICIPANTHOSTS` |
| `migrations.*` | the jobs `migrate` and `simulator-migrate` (256 MB each) | their resources, their attempts and their deadline |
| `api.replicas`, `api.resources` | one `api` (`mem_limit: 768m`); two in the stack under test | the API's instances and their resources |
| `api.trustedProxies` | `LEDGER_TRUSTED_PROXIES` | the proxies whose forwarded address the API trusts (ADR 155) |
| `api.secureCookies` | `LEDGER_IDENTITY_SESSION_COOKIE_SECURE: "false"` | the cookies' TLS setting (ADR 158): on by default in the chart |
| `worker.consumers` | `LEDGER_EVENTS_CONSUMERS_NAMES` | the consumers the main worker runs; all of them when empty |
| `worker.groups` | the stack under test's `stack-worker-webhooks` and `stack-worker-reconciliation` | more workers, each running the consumers it names (ADR 144) |
| `worker.replicas`, `worker.resources` | one `worker` (`mem_limit: 768m`) | the main worker's instances, and every worker's resources |
| `web.replicas`, `web.resources` | one `web` (`mem_limit: 64m`) | the panel's web servers and their resources |
| `web.resolver` | `resolver 127.0.0.11` (Docker's DNS) in `web/nginx/conf.d/upstreams.conf` | the cluster's DNS service, which the panel's web server asks for the API |
| `simulator.enabled`, `simulator.resources` | `simulator` (`mem_limit: 768m`), always on the local stack | the simulated rail and bank, for a demonstration only |
| `networkPolicy.*` | — (compose's networks) | who may talk to whom: the database's, Kafka's and the collector's peers (the collector's required with telemetry and the policies on), the panel's and the API's callers |
| `clusterDomain` | — | the cluster's domain, for the panel's full name of the API's Service |
| `versionChange.strategy` | — | `rolling` (Deployments, one pod at a time; the default) or `blueGreen` (Rollouts of Argo Rollouts, which must be installed) |
| `versionChange.blueGreen.prometheus` | — | the Prometheus the analyses ask, by its URL; required in the blue-green form |
| `versionChange.blueGreen.beforeSeconds` | — | how long the checks' test traffic runs against the new version before the switch (300) |
| `versionChange.blueGreen.after.*` | — | the analysis after the switch: every `intervalSeconds` (60) over the last `windowSeconds` (300), `count` times (10) |
| `versionChange.blueGreen.checks.*` | — | the test traffic: entries a second (`perSecond`, 2), the Secret with its token and accounts, its image and resources |

The chart sets these too, as compose does: `TZ` (UTC), and `LEDGER_WEBHOOKS_INTERNALRECEIVERS`, the simulator's Service,
only on a local cluster with the simulator (compose: `simulator,stack-tests`).

Compose's hardening (`x-hardened`) is each container's security context ([ADR 177](../adr/0177-containers-run-without-privileges-on-read-only-file-systems.md)):
`read_only` is a read-only root file system, with `/tmp` in memory (compose's `tmpfs`); `cap_drop: [ALL]` drops every
capability; `no-new-privileges` forbids escalation; `user` is the image's user, by number; and the runtime's default
system-call profile. Compose's `pids_limit` has no field in a pod: it is the kubelet's `podPidsLimit`. Compose's
`restart: "no"` has no equivalent either: a Deployment's or a Rollout's pods are restarted by the cluster.

## Two versions at once

With `versionChange.strategy: blueGreen` ([ADR 225](../adr/0225-versions-change-blue-green-not-by-percentages.md),
[ADR 226](../adr/0226-argo-rollouts-as-the-controller-of-the-changes.md)) the API, the worker, the panel and the
simulator are Rollouts with the same pods, probes, limits, security contexts and network policies as the Deployments.
A new version comes up whole beside the one that serves: the API's Service, `payments-ledger-api`, keeps the version
that serves; `payments-ledger-api-preview` reaches the new one, and no entrance does. [Versions](versions.md) says how
the new version is measured, takes the traffic and gives it back.

The disruption budgets and the spread across nodes are the same as in the rolling form. On one node the local cluster's
blue-green form runs one replica per service, which puts neither to the test; on three, two of the API and of the panel,
and [one chaos experiment](chaos.md#drain) empties a node in the middle of a change. On the local cluster the changes are
commands of their own ([versions](versions.md)).

## Rotating a secret

Change the Secret, then run an upgrade: its migration job sets the roles' passwords and seals again under the active
key. A new active key (`sealing.*`) is a value, so the services' pods are replaced with it; a Secret changed alone is
not seen by pods already running, which read it at their start: restart them after the upgrade
(`kubectl rollout restart deployment --namespace payments-ledger`).

## What stays outside

The entrance with TLS, the observability that receives the telemetry and the controller of the changes of version are
the environment's, not the chart's ([ADR 190](../adr/0190-the-charts-shape-and-what-it-leaves-outside.md)): the local
cluster's are [ADR 201](../adr/0201-an-https-entrance-of-the-environments-own.md),
[ADR 217](../adr/0217-the-observability-inside-the-local-cluster.md) and
[ADR 226](../adr/0226-argo-rollouts-as-the-controller-of-the-changes.md). The [cloud environment](cloud.md), which is
described and has never been applied, uses the same three, behind a load balancer.
