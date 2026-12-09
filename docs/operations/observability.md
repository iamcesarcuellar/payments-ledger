# Observability

The services always log as JSON to their containers' output and always carry the trace context. Metrics, traces and
log records leave them only while the observability profile is on: then they go over OTLP to one container,
`grafana/otel-lgtm`, which holds an OpenTelemetry collector, Prometheus, Tempo, Loki and Grafana, with an Alertmanager
beside it (ADR 216). With the profile off, the services export nothing and spend nothing on it (ADR 210), and the panel
works the same: its System health screen reads the database, never a metric (ADR 218).

The container runs this repository's objectives ([objectives](objectives.md)), alerts ([alerts](alerts.md)), each
naming its runbook ([runbooks](runbooks)), and six dashboards; the settings of the collector, Prometheus, Tempo and Loki
and Grafana's provisioning are in `deploy/observability`, and Prometheus's retention, the rest of Grafana's settings and
Pyroscope's two switches in `compose.yaml`. The signals themselves are listed in [signals](signals.md).

## Turn it on and off

```sh
make up        # the stack, with no observability
make obs-up    # the observability container and its Alertmanager; the services restart exporting to them
make demo      # some activity to look at
make obs-down  # both stop and the services stop exporting; the data stays in the volume observability-data
```

`make obs-up` waits until every container with a health check is healthy. It is a tool for a session, never left
running: `make down` stops it with the rest, and `make clean` also removes its volume. The container is limited to 2 GB
of memory, which its six programs share; the collector, Tempo and Loki are bounded so that they refuse data rather than
outgrow it, and a test fails when the services export more series than their cap (ADR 207, 216); it keeps its data in the
project's volume `observability-data`: metrics for 30 days and never more than 1 GB, traces for 3 days and logs for 7;
Pyroscope, which the image starts and nothing here uses, keeps nothing. No program of it reports its use to anyone.

On the local cluster, the same image, dashboards and rules run inside the cluster when it is created with
`CLUSTER_OBSERVABILITY=on` or `CLUSTER_BLUE_GREEN=on` ([cluster](cluster.md)).

## What to open

Grafana is at <http://127.0.0.1:8703>, open to look and explore without signing in; nothing changed on the screen is
saved. Its home is the dashboard Ledger overview, and the folder Payments ledger holds the six:

| Dashboard | The question it answers | What it shows |
| --- | --- | --- |
| Ledger overview | Is it healthy? | Each objective with its error budget left and how fast it burns, the alerts firing, and the worst state of each part of the system's health. |
| Money path | Do the operations that move money work, and are they quick? | Requests per second by status and by route, the share of server errors and of the callers' refusals, the share answered within half a second, the latency of each route, and the calls to the simulated rail and bank. |
| Events | Do events arrive on time? | The outbox (what waits, the age of the oldest, stopped lanes), each consumer's lag, retries and failed events, the delay from the transaction to each consumer, and the movements projection. |
| Background work | Does the work that runs by itself run and keep up? | The state of each job, eight kinds of work waiting and the age of the oldest of four, the invariants that fail, the reconciliation's files waiting and its oldest open difference, each scheduled task's runs and times, and the scheduled runs that failed. |
| Dependencies | How are the database and Kafka? | Each service's pool of connections (in use, idle, waiting, timeouts), the time to get a connection and to run a statement, the calls to the simulated rail and bank, and Kafka as the relay and the consumers see it. |
| Processes | How is each process? | Memory and its limit, garbage-collection pauses, processor, threads, open files and log lines by level, for each service and instance. |

Explore reads the three stores directly:

- **Prometheus**: every metric, and the objectives' recordings (`slo:error_ratio:fast_short`, `slo:error_budget:remaining`
  and the rest, [objectives](objectives.md)). `ALERTS` lists the alerts pending or firing.
- **Tempo**: the traces the collector kept. It keeps every trace of an operation that moves money, every trace with an
  error and every trace slower than half a second, and a tenth of the rest (ADR 210). A payment's trace crosses the
  request, its SQL statements, the outbox, Kafka and each consumer: `{ resource.service.name = "ledger-api" && name =
  "POST /rail/v1/transfers" }` finds one, and its spans `publish ledger.movements.v1` and `process ledger.movements.v1`
  show where the event went.
- **Loki**: the services' log records, `{service_name="ledger-api"}`, each with its trace identifier: a record opens its
  trace, and a span opens its records. The notifications of the alerts are there too, `{service_name="alert-receiver"}`
  ([alerts](alerts.md)).

From a metric to a trace: the latency panels of the Money path dashboard show exemplars, the dots over the lines, each a
request with its trace identifier; a dot opens its trace in Tempo.

## What a quiet stack shows

Right after `make obs-up` the dashboards fill within a minute: the services push their metrics every 15 seconds, and a
rate needs two pushes. Without activity, the requests and events per second are zero, and the error budgets are
untouched: an objective judges only what happened (ADR 209). `make demo` makes payments, refunds, holds, payouts and
their events, which the Money path and Events dashboards then show.

The System health screen of the panel (<http://127.0.0.1:8701/health>) and the dashboards' states say the same, because
both read the same computation (ADR 218): with the observability off the screen is unchanged.

## Alerts

Prometheus evaluates the alerts of [alerts](alerts.md) every 15 seconds, and sends those that fire to Alertmanager,
which sends every notification, firing and resolved, to a local test receiver: the collector, which keeps it as a log
record in Loki. Nothing leaves the machine and no person is told (ADR 214). Each alert names its runbook.

To see some fire and resolve on the development stack, with the observability on, stop the worker for a few minutes:

```sh
docker compose stop worker    # its jobs and consumers stop, and their last measurements grow old
docker compose start worker
```

Once the last measurements are a minute old, the system's health holds every job and consumer bad, and a minute later
`SealsNotAdvancing` and `ReconciliationNotRunning` fire. The burn
alerts of the objectives event-backlog and background-work follow within minutes: how soon depends on how much of their
windows the observability has measured. The overview shows the states turn red and the alerts appear; Explore, Loki,
`{service_name="alert-receiver"} | json | status = "firing"` shows the notifications. Once the worker is back, its first
measurements turn the states green: the cause alerts resolve within a minute or two, the fast-burn alerts once their
5-minute window is clean and the slow-burn ones once their 30-minute window is, each with a notification whose `status`
is `resolved`. The rehearsal (`make test-alerts`) proves the same path for every alert, with shorter windows.

## The checks

| Command | What it checks |
| --- | --- |
| `make test-alert-rules` | The settings of the collector, Prometheus, Alertmanager, Loki and Tempo, the rules' syntax, and the rules against invented series: each alert fires when its fault is there, and all but three slow-burn alerts are also shown quiet when it is not. |
| `make test-dashboards` | On a stack under test after the demo's load: every panel of every dashboard has a title, a description and a unit, names only what Prometheus has, and answers with data. |
| `make test-alerts` | The rehearsal: on a stack under test under load, four rounds of faults are provoked with what the product already has; each alert must fire within its time, reach the local test receiver, and resolve once the fault ends (ADR 213). |
| `make test-stack` | Among its phases: a payment's whole trace, the exemplars, the dashboards, the series against their cap and the catalogue, and the search of the telemetry for secrets and personal data (ADR 207, 215). |

[testing](../testing.md) gives the details.
