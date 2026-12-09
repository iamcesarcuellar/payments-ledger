# Operations that move money fail

[Español](../../es/operations/runbooks/money-availability.md)

For whoever operates the product: what the alerts below mean, how to confirm them, what to do and how to know it passed.

Alerts: `MoneyAvailabilityBudgetFastBurn`, `MoneyAvailabilityBudgetSlowBurn`

Severity: critical for the fast burn, warning for the slow burn.

## What it means

The objective money-availability judges the eleven [operations that move money](../objectives.md#how-each-is-measured),
the rail's messages to the ledger (`/rail/v1/transfers` and `/rail/v1/status-reports`) among them. Of those not refused
for the caller's own error (4xx), 99.9 % must be answered without a server error (5xx) over 28 days.

- The fast burn fires when server errors spend that budget at more than 14.4 times its pace, over the last hour and over
  the last 5 minutes.
- The slow burn fires at more than 6 times its pace, over the last 6 hours and over the last 30 minutes.

[Alerts](../alerts.md#from-the-objectives) says how fast each spends the 28-day budget.

Of the operations this objective judges, a server error is `internal-error` (500, an unexpected failure, logged with
the request's trace) ([problem types](../../api/problems.md)). An API that is down answers nothing and records nothing,
so this objective does not see it: `docker compose ps --all` does.

## How to confirm

1. Open Grafana at <http://127.0.0.1:8703>, folder Payments ledger: Ledger overview, then Money path, for the
   operations by status and since when they end in server errors.
2. In Explore, with Prometheus, the share of server errors over the fast burn's windows, against its line of 0.0144
   (the slow burn's, `slow_short` and `slow_long`, against 0.006):

   ```
   slo:error_ratio:fast_short{slo="money-availability"}
   slo:error_ratio:fast_long{slo="money-availability"}
   ```

   Which POST routes of any service answer server errors, and with which status:

   ```
   sum by (http_route, http_response_status_code) (rate(http_server_request_duration_seconds_count{http_request_method="POST", http_response_status_code=~"5.."}[5m]))
   ```

3. Why. The collector keeps the trace of every money operation and of every error; in Explore, with Tempo,
   `{ resource.service.name = "ledger-api" && status = error }`. The API logs each unexpected failure with its trace
   identifier; in Explore, with Loki, `{service_name="ledger-api"} | severity_text = "ERROR"`.
4. What runs: `docker compose ps --all` lists every container of the stack and how it ended. The panel's System health
   screen (<http://127.0.0.1:8701/health>) shows whether the worker, its jobs and the events keep up.

## What to do

- **A change of version just held**, on the local cluster's blue-green form (`make cluster-versions`): its analysis
  after lets through a version that fails slower than the fast burn's line.
  [Go back by hand](../versions.md#going-back-by-hand), then look into the new version by its signals, which carry
  `service_version`.
- **`internal-error`**: read the logged failure and its trace.
  - The database stopped or refuses: `docker compose ps --all postgres`, `docker compose logs --since=15m postgres`. A
    stopped database starts again with `make up`, and the services connect again on their own.
  - The requests wait for a connection: [A service waits for database connections](database-connections-exhausted.md).
  - A container that ended with code 137 was killed for its memory: for the API, the worker or the simulator, read its
    JVM's memory on the Processes dashboard, and keep what it shows, before starting it again with `make up`.
  - Anything else is a defect: keep the trace identifier, the route and the log line, and fix it in the code.

## How to know it passed

- None of the objective's eleven routes is above 0 in the query of routes and statuses over the last 5 minutes.
- `slo:error_ratio:fast_short{slo="money-availability"}` falls under 0.0144, and the fast burn resolves within minutes
  of the fault's end; the slow burn resolves once `slo:error_ratio:slow_short{slo="money-availability"}` falls under
  0.006, within half an hour.
- The local test receiver keeps the resolution: in Explore, with Loki,
  `{service_name="alert-receiver"} |= "MoneyAvailabilityBudget"` shows a notification whose `status` is `resolved`.
- `slo:error_budget:remaining{slo="money-availability"}` says the share of the 28-day budget still left: 1 untouched,
  0 spent, below 0 overspent. What the incident spent stays spent until those days pass.

## What not to do

- Do not repeat a refund, a return or a payout under a new idempotency key: a new key is a new operation, and the
  worker completes with the rail the refunds and returns that the rail may have settled. A client that retries sends
  the same key.
- Do not write to the ledger's tables to finish an operation by hand.
- Do not lower the objective, and do not turn the alert off, to quiet it.
- Do not start a container that keeps ending again and again: find why it ends first.
