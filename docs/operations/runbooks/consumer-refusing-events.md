# A consumer refuses events

[Español](../../es/operations/runbooks/consumer-refusing-events.md)

For whoever operates the product: what the alert below means, how to confirm it, what to do and how to know it passed.

Alerts: `ConsumerRefusingEvents`

Severity: warning.

## What it means

A consumer of events could not apply an event after its three retries, 5 seconds, 20 seconds and a minute apart, and
sent it to its failed topic, `ledger.<consumer>.failed`, with the reason in its headers. The failed topic is kept for
good: the event waits there, never lost, until it is reprocessed
([ADR 77](../../adr/0077-retry-topics-and-a-failed-topic.md)). The alert fires, per consumer, once its failed topic has
held events not reprocessed for a minute.

Until they are reprocessed, their effect is missing:

- `movements-projection`: the movement is not in the projection, the account's statement leaves it out, and the
  invariant projection-matches-ledger fails.
- `webhooks`: no delivery is created for the event.
- `reconciliation-movements`: the line is missing from the ledger's copy of the rail clearing account, and the
  settlement files whose cut comes after it wait.

The system's health shows the consumer bad. On the local stack, a drill switched on with `make drill-on` has a consumer
refuse events on purpose.

## How to confirm

1. `make events` shows each consumer with the name of its failed topic, and the drills that are on.
2. In Explore, with Prometheus: `max by (consumer) (ledger_events_consumer_failed)`.
3. Why. The worker logs each failed attempt, then the record it sends to the failed topic, with its topic, partition and
   offset. In Explore, with Loki, `{service_name="ledger-worker"} |= "could not apply the record"` and
   `{service_name="ledger-worker"} |= "after its retries"`.
4. Grafana at <http://127.0.0.1:8703>, folder Payments ledger: Events. The panel's System health screen
   (<http://127.0.0.1:8701/health>) shows the consumer's failed events.

## What to do

1. A drill that is on: `make drill-off CONSUMER=<consumer>`, then step 3.
2. Otherwise, fix the cause first:
   - The database did not answer through every retry: once it answers, nothing else is needed.
   - A version of an event this code does not know, which `movements-projection` and `reconciliation-movements` refuse:
     deploy the code that knows it.
   - A defect: fix it in the code and deploy it.
3. Apply the failed events once, through the consumer's inbox:

   ```sh
   make reprocess-failed CONSUMER=<consumer>
   ```

   `<consumer>` is `movements-projection`, `webhooks` or `reconciliation-movements`. It reads the failed topic from where
   the last reprocess stopped to its end now, for two minutes at most; what fails again goes back to the failed topic
   with its new reason. A copy
   changes nothing: the inbox absorbs it.

## How to know it passed

- `max by (consumer) (ledger_events_consumer_failed)` is 0, and the alert resolves at Prometheus's next evaluation.
- The System health screen shows the consumer as Good.
- Once the projection has caught up, `make invariants` ends without an error.
- Events that failed again are back in the failed topic with their new reason, and the alert keeps firing: the cause is
  still there.

## What not to do

- Do not reprocess before the cause is fixed: the events fail again and go back to the failed topic.
- Do not skip the failed events, move the reprocess group's offsets or delete the failed topic: each event there not
  reprocessed yet is one its consumer could not apply.
- Do not leave a drill on, and do not turn the alert off.
