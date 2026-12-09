# Alerts

The product's alerts are rules of Prometheus, in
[deploy/observability/rules/alerts.yaml](../../deploy/observability/rules/alerts.yaml) (ADR 212). Ten come from the
[objectives](objectives.md): the error budget of each, burning fast or slowly. Six name a cause the product already
measures. Each carries its severity, what it means in one sentence and the address of its runbook, which says what the
alert means, how to confirm it, what to do, how to know it passed and what not to do. The tests fail on an alert without
a runbook, on a runbook without an alert, and on a runbook that names a target the Makefile does not have.

Prometheus evaluates them in the observability container, which `make obs-up` starts. With it down nothing evaluates
them; the panel's System health screen and the operations `make events`, `make seals` and `make invariants` work as
before. On the local cluster the same container, rules and Alertmanager run only when `CLUSTER_OBSERVABILITY=on` or
`CLUSTER_BLUE_GREEN=on` brings them up inside it; its System health screen is the same either way, and the operations
of the events, the seals and the invariants take `ON=cluster` there ([cluster](cluster.md)). Notifications go to a local
test receiver on this machine: nothing leaves it, and no person is told.

## The alerts

| Alert | Severity | What it means | Runbook |
| --- | --- | --- | --- |
| `MoneyAvailabilityBudgetFastBurn` | critical | Operations that move money end in server errors fast enough to spend the 28-day budget in under two days. | [Operations that move money fail](runbooks/money-availability.md) |
| `MoneyAvailabilityBudgetSlowBurn` | warning | Operations that move money end in server errors often enough to spend the 28-day budget in under five days. | [Operations that move money fail](runbooks/money-availability.md) |
| `MoneyLatencyBudgetFastBurn` | critical | Operations that move money take longer than half a second often enough to spend the 28-day budget in under two days. | [Operations that move money are slow](runbooks/money-latency.md) |
| `MoneyLatencyBudgetSlowBurn` | warning | Operations that move money take longer than half a second often enough to spend the 28-day budget in under five days. | [Operations that move money are slow](runbooks/money-latency.md) |
| `EventDeliveryBudgetFastBurn` | critical | Events reach their consumers later than 30 seconds often enough to spend the 28-day budget in under two days. | [Events reach their consumers late](runbooks/event-delivery.md) |
| `EventDeliveryBudgetSlowBurn` | warning | Events reach their consumers later than 30 seconds often enough to spend the 28-day budget in under five days. | [Events reach their consumers late](runbooks/event-delivery.md) |
| `EventBacklogBudgetFastBurn` | critical | The outbox or a consumer falls behind long enough to spend the 28-day budget in under two days. | [The outbox or a consumer falls behind](runbooks/event-backlog.md) |
| `EventBacklogBudgetSlowBurn` | warning | The outbox or a consumer falls behind long enough to spend the 28-day budget in under five days. | [The outbox or a consumer falls behind](runbooks/event-backlog.md) |
| `BackgroundWorkBudgetFastBurn` | critical | A background job is late or an invariant fails long enough to spend the 28-day budget in under two days. | [A background job is late, or an invariant fails](runbooks/background-work.md) |
| `BackgroundWorkBudgetSlowBurn` | warning | A background job is late or an invariant fails long enough to spend the 28-day budget in under five days. | [A background job is late, or an invariant fails](runbooks/background-work.md) |
| `OutboxLaneStopped` | critical | A lane of the outbox stopped at an event Kafka refused for good, and the events after it wait. | [A lane of the outbox stopped](runbooks/outbox-lane-stopped.md) |
| `ConsumerRefusingEvents` | warning | A consumer could not apply some events after every retry, and they wait in its failed topic. | [A consumer refuses events](runbooks/consumer-refusing-events.md) |
| `DatabaseConnectionsExhausted` | critical | Requests of a service wait for a connection to the database, because every connection of its pool is taken. | [A service waits for database connections](runbooks/database-connections-exhausted.md) |
| `InvariantFailing` | critical | A rule the ledger must always keep fails for at least one organization. | [An invariant fails](runbooks/invariant-failing.md) |
| `SealsNotAdvancing` | warning | Entries wait for their seal longer than the system's health allows, or the sealing is not measured. | [Seals do not advance](runbooks/seals-not-advancing.md) |
| `ReconciliationNotRunning` | warning | The rail's settlement files are not read and reconciled in time, or the reconciliation is not measured. | [Reconciliation does not run](runbooks/reconciliation-not-running.md) |

On the local cluster's blue-green form, the same indicators decide each change of version, at the fast burn's line
([versions](versions.md)): an alert that fires soon after a change has held points at the new version first, and each
runbook of an objective says how to go back by hand.

## How they are built

### From the objectives

Each objective aims at a share of good events over 28 days ([objectives](objectives.md) says how each is computed):

| Objective | What it judges | Target |
| --- | --- | --- |
| money-availability | the operations that move money, not refused for the caller's own error, answered without a server error | 99.9 % |
| money-latency | the operations that moved money, answered within half a second | 99 % |
| event-delivery | the events a consumer applied, outside a rebuild, within 30 seconds of the transaction that recorded them | 99 % |
| event-backlog | the time in which the outbox and every consumer keep up, as the system's health measures them | 99.5 % |
| background-work | the time in which every background job runs and is current, and no invariant fails | 99 % |

The error budget is what the target leaves: 0.1 % of the operations for money-availability, 1 % for money-latency. The burn
rate is the share that missed over a window divided by the budget: at 1, the budget lasts the 28 days exactly. Each
objective has two alerts, each judged over a long and a short window:

| Burn | Severity | Burn rate above | Long window | Short window | At that pace the budget is gone in |
| --- | --- | --- | --- | --- | --- |
| Fast | critical | 14.4 | 1 hour | 5 minutes | under two days |
| Slow | warning | 6 | 6 hours | 30 minutes | under five days |

Both windows must be over the line. The long one shows the burn is no passing blip; the short one lets the alert end
minutes after the fault does. Every ratio sums what missed and what was judged over its window, so a busy minute weighs
more than a quiet one ([windows/operating.yaml](../../deploy/observability/windows/operating.yaml)). A minute nobody
measured is not judged: event-backlog and background-work read the system's health, which the API exports only while
telemetry is on, and the money objectives see nothing of an API that is down. `slo:error_budget:remaining` tells how
much of each budget is left over the 28 days: 1 untouched, 0 spent, below 0 overspent.

### From a cause

| Alert | Fires when | After |
| --- | --- | --- |
| `OutboxLaneStopped` | a lane of the outbox is stopped: `ledger_events_outbox_lanes_stopped` above 0 | a minute |
| `ConsumerRefusingEvents` | a consumer's failed topic holds events not reprocessed yet: `ledger_events_consumer_failed` above 0 | a minute |
| `DatabaseConnectionsExhausted` | requests of a service wait for a connection: `hikaricp_connections_pending` above 0 | a minute |
| `InvariantFailing` | a rule fails in some organization: `ledger_invariants_failing` above 0 | at once |
| `SealsNotAdvancing` | the health's job `sealing` is `bad` | a minute |
| `ReconciliationNotRunning` | the health's job `reconciliation-mailbox` is `bad` | a minute |

### The same rules in operation and in the rehearsal

Prometheus evaluates the rules every 15 seconds, and the budget's two recordings every minute
([prometheus.yaml](../../deploy/observability/prometheus.yaml),
[windows/operating.yaml](../../deploy/observability/windows/operating.yaml)), from the same files in operation and in the
rehearsal of the alerts (ADR 213). Only two things change there: the windows,
[windows/rehearsal.yaml](../../deploy/observability/windows/rehearsal.yaml) in place of the operating ones, with the same
recordings over minutes instead of hours (1 and 3 minutes for the fast burn, 2 and 6 for the slow one, 30 minutes for the
budget); and the paces of the stack under test's services, [rehearsal.env](../../deploy/observability/rehearsal.env),
which export every 5 seconds and judge their health by shorter thresholds. So a fault provoked for a minute or two fires
its alerts, and its end lets them resolve within the rehearsal.

## How notifications travel

1. Prometheus, in the observability container, sends every alert that fires to Alertmanager, and again when it resolves.
2. Alertmanager ([alertmanager.yaml](../../deploy/observability/alertmanager.yaml)), a container beside it that publishes
   no port, groups the alerts by name. It waits 10 seconds before a group's first notification, 30 seconds before
   telling what changed in a group, and repeats a group that keeps firing every 4 hours. It sends every notification,
   firing and resolved, to one receiver: the local test receiver (ADR 214).
3. The local test receiver is the observability container's own collector, at `http://observability:8088/alerts`
   ([otelcol.yaml](../../deploy/observability/otelcol.yaml)). It keeps each notification as a log in Loki, under the
   service name `alert-receiver`.

Nothing else receives them. Alertmanager keeps what it sent in memory only: after `make obs-down` and `make obs-up`, an
alert still firing is told again.

### Seeing them in Grafana

Grafana is at <http://127.0.0.1:8703>, with the dashboards in the folder Payments ledger
([observability](observability.md)).

- **The notifications**: Explore, Loki, `{service_name="alert-receiver"}`. Each line is one notification as Alertmanager
  sent it, in JSON: its `status` (`firing` or `resolved`) and each alert with its labels (its name, its severity and the
  labels of its expression, such as `consumer`, `service_name` or `invariant`), its annotations (the summary and the
  runbook), and when it began and ended. One alert's notifications:
  `{service_name="alert-receiver"} |= "OutboxLaneStopped"`; the resolved ones:
  `{service_name="alert-receiver"} | json | status = "resolved"`.
- **Alertmanager's own view**, through its data source: Alerting, active notifications, with the data source
  Alertmanager chosen, shows each group as Alertmanager holds it now.
- **Prometheus's view**: Explore, Prometheus, `ALERTS` lists every alert pending or firing, with its state in the label
  `alertstate`.

## An operator's own channel

This repository builds no channel to a person and sends nothing outside the machine: its only receiver is the local
test receiver. An operator who runs the product puts their own receivers in `deploy/observability/alertmanager.yaml` of
their deployment, with Alertmanager's receivers:

- **Email** over their own SMTP server: see Alertmanager's documentation of its receivers.
- **Their incident tool**: `webhook_configs`, which posts Alertmanager's JSON to the tool's address.
- **A chat room**: `webhook_configs` too, for a chat tool that takes Alertmanager's JSON. For one with a format of its
  own, see Alertmanager's documentation of its receivers.

On a cluster, Alertmanager's network policy lets it reach only the collector and the cluster's DNS: a receiver of their
own needs that policy opened to it.

They route by severity, which every alert carries: `critical` pages whoever is on call, `warning` goes to a queue read
in working hours. The example below waits longer than the local test receiver's settings before it notifies:

| Setting | Local test receiver | The example below |
| --- | --- | --- |
| `group_wait` | 10s | 30s |
| `group_interval` | 30s | 5m |
| `repeat_interval` | 4h | 4h |

Whatever they are, an alert that resolves and fires again within one `group_interval` is not notified again:
Alertmanager sends the resolution at the group's next interval, and until then the alert has never stopped for whoever
receives it. An example, which none of the repository's checks validates, with the secrets (the SMTP password, an
address that carries a token) in files the container mounts, never in the repository:

```yaml
route:
  receiver: operations-queue
  group_by: [alertname]
  group_wait: 30s
  group_interval: 5m
  repeat_interval: 4h
  routes:
    - matchers: ['severity = "critical"']
      receiver: on-call
    - matchers: ['severity = "warning"']
      receiver: operations-queue

receivers:
  - name: on-call
    webhook_configs:
      - url_file: /etc/alertmanager/secrets/incident-tool-url
        send_resolved: true
  - name: operations-queue
    email_configs:
      - to: operations@example.com
        from: alerts@example.com
        smarthost: smtp.example.com:587
        auth_username: alerts@example.com
        auth_password_file: /etc/alertmanager/secrets/smtp-password
        send_resolved: true
    webhook_configs:
      - url_file: /etc/alertmanager/secrets/chat-room-url
        send_resolved: true
```

`docker compose --profile observability exec alertmanager amtool check-config /etc/alertmanager/alertmanager.yaml`
checks a changed file. The repository's own file keeps the local test receiver alone: the rehearsal checks that every
notification reaches it.

## Rehearsal

`make test-alerts` provokes each fault on the stack under test, which runs its own observability container and
Alertmanager, publishing nothing, with the rehearsal's windows and paces. It checks that each alert fires, that its
notification reaches the local test receiver, and that it resolves once the fault ends. That is what it shows, on the
stack under test and in the runs made; no notification reaches a person. The details are in [testing](../testing.md).
