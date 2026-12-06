# Operations that move money fail

Alerts: `MoneyAvailabilityBudgetFastBurn`, `MoneyAvailabilityBudgetSlowBurn`

Severity: critical for the fast burn, warning for the slow burn.

## What it means

The objective money-availability judges the operations that move money: a POST to the API's entries and their
reversals, holds and their capture and release, refunds, returns, payouts and their cancellation, and the rail's
messages to the ledger (`/rail/v1/transfers` and `/rail/v1/status-reports`). Of those not refused for the caller's own
error (4xx), 99.9 % must be answered without a server error (5xx) over 28 days ([objectives](../objectives.md)).

- The fast burn fires when server errors spend that budget at more than 14.4 times its pace, over the last hour and over
  the last 5 minutes: at that pace the 28-day budget is gone in under two days.
- The slow burn fires at more than 6 times its pace, over the last 6 hours and over the last 30 minutes: gone in under
  five days.

A server error is one of three problem types ([problem types](../../api/problems.md)): `internal-error` (500, an
unexpected failure, logged with the request's trace), `rail-unavailable` (503, the rail did not answer in time) or
`bank-unavailable` (503, the bank did not answer while its directory was asked for). An API that is down answers
nothing and records nothing, so this objective does not see it: `docker compose ps --all` does.

## How to confirm

1. Open Grafana at <http://127.0.0.1:8703>, folder Payments ledger: Ledger overview, then Money path, for the routes
   that answer server errors and since when.
2. In Explore, with Prometheus, the share of server errors over the fast burn's windows, against its line of 0.0144
   (the slow burn's, `slow_short` and `slow_long`, against 0.006):

   ```
   slo:error_ratio:fast_short{slo="money-availability"}
   slo:error_ratio:fast_long{slo="money-availability"}
   ```

   Which routes answer them, and with which status:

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
  after lets through a version that fails slower than the fast burn's line. Go back by hand,
  `make cluster-change VERSION=<the version before>` ([versions](../versions.md)), then look into the new version by
  its signals, which carry `service_version`.
- **`rail-unavailable`**, on refunds and returns: the simulator did not answer in time. See whether it runs and what it
  logged (`docker compose ps --all simulator`, `docker compose logs --since=15m simulator`), and whether a fault is
  switched on in the panel's Simulator section (slowness, a lost response); switch off one nobody meant. A stopped
  simulator starts again with `make up`. Nothing is left half-done: the ledger asks the rail about what it may have
  settled, and completes it on its own.
- **`bank-unavailable`**: the simulated bank, inside the simulator, did not answer. The same checks as for the rail.
  Nothing was changed.
- **`internal-error`**: read the logged failure and its trace.
  - The database stopped or refuses: `docker compose ps --all postgres`, `docker compose logs --since=15m postgres`. A
    stopped database starts again with `make up`, and the services connect again on their own.
  - The requests wait for a connection: [A service waits for database connections](database-connections-exhausted.md).
  - A container that ended with code 137 was killed for its memory: read its memory on the Processes dashboard, and keep
    what it shows, before starting it again with `make up`.
  - Anything else is a defect: keep the trace identifier, the route and the log line, and fix it in the code.

## How to know it passed

- The query of routes and statuses returns nothing for the last 5 minutes.
- `slo:error_ratio:fast_short{slo="money-availability"}` falls under 0.0144, and the fast burn resolves within minutes
  of the fault's end; the slow burn resolves once `slo:error_ratio:slow_short{slo="money-availability"}` falls under
  0.006, within half an hour.
- The local test receiver keeps the resolution: in Explore, with Loki,
  `{service_name="alert-receiver"} |= "MoneyAvailabilityBudget"` shows a notification whose `status` is `resolved`.
- `slo:error_budget:remaining{slo="money-availability"}` says how much of the 28-day budget the incident spent. It stays
  spent until those days pass.

## What not to do

- Do not repeat a refund, a return or a payout under a new idempotency key: the ledger completes with the rail what it
  may have settled, and a new key is a new operation. A client that retries sends the same key.
- Do not write to the ledger's tables to finish an operation by hand.
- Do not lower the objective, and do not turn the alert off, to quiet it.
- Do not start a container that keeps ending again and again: find why it ends first.
