# The outbox or a consumer falls behind

[Español](../../es/operations/runbooks/event-backlog.md)

For whoever operates the product: what the alerts below mean, how to confirm them, what to do and how to know it passed.

Alerts: `EventBacklogBudgetFastBurn`, `EventBacklogBudgetSlowBurn`

Severity: critical for the fast burn, warning for the slow burn.

## What it means

The objective event-backlog judges time: 99.5 % of the time over 28 days, the outbox and every consumer of events must
keep up as the system's health measures them, with no part in attention or bad ([objectives](../objectives.md),
[ADR 116](../../adr/0116-the-health-of-the-system.md)). The thresholds:

| Part | Attention | Bad |
| --- | --- | --- |
| The outbox | its oldest event has waited 30 seconds | 2 minutes |
| A consumer | 100 events behind, or events waiting for a retry | 1000 behind, an event in its failed topic not reprocessed yet, or a measurement older than a minute |

- The fast burn fires when a part was behind for more than 7.2 % of the last hour and of the last 5 minutes (14.4 times
  the budget's pace).
- The slow burn fires above 3 %, over the last 6 hours and the last 30 minutes.

[Alerts](../alerts.md#from-the-objectives) says how fast each spends the 28-day budget.

The API measures the health, and exports it only while telemetry is on; a minute nobody measured is not judged. A
rebuild of the movements projection reads its topic from the start: its consumer is behind by the whole topic until it
catches up, and this budget burns meanwhile. That is the cost of a rebuild, not a fault.

## How to confirm

1. The panel's System health screen (<http://127.0.0.1:8701/health>) names the part behind and why: the age of the
   outbox's oldest event, or a consumer's lag, retries and failed events, and when it was measured.
2. Open Grafana at <http://127.0.0.1:8703>, folder Payments ledger: Ledger overview, then Events.
3. In Explore, with Prometheus, the state of each part (0 ok, 1 attention, 2 bad):

   ```
   max by (part, name) (ledger_health_state{part=~"outbox|consumer"})
   ```

4. `make events` shows each consumer, whether the projection is rebuilding, and the drills.

## What to do

- **A change of version is under way or just held**, on the local cluster's blue-green form (`make cluster-versions`):
  the workers of both versions share the consumer groups while it lasts, and partitions move twice: when the new worker
  joins them and when one of the two leaves. A backlog that stays after the change has ended points at the new worker:
  [go back by hand](../versions.md#going-back-by-hand).
- **The outbox waits**:
  - Kafka is away: `docker compose ps --all kafka`; `make up` starts it, and the relay publishes what waited, in order.
  - A lane stopped: [A lane of the outbox stopped](outbox-lane-stopped.md).
  - A burst of writes larger than the relay publishes at once: it drains on its own; watch the age of the oldest event
    fall.
- **A consumer is behind**:
  - Its measurement is old: the worker is away, or it cannot reach Kafka (its log says "The consumers' lag cannot be
    measured now"). `docker compose ps --all worker kafka`; `make up` starts them.
  - It retries: the worker's log says why, in Explore, with Loki,
    `{service_name="ledger-worker"} |= "could not apply the record"`. If the cause is gone before an event's third
    retry, its next retry applies it; otherwise the event goes to the failed topic.
  - It holds failed events: [A consumer refuses events](consumer-refusing-events.md).
  - A drill is on: `make drill-off CONSUMER=<consumer>`.
  - A rebuild runs: it ends on its own, and `make events` shows when.

## How to know it passed

- The System health screen shows the outbox and every consumer as Good.
- `max(ledger_health_state{part=~"outbox|consumer"})` is 0.
- The fast burn resolves once less than 7.2 % of its last 5 minutes had a part behind; the slow burn, once less than 3 %
  of its last 30 minutes did. In Explore, with Loki, `{service_name="alert-receiver"} |= "EventBacklogBudget"` shows the
  resolution.

## What not to do

- Do not raise the health's thresholds (`ledger.health.*`) to quiet the alert: the panel shows the same states.
- Do not skip events, move a consumer group's offsets or delete a topic to shorten a lag.
- Do not rebuild the projection to cure a lag: a rebuild puts its consumer behind by the whole topic.
- Do not clear a stopped lane before its cause is fixed, and do not turn the alert off.
