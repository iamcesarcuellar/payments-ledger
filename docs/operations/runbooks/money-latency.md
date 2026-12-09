# Operations that move money are slow

[Español](../../es/operations/runbooks/money-latency.md)

For whoever operates the product: what the alerts below mean, how to confirm them, what to do and how to know it passed.

Alerts: `MoneyLatencyBudgetFastBurn`, `MoneyLatencyBudgetSlowBurn`

Severity: critical for the fast burn, warning for the slow burn.

## What it means

The objective money-latency judges the operations that moved money: the routes of
[money-availability](money-availability.md), answered with a success (2xx). 99 % of them must be answered within half
a second over 28 days ([objectives](../objectives.md)).

- The fast burn fires when more than 14.4 % of them took longer than half a second, over the last hour and over the
  last 5 minutes.
- The slow burn fires above 6 %, over the last 6 hours and over the last 30 minutes.

[Alerts](../alerts.md#from-the-objectives) says how fast each spends the 28-day budget.

The time is the API's, from a request's arrival to its answer. Refunds and returns wait inside it for the rail's answer.
Every operation waits for a database connection, for its locks and for its statements; operations on the same wallet
take turns on its balance, so a burst on one wallet queues by design.

## How to confirm

1. Open Grafana at <http://127.0.0.1:8703>, folder Payments ledger: Ledger overview, then Money path for the slow
   routes, Dependencies for what the API waits on, and Processes for each service's memory, CPU and pauses.
2. In Explore, with Prometheus, the share of slow answers over the fast burn's windows, against its line of 0.144 (the
   slow burn's, `slow_short` and `slow_long`, against 0.06):

   ```
   slo:error_ratio:fast_short{slo="money-latency"}
   slo:error_ratio:fast_long{slo="money-latency"}
   ```

   The 99th percentile of each route:

   ```
   histogram_quantile(0.99, sum by (le, http_route) (rate(http_server_request_duration_seconds_bucket{http_request_method="POST", http_response_status_code=~"2.."}[5m])))
   ```

3. Where the time goes. The collector keeps every trace slower than half a second; in Explore, with Tempo,
   `{ resource.service.name = "ledger-api" && kind = server && duration > 500ms }`. Its spans show each SQL statement and
   each call to the rail or the bank, with their time.
4. Requests waiting for a connection, `max by (service_name) (hikaricp_connections_pending)` above 0, are
   [A service waits for database connections](database-connections-exhausted.md). When the database is the cause, the
   panel's System health screen (<http://127.0.0.1:8701/health>) shows the worker's jobs and consumers falling behind
   too.

## What to do

- **A change of version just held**, on the local cluster's blue-green form (`make cluster-versions`): its analysis
  after lets through a version that is slow less often than the fast burn's line.
  [Go back by hand](../versions.md#going-back-by-hand), then look into the new version by its signals, which carry
  `service_version`.
- **The rail is slow**: refunds and returns wait for it. See whether a slowness fault is switched on in the panel's
  Simulator section, and switch off one nobody meant; `docker compose logs --since=15m simulator` shows what the
  simulator logged.
- **The database is slow**: the SQL spans of the slow traces name the statements, and
  `docker compose logs --since=15m postgres` shows what PostgreSQL logged. A statement slower than it should be is a
  defect: keep its trace.
- **A process is short of memory or CPU**: on Processes, a heap near its limit and long garbage-collector pauses slow
  every request; find what grew. Something else running on the machine, such as another stack or a run of the tests,
  takes CPU from the stack: one stack at a time.
- **One wallet takes a burst**: its operations take turns by design, and it passes when the burst ends.

## How to know it passed

- The 99th percentile of every route is back under half a second.
- `slo:error_ratio:fast_short{slo="money-latency"}` falls under 0.144, and the fast burn resolves within minutes; the
  slow burn resolves once `slo:error_ratio:slow_short{slo="money-latency"}` falls under 0.06, within half an hour.
- In Explore, with Loki, `{service_name="alert-receiver"} |= "MoneyLatencyBudget"` shows the resolution.
- `slo:error_budget:remaining{slo="money-latency"}` says the share of the 28-day budget still left: 1 untouched, 0
  spent, below 0 overspent.

## What not to do

- Do not raise the half-second threshold or lower the objective to quiet the alert, and do not turn it off.
- Do not shorten the API's wait for the rail so that it answers sooner: an operation cut short is answered
  pending, and the worker asks the rail how it ended.
- Do not end database sessions or change data with SQL to clear the way.
