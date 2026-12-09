# Objectives

What the product aims at, said from the side of whoever uses it: that moving money works and is quick, that every fact
reaches its readers in time, and that the background jobs keep running. Each objective is a target with its
indicator, its window and its error budget, computed by Prometheus from signals the services emit
([ADR 209](../adr/0209-objectives-their-targets-and-their-windows.md)). They are targets, not results: the figures
below say what the product is measured against, never what it achieved.

The rules live in [`deploy/observability/rules/objectives.yaml`](../../deploy/observability/rules/objectives.yaml) and
the windows in [`deploy/observability/windows/operating.yaml`](../../deploy/observability/windows/operating.yaml); this
page says the same in words, and `ObservabilityAsCodeTest` fails when the table's objectives, targets, window or budget
percentages differ from the rules. The dashboard *Ledger overview*,
in Grafana's folder Payments ledger, shows each objective and the share of its budget left; the alerts that read them
are in [alerts.md](alerts.md).

## The objectives

| Objective | What the user gets | Indicator: good events / events judged | Target | Window | Error budget |
|---|---|---|---|---|---|
| `money-availability` | An operation that moves money is answered without an error of the server. | Requests to the operations that move money answered without a 5xx / those requests, without the ones refused for the caller's own error (4xx). | 99.9 % | 28 days | 0.1 % of those requests: all of them failing for 40 min 19 s |
| `money-latency` | An operation that moved money was answered within half a second. | Requests to the operations that move money answered 2xx within 0.5 s / those answered 2xx. | 99 % | 28 days | 1 % of those requests: all of them slow for 6 h 43 min |
| `event-delivery` | A fact reaches the readers of its events within 30 seconds of the transaction that recorded it. | Events a consumer applied within 30 s of their recording / events consumers applied, outside a rebuild or a reprocess of a failed topic. | 99 % | 28 days | 1 % of those events: all of them late for 6 h 43 min |
| `event-backlog` | The outbox and every consumer keep up. | Moments, measured every 15 s, with the outbox and every consumer neither in attention nor bad / moments measured. | 99.5 % | 28 days | 0.5 % of the time: 3 h 21 min 36 s |
| `background-work` | The background jobs (folding balances, expiring holds, sealing, settling payments, returns and refunds with the rail, paying out, delivering webhooks, reconciling, evaluating the invariants) run and are current, and no invariant fails. | Moments, measured every 15 s, with no background job bad and no invariant failing / moments measured. | 99 % | 28 days | 1 % of the time: 6 h 43 min |

## How each is measured

**The operations that move money** are eleven, each by `POST`: recording, reversing and holding money, capturing and
releasing a hold, refunding and returning a payment, asking for and cancelling a payout, and the rail's two messages,
an incoming payment and the status of one sent (`MoneyOperations` in the code). The lists that share a route are
reads, and are not judged. Their requests are measured by the services' `http.server.request.duration`, which only for
these operations carries buckets, half a second among them
([ADR 207](../adr/0207-the-model-of-the-signals-names-units-labels-and-a-cap-on-series.md)).

- `money-availability` counts a request as good unless the server answered it with a 5xx. A 4xx is the caller's own
  error, and is not judged at all: a client that sends a wrong amount does not spend the budget. A request that fails
  before its controller is chosen, at the door, still counts under the route it was sent to (`TelemetryConfiguration`).
- `money-latency` judges only the requests answered 2xx, and counts as good what took at most 0.5 s at the server.

**Events** are measured where they take effect: each consumer records, for every event it applies for the first time
outside a rebuild or a reprocess of its failed topic, the time from the event's recording (in the transaction of its fact) to its effect,
`ledger.events.delivery.delay`, in buckets of 1, 5, 10, 30, 60 and 300 s. The relay's wait, Kafka and every retry
count. A rebuild applies old events again on purpose and is left out.

**Keeping up and the background jobs** are judged from the system's health, the computation the panel's
health screen shows (`ledger.health.state`, 0 ok, 1 attention, 2 bad,
[ADR 218](../adr/0218-the-panel-and-the-dashboards-read-one-computation-of-health.md)):

- `event-backlog` counts a moment as bad when the outbox or any consumer is in attention or bad: an event older than
  the outbox's thresholds waits to be sent, or a consumer lags, retries, keeps failed events or is not measured.
- `background-work` counts a moment as bad when any background job is bad (late, not measured, or without a success
  for longer than its threshold) or when any invariant fails (`ledger.invariants.failing`).

A moment nobody measured (the API down, or the observability container itself down) is not judged by these two; the
Processes dashboard shows how many processes of each service reported in the last five minutes.

## Budgets and the alerts that guard them

The error budget is what the target leaves: the share of events, or of the time, that may miss over 28 days. Two
alerts guard each budget ([ADR 212](../adr/0212-alerts-by-the-spending-of-the-budget-and-a-few-by-cause.md)):

- **Fast burn**, `critical`: the error ratio over the last hour and over the last 5 minutes are both above 14.4
  times the budget's ratio. At that pace the whole budget of 28 days is gone in under two days; an hour of it spends
  about 2 % of the budget.
- **Slow burn**, `warning`: over the last 6 hours and the last 30 minutes, both above 6 times. At that pace the
  budget is gone in under five days; six hours of it spend about 5 %.

The short window of each pair makes an alert resolve soon after the fault ends; the long one keeps a short burst from
waking anyone. What is left of each budget over its 28 days is recorded as `slo:error_budget:remaining`: 1 untouched,
0 spent, below 0 overspent.

## During a change of version

The same indicators decide a change of version on the local cluster's blue-green form
([versions](versions.md), [ADR 228](../adr/0228-what-the-analyses-measure-and-their-thresholds.md)). Before the switch
the money indicators are measured on the new version's API alone, with the checks' test traffic, and after it with the
entrance's traffic; the events' indicators and the background work, for the whole system. A version fails an analysis
when an indicator's ratio is over the fast burn's line, 14.4 times the budget's ratio, over the analysis' window:
the line a page wakes someone at is the one a new version must not reach. A version that spends its budget slower than
that passes; above 6 times the budget's ratio, the slow-burn alert sees it, in hours. Every series carries the version that emitted it,
`service_version` ([ADR 232](../adr/0232-the-signals-name-the-version-that-emits-them.md)), so a dashboard can tell the
two versions apart while both run.

## In the rehearsal of the alerts

`make test-alerts` runs the same rules and alerts on a stack under test with windows of minutes instead of hours
(`deploy/observability/windows/rehearsal.yaml`: 1 and 3 minutes for the fast pair, 2 and 6 for the slow one, 30
minutes for the objective's window), and with the system's health measured sooner
([ADR 213](../adr/0213-a-rehearsal-of-the-alerts-against-the-real-stack.md)). The targets do not change.

## What the objectives do not say

- They are targets for the product, set before it has had any real traffic: no figure on this page is a measured
  availability or latency.
- They judge the server's side. The time a client waits on its own network, and the panel's own speed, are not part
  of them.
- Reads (statements, movements, reports) are not judged: they move no money.
