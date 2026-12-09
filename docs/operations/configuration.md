# Configuration

[Español](../es/operations/configuration.md)

The environment variables that the product's services read, those that the code names and those that a deployment of
the repository gives: what each governs, its default, who reads it and who sets it. For whoever runs the services
outside the local stack, and for whoever changes what they read.

The table comes from the code: `make reference` writes it from the services' settings files
(`backend/services/*/src/main/resources/application.yaml` and `backend/common/src/main/resources/ledger-defaults.yaml`),
from the code that reads the environment itself, from `compose.yaml` and the rehearsal of the alerts' settings, from the
chart and from the images. `make lint` fails when the code and the table differ
([ADR 278](../adr/0278-lists-that-come-from-the-code.md)). Only the last column is written by hand.

- **Read by**: the services whose settings or code name the variable. `ledger migrations` and `rail migrations` are the
  two migration jobs, which run once before the services, from the API's and the simulator's images
  ([ADR 176](../adr/0176-each-service-connects-with-a-role-of-its-own.md)). The panel's web server reads no variable.
- **Setting**: the setting the variable gives. Spring binds a variable to the setting of the same name, its dots made
  underscores and its dashes dropped, so any setting of the settings files can be given that way; this table holds the
  variables that the code names and those that a deployment of the repository gives. `read as it is`: the code reads the
  variable itself, with no setting between.
- **Default**: what a reader takes when the variable is not given. `none: required`: the settings name it with no
  default, and whatever reads it fails without it. A secret's value is never written here, nor anywhere in the documents.
- **Set by**: `local stack`, the services of `compose.yaml` with no profile (`make up`); `stack under test`, those of its
  `stack` profile (`make test-stack`); `chart`, the Helm chart ([its values](chart.md)); `local cluster`, what the chart's
  values for [the local cluster](cluster.md) add; `image`, the image's Dockerfile; `container runtime`, Docker or
  Kubernetes; `rehearsal of the alerts`, what `make test-alerts` adds to the stack under test's Java services
  ([rehearsal.env](../../deploy/observability/rehearsal.env), [the rehearsal](alerts.md)). The secrets that compose and
  the chart's local values give are examples of the repository; a service refuses to start with one wherever
  `LEDGER_ENVIRONMENT` is neither `local` nor `test`
  ([ADR 160](../adr/0160-example-secrets-stop-the-start-outside-the-local-stack.md)).

<!-- list: configuration -->
| Variable | Read by | Setting | Default | Set by | What it governs |
| --- | --- | --- | --- | --- | --- |
| `HOSTNAME` | ledger-api, ledger-worker, rail-simulator | `management.opentelemetry.resource-attributes.[service.instance.id]` | a random UUID | container runtime | The instance's name in the telemetry: the container's host name on compose, the pod's name on Kubernetes, so that two replicas never write the same series (ADR 207). |
| `LEDGER_DB_ADMIN_PASSWORD` (secret) | ledger migrations, rail migrations | read as it is | none: required | chart, local stack, stack under test | The password of the database's administrator, which only the migration jobs hold. |
| `LEDGER_DB_ADMIN_USER` | ledger migrations, rail migrations | read as it is | none: required | chart, local stack, stack under test | The database's administrator, which the migration jobs log in as; it need not be a superuser (ADR 239). |
| `LEDGER_DB_API_PASSWORD` (secret) | ledger migrations | read as it is | none: required | chart, local stack, stack under test | The password that the ledger's migration job gives the API's database role. |
| `LEDGER_DB_SIMULATOR_PASSWORD` (secret) | rail migrations | read as it is | none: required | chart, local stack, stack under test | The password that the rail's migration job gives the simulator's database role. |
| `LEDGER_DB_URL` | ledger migrations, rail migrations | read as it is | none: required | chart, local stack, stack under test | The database's JDBC URL, for the migration jobs. |
| `LEDGER_DB_WORKER_PASSWORD` (secret) | ledger migrations | read as it is | none: required | chart, local stack, stack under test | The password that the ledger's migration job gives the worker's database role. |
| `LEDGER_ENVIRONMENT` | ledger-api, ledger-worker, rail-simulator, ledger migrations, rail migrations | `ledger.environment` | none for ledger migrations, rail migrations; `unnamed` for ledger-api, ledger-worker, rail-simulator | chart, local stack, stack under test | Where the process runs: `local` on the local stacks, `test` in the tests; anything else, or nothing, is a real environment, where the repository's example secrets are refused (ADR 160). The telemetry names the deployment with it. |
| `LEDGER_EVENTS_CONSUMERS_NAMES` | ledger-worker | `ledger.events.consumers.names` | (empty) | chart, stack under test | The consumers this worker runs, by name, separated by commas; every one when empty (ADR 144). |
| `LEDGER_EVENTS_CONSUMERS_REPLICATIONFACTOR` | ledger-worker | `ledger.events.consumers.replication-factor` | `1` | chart | The replicas of the retry and failed topics that the worker declares. |
| `LEDGER_EVENTS_CONSUMERS_RETRYDELAYS` | ledger-worker | `ledger.events.consumers.retry-delays` | `PT5S,PT20S,PT1M` | stack under test | The wait of each retry topic, in order: an event that fails goes to the first, then to the next, and to the failed topic after the last (ADR 77). |
| `LEDGER_EVENTS_DRILLS` | ledger-worker | `ledger.events.consumers.drills` | `false` | local cluster, local stack, stack under test | Whether the drill faults may be switched on (`make drill-on`). |
| `LEDGER_EVENTS_RELAY_HOLDLIMIT` | ledger-api | `ledger.events.relay.hold-limit` | `60s` | stack under test | The longest that a relay round's transaction may sit idle before PostgreSQL ends it: a safety net. |
| `LEDGER_EVENTS_RELAY_MININSYNCREPLICAS` | ledger-api | `ledger.events.relay.min-insync-replicas` | `1` | chart | The replicas that must have an event before Kafka confirms it to the relay. |
| `LEDGER_EVENTS_RELAY_REPLICATIONFACTOR` | ledger-api | `ledger.events.relay.replication-factor` | `1` | chart | The replicas of each topic that the relay declares. |
| `LEDGER_HEALTH_JOBS_ATTENTIONAGE` | ledger-api | `ledger.health.jobs.attention-age` | `PT2M` | rehearsal of the alerts | How old a background job's oldest pending work, or its last success, may be before the system's health says the job asks for attention (ADR 116). |
| `LEDGER_HEALTH_JOBS_BADAGE` | ledger-api | `ledger.health.jobs.bad-age` | `PT10M` | rehearsal of the alerts | How old a background job's oldest pending work, or an enabled job's last success, may be before the system's health says the job is bad. |
| `LEDGER_HEALTH_METRICS_INTERVAL` | ledger-api | `ledger.health.metrics.interval` | `PT15S` | rehearsal of the alerts | How often the API takes the health's states into the gauge `ledger.health.state`, only while telemetry is exported (ADR 218). |
| `LEDGER_HEALTH_OUTBOX_ATTENTIONAGE` | ledger-api | `ledger.health.outbox.attention-age` | `PT30S` | rehearsal of the alerts | How long the oldest event may wait in the outbox before the system's health says the outbox asks for attention. |
| `LEDGER_HEALTH_OUTBOX_BADAGE` | ledger-api | `ledger.health.outbox.bad-age` | `PT2M` | rehearsal of the alerts | How long the oldest event may wait in the outbox before the system's health says the outbox is bad. |
| `LEDGER_HEALTH_STALEAFTER` | ledger-api | `ledger.health.stale-after` | `PT1M` | rehearsal of the alerts | How old a measurement of a consumer or of a job may be before the system's health shows it as old, and that part as bad. |
| `LEDGER_IDENTITY_RATELIMITS_ORIGINCAPACITY` | ledger-api | `ledger.identity.rate-limits.origin-capacity` | `60` | stack under test | The requests without a credential that one address may make at once (ADR 161). |
| `LEDGER_IDENTITY_RATELIMITS_ORIGINPERSECOND` | ledger-api | `ledger.identity.rate-limits.origin-per-second` | `1` | stack under test | The requests without a credential that an address regains every second. |
| `LEDGER_IDENTITY_RATELIMITS_SESSIONCAPACITY` | ledger-api | `ledger.identity.rate-limits.session-capacity` | `300` | stack under test | The requests that one panel session may make at once. |
| `LEDGER_IDENTITY_RATELIMITS_SESSIONPERSECOND` | ledger-api | `ledger.identity.rate-limits.session-per-second` | `20` | stack under test | The requests that a panel session regains every second. |
| `LEDGER_IDENTITY_RATELIMITS_TOKENCAPACITY` | ledger-api | `ledger.identity.rate-limits.token-capacity` | `300` | stack under test | The requests that one API token may make at once. |
| `LEDGER_IDENTITY_RATELIMITS_TOKENPERSECOND` | ledger-api | `ledger.identity.rate-limits.token-per-second` | `20` | stack under test | The requests that an API token regains every second. |
| `LEDGER_IDENTITY_REGISTRATION_ORIGINFREEATTEMPTS` | ledger-api | `ledger.identity.registration.origin-free-attempts` | `10` | stack under test | The attempts to register from one address, whatever their outcome, that cost no wait (ADR 156). |
| `LEDGER_IDENTITY_SESSION_COOKIE_SECURE` | ledger-api | `ledger.identity.session.cookie.secure` | `true` | chart, local stack, stack under test | Whether the session's cookies travel over TLS only (ADR 158); the local stack, on plain HTTP, turns it off. |
| `LEDGER_IDENTITY_SIGNIN_ORIGINFREEFAILURES` | ledger-api | `ledger.identity.sign-in.origin-free-failures` | `20` | stack under test | The failed sign-ins from one address that cost no wait (ADR 155). |
| `LEDGER_INVARIANTS_LEASE` | ledger-api, ledger-worker | `ledger.invariants.lease` | `PT5M` | stack under test | How long an evaluation of an organization's invariants keeps its claim. An instance that stops releases its claims (ADR 229); only one that dies leaves the organization claimed until then. |
| `LEDGER_KAFKA_AUTHORITY` | ledger-api, ledger-worker | `ledger.events.relay.security.authority`, `ledger.events.consumers.security.authority` | (empty) | — | The certificate of the brokers' authority, in PEM, when the Java runtime does not trust it (ADR 265). |
| `LEDGER_KAFKA_PASSWORD` (secret) | ledger-api, ledger-worker | `ledger.events.relay.security.password`, `ledger.events.consumers.security.password` | (a secret: never shown) | chart | The password that the services give Kafka with `SASL_SSL` (ADR 238). |
| `LEDGER_KAFKA_PROTOCOL` | ledger-api, ledger-worker | `ledger.events.relay.security.protocol`, `ledger.events.consumers.security.protocol` | `PLAINTEXT` | chart | How the services reach Kafka: `PLAINTEXT`, or `SASL_SSL` with a user and a password (ADR 238). |
| `LEDGER_KAFKA_USER` | ledger-api, ledger-worker | `ledger.events.relay.security.user`, `ledger.events.consumers.security.user` | (empty) | chart | The user that the services give Kafka with `SASL_SSL`. |
| `LEDGER_PAYMENTS_RAIL_INBOUNDURL` | ledger-api, ledger-worker | `ledger.payments.rail.inbound-url` | `http://localhost:8700/rail/v1` | chart, local stack, stack under test | Where the rail delivers the messages for the ledger's participants: the API's rail endpoints. |
| `LEDGER_PAYMENTS_RAIL_URL` | ledger-api, ledger-worker | `ledger.payments.rail.url` | `http://localhost:8702` | chart, local stack, stack under test | The rail's base address, as the ledger's services reach it. |
| `LEDGER_PAYOUTS_BANK_DIRECTORYTTL` | ledger-api | `ledger.payouts.bank.directory-ttl` | `10m` | stack under test | How long the bank's directory of destination banks is kept before it is asked for again. |
| `LEDGER_PAYOUTS_BANK_URL` | ledger-api, ledger-worker | `ledger.payouts.bank.url` | `http://localhost:8702` | chart, local stack, stack under test | The bank's base address, as the ledger's services reach it. |
| `LEDGER_RAIL_SIGNING_SECRET` (secret) | ledger migrations, rail migrations | read as it is | none | chart, local stack, stack under test | The rail's old signing root, which the migration jobs need only while a database keeps participants enrolled before each had a key of its own (ADR 174). |
| `LEDGER_REVISION` | ledger-api, ledger-worker, rail-simulator | `logging.structured.ecs.service.version`, `management.opentelemetry.resource-attributes.[service.version]` | `unknown` | image | The commit that the image was built from: the version that the logs and the telemetry name (ADR 232). |
| `LEDGER_SECRETS_ACTIVEKEY` | ledger-api, ledger-worker, ledger migrations | `ledger.secrets.active-key` | none: required | chart, local stack, stack under test | Which of the ledger's keys seals new secrets (ADR 173). |
| `LEDGER_SECRETS_KEYS` (secret) | ledger-api, ledger-worker, ledger migrations | `ledger.secrets.keys` | none: required | chart, local stack, stack under test | The ledger's keys, `id:value` separated by commas, that seal the secrets it reads back whole, the webhook secrets and the rail keys: the active one seals, every one opens (ADR 173). |
| `LEDGER_TRUSTED_PROXIES` | ledger-api | `server.tomcat.remoteip.internal-proxies` | (empty) | chart, local stack, stack under test | The proxies whose forwarded address the API trusts (ADR 155). |
| `LEDGER_WEBHOOKS_INTERNALRECEIVERS` | ledger-api, ledger-worker, rail-simulator | `ledger.webhooks.internal-receivers` | (empty) | chart, local stack, stack under test | The hosts inside the network that webhook destinations may name: only the local stack, the stack under test, the tests and the local cluster with its simulator name any, the simulator's test receiver (ADR 170). |
| `LEDGER_WORKER_OPERATIONSTOKEN` (secret) | ledger-worker | `ledger.worker.operations-token` | none: required | chart, local stack, stack under test | The token that every operation of the worker's management endpoint asks for, but its health (ADR 178). |
| `RAIL_PARTICIPANTHOSTS` | rail-simulator | `rail.participant-hosts` | `api` | chart | The hosts that the simulated rail delivers to: a participant's delivery address names one of them (ADR 170). |
| `RAIL_SECRETS_ACTIVEKEY` | rail-simulator, rail migrations | `rail.secrets.active-key` | none: required | chart, local stack, stack under test | Which of the simulator's keys seals new secrets (ADR 173). |
| `RAIL_SECRETS_KEYS` (secret) | rail-simulator, rail migrations | `rail.secrets.keys` | none: required | chart, local stack, stack under test | The simulator's keys, `id:value` separated by commas, that seal its participants' keys and its receivers' secrets (ADR 173). |
| `RAIL_TRANSFERTIMEOUT` | rail-simulator | `rail.transfer-timeout` | `PT20S` | stack under test | How long a whole transfer may take on the simulated rail: from 1 to 20 seconds. |
| `RAIL_WEBHOOKRECEIVERSURL` | rail-simulator | `rail.webhook-receivers-url` | `http://simulator:8080/webhooks` | chart | The base address of the simulator's test webhook receivers, which the addresses it gives for them start with. |
| `SPRING_DATASOURCE_PASSWORD` (secret) | ledger-api, ledger-worker, rail-simulator | `spring.datasource.password` | none | chart, local stack, stack under test | The password of the service's own database role. |
| `SPRING_DATASOURCE_URL` | ledger-api, ledger-worker, rail-simulator | `spring.datasource.url` | `jdbc:postgresql://localhost:5432/ledger` | chart, local stack, stack under test | The database's JDBC URL. |
| `SPRING_DATASOURCE_USERNAME` | ledger-api, ledger-worker, rail-simulator | `spring.datasource.username` | none | chart, local stack, stack under test | The service's own database role, which owns nothing (ADR 176). |
| `SPRING_KAFKA_BOOTSTRAP_SERVERS` | ledger-api, ledger-worker | `ledger.events.relay.bootstrap-servers`, `spring.kafka.bootstrap-servers` | `localhost:9092` | chart, local stack, stack under test | Kafka's brokers. |
| `TELEMETRY_EXPORT_ENABLED` | ledger-api, ledger-worker, rail-simulator | `ledger.telemetry.export-enabled` | `false` | chart, local stack, stack under test | Whether the metrics, traces and logs leave by OTLP. Off by default: on compose, on while the observability container runs (`make obs-up`); in the chart, with `telemetry.enabled`. |
| `TELEMETRY_METRICS_STEP` | ledger-api, ledger-worker, rail-simulator | `management.otlp.metrics.export.step` | `15s` | rehearsal of the alerts | How often the metrics are pushed to the collector. |
| `TELEMETRY_OTLP_ENDPOINT` | ledger-api, ledger-worker, rail-simulator | `ledger.telemetry.otlp-endpoint` | `http://localhost:4318` | chart, local stack, stack under test | The collector's OTLP address. |
| `TZ` | ledger-api, ledger-worker, rail-simulator, ledger migrations, rail migrations | — | none | chart, local stack, stack under test | The process's time zone: UTC wherever the repository runs it. |
<!-- /list -->
