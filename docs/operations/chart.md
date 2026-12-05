# The chart

[deploy/chart](../../deploy/chart) holds the product's Helm chart for a Kubernetes cluster: the API, the worker (as
one Deployment or split by its consumers), the panel and, only when asked, the simulator, with the migration of the
database as a step before them ([ADR 190](../adr/0190-the-charts-shape-and-what-it-leaves-outside.md),
[ADR 191](../adr/0191-the-migration-is-a-step-of-its-own-in-the-chart.md)). PostgreSQL and Kafka are not in it: the
chart takes where they are.

The chart is validated without a cluster: `make chart` (and `make lint`) draws it with three sets of values and checks
every manifest against the schemas of Kubernetes 1.37.0, runs the chart's own tests and reviews the manifests' security
([ADR 193](../adr/0193-the-chart-is-checked-without-a-cluster.md)). It is also installed on a local cluster of one node
([cluster](cluster.md)), and `make test-cluster` rehearses that install from nothing at every change, in the CI
([ADR 203](../adr/0203-the-clusters-commands-and-the-deployment-rehearsal.md)): the migrations before the services,
every workload ready within its limits, the network policies enforced, the disruption budgets holding, the worker's
replicas sharing their consumers' partitions. The spread across nodes it sets is configuration that no cluster has put
to the test: the local cluster has one node.

## What an install needs

1. PostgreSQL 18 and Kafka 4 that the cluster reaches. A PostgreSQL run in a pod needs a memory-backed `/dev/shm` for
   its parallel queries, as compose gives the local one (`shm_size`).
2. The Secrets, in the release's namespace, that `secrets.*` names ([ADR 192](../adr/0192-the-charts-secrets-by-reference-and-its-example-values-local-only.md)).
   The chart creates none and takes none of their values.
3. The images, in a registry the cluster pulls from, by tag and, better, by digest (`images.*`).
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

| Value | In compose | What it sets |
| --- | --- | --- |
| `environment` (required) | `LEDGER_ENVIRONMENT: local` | the environment the services run in: `local` only on a local cluster; `test` is refused |
| `images.registry`, `images.tag`, `images.<image>.repository`, `images.<image>.digest` | `image: payments-ledger-api` (and the others), built on the laptop | the image of each workload: `registry/repository:tag@digest`; the tag defaults to the chart's `appVersion` |
| `images.pullPolicy`, `images.pullSecrets` | — | how the cluster pulls them |
| `database.url` | `SPRING_DATASOURCE_URL`, `LEDGER_DB_URL` | the JDBC URL of the database, for the services and the migration jobs |
| `database.adminUser` | `LEDGER_DB_ADMIN_USER` | the administrator the migration jobs connect as |
| `kafka.bootstrapServers` | `SPRING_KAFKA_BOOTSTRAP_SERVERS` | Kafka's brokers |
| `kafka.replicationFactor` | `LEDGER_EVENTS_RELAY_REPLICATIONFACTOR`, `LEDGER_EVENTS_CONSUMERS_REPLICATIONFACTOR` (1 on the local stack) | the replicas of the topics the services create |
| `kafka.minInsyncReplicas` | `LEDGER_EVENTS_RELAY_MININSYNCREPLICAS` (1) | the replicas that acknowledge each event |
| `sealing.ledgerActiveKey`, `sealing.railActiveKey` | `LEDGER_SECRETS_ACTIVEKEY`, `RAIL_SECRETS_ACTIVEKEY` | the key that seals new secrets (ADR 173, 174) |
| `secrets.databaseAdminPassword` | `LEDGER_DB_ADMIN_PASSWORD` (from `LEDGER_DB_PASSWORD`) | the administrator's password, for the migration jobs only |
| `secrets.apiDatabasePassword`, `secrets.workerDatabasePassword`, `secrets.simulatorDatabasePassword` | `SPRING_DATASOURCE_PASSWORD` of each service; `LEDGER_DB_API_PASSWORD`, `LEDGER_DB_WORKER_PASSWORD`, `LEDGER_DB_SIMULATOR_PASSWORD` of the jobs | each service's role's password, which the jobs set (ADR 176) |
| `secrets.ledgerSealingKeys`, `secrets.railSealingKeys` | `LEDGER_SECRETS_KEYS`, `RAIL_SECRETS_KEYS` | the keys that seal the secrets the product reads back |
| `secrets.workerOperationsToken` | `LEDGER_WORKER_OPERATIONSTOKEN` | the token of the worker's operations (ADR 178) |
| `secrets.railSigningSecret` (optional) | `LEDGER_RAIL_SIGNING_SECRET` of the jobs | the rail's old signing root, which the jobs need only while a database keeps participants enrolled before each had a key of its own (ADR 174) |
| `telemetry.enabled`, `telemetry.otlpEndpoint` | `TELEMETRY_EXPORT_ENABLED` (`make obs-up`), `TELEMETRY_OTLP_ENDPOINT` | whether and where the metrics, traces and logs leave by OTLP; with telemetry on, `networkPolicy.telemetry.to` must name the collector's pods, the only peer they leave towards |
| `rail.url`, `bank.url` | `LEDGER_PAYMENTS_RAIL_URL`, `LEDGER_PAYOUTS_BANK_URL` | the rail and the bank; the simulator's Service when it is deployed |
| `rail.inboundUrl` | `LEDGER_PAYMENTS_RAIL_INBOUNDURL`; the simulator's `RAIL_PARTICIPANTHOSTS` | where the rail reaches the ledger; the API's Service by default |
| `migrations.*` | the jobs `migrate` and `simulator-migrate` (256 MB each) | their resources, their attempts and their deadline |
| `api.replicas`, `api.resources` | one `api` (`mem_limit: 768m`); two in the stack under test | the API's instances and their resources |
| `api.trustedProxies` | `LEDGER_TRUSTED_PROXIES` | the proxies whose forwarded address the API trusts (ADR 161) |
| `api.secureCookies` | `LEDGER_IDENTITY_SESSION_COOKIE_SECURE: "false"` | the cookies' TLS setting (ADR 158): on by default in the chart |
| `worker.consumers` | `LEDGER_EVENTS_CONSUMERS_NAMES` | the consumers the main worker runs; all of them when empty |
| `worker.groups` | the stack under test's `stack-worker-webhooks` and `stack-worker-reconciliation` | more workers, each running the consumers it names (ADR 144) |
| `worker.replicas`, `worker.resources` | one `worker` (`mem_limit: 768m`) | the workers' instances and their resources |
| `web.replicas`, `web.resources` | one `web` (`mem_limit: 64m`) | the panel's web servers and their resources |
| `web.resolver` | `resolver 127.0.0.11` (Docker's DNS) in `web/nginx/conf.d/upstreams.conf` | the cluster's DNS service, which the panel's web server asks for the API |
| `simulator.enabled`, `simulator.resources` | `simulator` (`mem_limit: 768m`), always on the local stack | the simulated rail and bank, for a demonstration only |
| `networkPolicy.*` | — (compose's networks) | who may talk to whom: the database's, Kafka's and the collector's peers (the collector's required with telemetry on), the panel's and the API's callers |
| `clusterDomain` | — | the cluster's domain, for the panel's full name of the API's Service |

The chart sets these too, as compose does: `TZ` (UTC), and `LEDGER_WEBHOOKS_INTERNALRECEIVERS`, the simulator's Service,
only on a local cluster with the simulator (compose: `simulator,stack-tests`).

Compose's hardening (`x-hardened`) is each container's security context ([ADR 177](../adr/0177-containers-run-without-privileges-on-read-only-file-systems.md)):
`read_only` is a read-only root file system, with `/tmp` in memory (compose's `tmpfs`); `cap_drop: [ALL]` drops every
capability; `no-new-privileges` forbids escalation; `user` is the image's user, by number; and the runtime's default
system-call profile. Compose's `pids_limit` has no field in a pod: it is the kubelet's `podPidsLimit`. Compose's
`restart: "no"` has no equivalent either: a Deployment's pods are restarted by the cluster.

## Rotating a secret

Change the Secret, then run an upgrade: its migration job sets the roles' passwords and seals again under the active
key. A new active key (`sealing.*`) is a value, so the services' pods are replaced with it; a Secret changed alone is
not seen by pods already running, which read it at their start: restart them after the upgrade
(`kubectl rollout restart deployment --namespace payments-ledger`).

## What comes later

The chart leaves room for metrics and traces in a cluster, and for two versions at once with a switch of traffic,
without building them; [ADR 190](../adr/0190-the-charts-shape-and-what-it-leaves-outside.md) says where each one hooks
in. The entrance with TLS is the environment's, not the chart's: the local cluster's is
[ADR 201](../adr/0201-an-https-entrance-of-the-environments-own.md).
