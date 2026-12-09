# A lane of the outbox stopped

[Español](../../es/operations/runbooks/outbox-lane-stopped.md)

For whoever operates the product: what the alert below means, how to confirm it, what to do and how to know it passed.

Alerts: `OutboxLaneStopped`

Severity: critical.

## What it means

The relay publishes the outbox in eight lanes: every event of a key falls in the same lane, and one relay at a time
publishes a lane, oldest event first ([ADR 74](../../adr/0074-the-relay-keeps-the-order-of-each-key.md)).
When Kafka refuses an event for good (`RecordTooLargeException`, `RecordBatchTooLargeException`,
`InvalidRecordException` or `SerializationException`), the relay stops that lane at the event: `common.outbox_lanes`
keeps when, which event and why, and the relay logs the stop once, as an error
([ADR 137](../../adr/0137-a-lane-stops-at-an-event-refused-for-good.md)). The alert fires once a lane has been stopped
for a minute.

Until the stop is cleared:

- The other seven lanes go on. The refused event and the events after it in its lane wait in the outbox, unpublished:
  none is lost, and none is skipped.
- The consumers do not see the refused event, and of the events after it they see at most those sent before the lane
  stopped: the movements projection, the webhooks and the ledger's side of reconciliation stop, for the keys of that
  lane.
- The outbox's oldest event keeps ageing, and [the backlog's objective](event-backlog.md) burns.

Errors that may pass (retriable ones, timeouts) and errors of a whole topic or connection (authorization, an unknown
topic) do not stop a lane: they hold back every later event as well.

## How to confirm

1. In Explore, with Prometheus, how many lanes are stopped, and what waits in the outbox:

   ```
   max(ledger_events_outbox_lanes_stopped)
   max(ledger_events_outbox_pending)
   max(ledger_events_outbox_oldest_age_seconds)
   ```

2. The relay's error names the event, its lane and the reason. In Explore, with Loki,
   `{service_name="ledger-api"} |= "for good"`; or from the API's container:

   ```sh
   docker compose logs api | grep "for good"
   ```

3. Grafana at <http://127.0.0.1:8703>, folder Payments ledger: Events. The panel's System health screen
   (<http://127.0.0.1:8701/health>) shows the outbox's oldest event ageing.

## What to do

1. Read the class of the refusal in the log line; Kafka's message is in `common.outbox_lanes.stopped_reason`.
2. Fix the cause first.
   - **A record too large** (`RecordTooLargeException`, `RecordBatchTooLargeException`): the event is larger than the
     relay's producer, the broker or the event's topic takes. The producer sends records of up to 1 MB. The broker takes
     up to its `message.max.bytes`, Kafka's default unless its settings say otherwise; a topic, up to its own
     `max.message.bytes` when it overrides the broker's. The settings every topic overrides, read with Kafka's own tool
     on a small heap (it shares the broker's container and its memory limit):

     ```sh
     docker compose exec --env KAFKA_HEAP_OPTS=-Xmx128m kafka /opt/kafka/bin/kafka-configs.sh \
       --bootstrap-server localhost:9092 --entity-type topics --describe
     ```

     A topic's limit under the producer's is raised to 1048588 bytes, above the producer's 1 MB:

     ```sh
     docker compose exec --env KAFKA_HEAP_OPTS=-Xmx128m kafka /opt/kafka/bin/kafka-configs.sh \
       --bootstrap-server localhost:9092 --entity-type topics --entity-name <topic> \
       --alter --add-config max.message.bytes=1048588
     ```

     A broker's limit under the producer's is raised in the broker's settings. With no limit under the producer's, the
     event itself is too large: the product wrote an event it should not have, a defect that is fixed in the code and
     deployed before the stop is cleared.
   - **An invalid record or a serialization error** (`InvalidRecordException`, `SerializationException`): a record Kafka
     will never take; fix its cause first.
3. Clear the stop with the statement [ADR 137](../../adr/0137-a-lane-stops-at-an-event-refused-for-good.md)
   describes: the stopped lane's three columns back to NULL. Take the lane and the event from the log line, open psql in
   the database's container, and run it:

   ```sh
   docker compose exec postgres psql --username=ledger --dbname=ledger
   ```

   ```sql
   UPDATE common.outbox_lanes
   SET stopped_at = NULL, stopped_by_event = NULL, stopped_reason = NULL
   WHERE lane = <lane> AND stopped_by_event = '<event id>';
   ```

   It answers `UPDATE 1`. `UPDATE 0` means the lane is no longer stopped at that event: read the log again before
   anything else.
4. The relay claims the lane in a later round and publishes it from the refused event, in order.

## How to know it passed

- `max(ledger_events_outbox_lanes_stopped)` is 0, and the alert resolves at Prometheus's next evaluation.
- The relay logs no new stop. A new stop at the same event means the cause is still there.
- What waits in the outbox falls, and its oldest event is under 30 seconds old: the System health screen shows the
  outbox as Good, and each consumer's lag falling.
- Once they have caught up, `make invariants` ends without an error.

## What not to do

- Do not clear the stop before the cause is fixed: the relay sends the lane again, Kafka refuses the same event again,
  and later events of the same key, sent in that round, may reach the topic ahead of it
  ([ADR 87](../../adr/0087-the-relays-producer-never-gives-up-a-send-a-round-waits-for.md)).
- Do not delete the refused event, mark it published or change it: a fact would be lost for every consumer, and the
  projections would no longer match the ledger.
- Change nothing else by SQL: the statement above, for that lane and that event, is the only change.
- Do not delete or recreate a topic, and do not turn the alert off while a lane is stopped.
