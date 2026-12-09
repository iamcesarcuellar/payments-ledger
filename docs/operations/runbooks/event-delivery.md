# Events reach their consumers late

[Español](../../es/operations/runbooks/event-delivery.md)

For whoever operates the product: what the alerts below mean, how to confirm them, what to do and how to know it passed.

Alerts: `EventDeliveryBudgetFastBurn`, `EventDeliveryBudgetSlowBurn`

Severity: critical for the fast burn, warning for the slow burn.

## What it means

Every fact leaves the ledger as an event through the outbox: the relay, in the API, publishes it to Kafka, and three
consumers in the worker, `movements-projection`, `webhooks` and `reconciliation-movements`, apply the events of the
topics they read ([events](../../events/README.md)). The objective event-delivery judges the events a consumer applied
outside a rebuild or a reprocess of its failed topic: 99 % must be applied within 30 seconds of the transaction that recorded them, over 28 days
([objectives](../objectives.md)).

- The fast burn fires when more than 14.4 % of the events applied over the last hour and over the last 5 minutes came
  later than 30 seconds.
- The slow burn fires above 6 %, over the last 6 hours and over the last 30 minutes.

[Alerts](../alerts.md#from-the-objectives) says how fast each spends the 28-day budget.

An event counts when it is applied. While Kafka or the worker is away nothing is applied and nothing is judged here;
[the backlog's objective](event-backlog.md) sees it meanwhile. Once they are back, the events that waited are applied
late, and they burn this budget. An event that fails is retried after 5 seconds, then 20, then a minute: one that
reaches its third retry is late.

## How to confirm

1. Open Grafana at <http://127.0.0.1:8703>, folder Payments ledger: Ledger overview, then Events.
2. In Explore, with Prometheus, the 99th percentile of the delay, per consumer:

   ```
   histogram_quantile(0.99, sum by (le, consumer) (rate(ledger_events_delivery_delay_seconds_bucket[5m])))
   ```

   What waits in the outbox, and the age of the oldest, in seconds:

   ```
   max(ledger_events_outbox_pending)
   max(ledger_events_outbox_oldest_age_seconds)
   ```

   How far behind each consumer is, and its events waiting for a retry:

   ```
   max by (consumer) (ledger_events_consumer_lag)
   max by (consumer) (ledger_events_consumer_retrying)
   ```

3. `make events` shows each consumer, the movements projection's state and the drills. The panel's System health
   screen (<http://127.0.0.1:8701/health>) shows the outbox and each consumer with its state.
4. The logs say when Kafka was away and which records failed. In Explore, with Loki, for the relay
   `{service_name="ledger-api"} |= "cannot publish the outbox"`, and for the consumers
   `{service_name="ledger-worker"} |= "cannot consume now"` and `{service_name="ledger-worker"} |= "could not apply the record"`.

## What to do

- **A change of version is under way or just held**, on the local cluster's blue-green form (`make cluster-versions`):
  the workers of both versions share the consumer groups while it lasts, and each switch moves partitions. A delay that
  stays after the change has ended points at the new worker: [go back by hand](../versions.md#going-back-by-hand).
- **Kafka is away**: `docker compose ps --all kafka` and `docker compose logs --since=15m kafka`; a stopped broker starts
  again with `make up`. The relay and the consumers go on by themselves once it answers: their logs say "The relay
  publishes the outbox again" and "consumes again". The events waited in the outbox, and none is lost.
- **The worker is away**: `docker compose ps --all worker`; `make up` starts it, and each consumer goes on from the last
  offset it committed.
- **A drill is on** (the local stack and the local cluster only): `make events` lists it, and
  `make drill-off CONSUMER=<consumer>` switches it off; on the cluster, both take `ON=cluster`.
- **Records fail and are retried**: the log line says why; a database that does not answer is one cause. Once the cause
  is gone, the retries still due apply them; one that fails its third retry goes to the failed topic.
- **A lane of the outbox stopped**: [A lane of the outbox stopped](outbox-lane-stopped.md).
- **Events wait in a failed topic**: [A consumer refuses events](consumer-refusing-events.md).

## How to know it passed

- The 99th percentile of every consumer's delay is back under 30 seconds.
- The outbox's oldest event is under 30 seconds old and every consumer's lag is near zero; the System health screen
  shows the outbox and the consumers as Good.
- The fast burn resolves once the late events of the catch-up leave its 5-minute window or fall under its line; the slow
  burn, once they do so in its 30-minute window. In Explore, with Loki,
  `{service_name="alert-receiver"} |= "EventDeliveryBudget"` shows the resolution.

## What not to do

- Do not move a consumer group's offsets, skip events or delete a topic to catch up: an event skipped is a fact its
  consumer does not apply.
- Do not rebuild the movements projection to catch up: a rebuild reads its topic again from the start, and the consumer
  falls further behind.
- Do not clear a stopped lane before its cause is fixed.
- Do not leave a drill on outside a drill, and do not turn the alert off.
