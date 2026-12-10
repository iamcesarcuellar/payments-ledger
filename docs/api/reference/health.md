# Health

[Español](../../es/api/reference/health.md)

The system's health: the outbox, the consumers, the projections and the jobs.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/health`](#get-apiv1health) | Reads the health of the system |

## `GET /api/v1/health`

**Reads the health of the system**

Reads what waits in the outbox now, how far behind each consumer is as last measured, where the movements projection stands, and each background job as last measured. Each part has a state, `ok`, `attention` or `bad`; those of the outbox, the consumers and the jobs come from thresholds that are settings, and a measurement older than the stale threshold is marked as old instead of passing for a figure of now. These figures are counts and ages over every organization, never one organization's data; only the invariants, shown to a caller who may see them, are the organization's own. Answering never waits for Kafka or for the worker.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `events.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `checkedAt` | string (date-time) | When the health was read. |
| `consumers` | object[] | The consumers, as last measured, by name. |
| `consumers[].consumer` | string | The consumer's name. |
| `consumers[].failed` | integer (int64) | How many events wait in its failed topic, not reprocessed yet. |
| `consumers[].lag` | integer (int64) | How many events of its topics it has not committed yet, over all their partitions. |
| `consumers[].measuredAt` | string (date-time) | When the oldest measurement of its partitions was taken. |
| `consumers[].partitions` | object[] | The partitions it reads, by topic and partition number. |
| `consumers[].partitions[].committedOffset` | integer (int64) | The offset the consumer has committed in the partition. |
| `consumers[].partitions[].endOffset` | integer (int64) | The partition's end offset when it was measured. |
| `consumers[].partitions[].lag` | integer (int64) | `endOffset` minus `committedOffset`, never below 0. |
| `consumers[].partitions[].partition` | integer (int32) | The partition's number in the topic, from 0. |
| `consumers[].partitions[].topic` | string | The topic's name. |
| `consumers[].retrying` | integer (int64) | How many events wait in its retry topics. |
| `consumers[].stale` | boolean | Whether its measurement is old: older than `staleAfterSeconds`. |
| `consumers[].state` | string | The consumer's state. `ok`: none of the below; `attention`: its lag reaches `consumerAttentionLag`, or events wait in its retry topics; `bad`: its measurement is old, an event waits in its failed topic, or its lag reaches `consumerBadLag`. |
| `invariants` | object | The organization's invariants, by their last results; null for a caller who may not see invariants. |
| `invariants.evaluatedAt` | string (date-time) | When the latest of those results was evaluated; null before the first evaluation. |
| `invariants.failing` | integer (int64) | How many rules failed at their last evaluation. |
| `invariants.holding` | integer (int64) | How many rules held at their last evaluation. |
| `invariants.notEvaluable` | integer (int64) | How many rules could not be evaluated at their last evaluation. |
| `invariants.notEvaluated` | integer (int64) | How many rules were never evaluated for the organization. |
| `invariants.organizationId` | string (uuid) | The organization's identifier. |
| `invariants.rules` | integer (int32) | How many rules there are: 9. |
| `invariants.state` | string | The state of the organization's invariants. `ok`: every rule holds; `attention`: none fails, but one could not be evaluated, or was never evaluated; `bad`: at least one fails. |
| `jobs` | object[] | The background jobs, as last measured, by name. |
| `jobs[].details` | object | Other counts of the job, by name. |
| `jobs[].enabled` | boolean | Whether the job is switched on. |
| `jobs[].job` | string | The job's name. |
| `jobs[].lastFailedAt` | string (date-time) | When the job last failed; null if it never did. |
| `jobs[].lastFailure` | string | The name of the class of the job's last failure, without its package (an anonymous class keeps it, and a failure with no exception is `Unknown`); null if it never failed. |
| `jobs[].lastSucceededAt` | string (date-time) | When the job last finished well; null if it never did. |
| `jobs[].measuredAt` | string (date-time) | When the job was last measured. |
| `jobs[].oldestPendingAgeSeconds` | number (double) | How long the oldest of them has waited, in seconds to the millisecond; 0 when none waits. |
| `jobs[].oldestPendingAt` | string (date-time) | Since when the oldest of them waits; null when none waits. |
| `jobs[].pending` | integer (int64) | How many items wait for the job. |
| `jobs[].stale` | boolean | Whether the measurement is old: older than `staleAfterSeconds`. |
| `jobs[].state` | string | The job's state. `ok`: none of the below; `attention`: it is switched off, its last run failed, or its oldest pending item has waited, or it has gone without finishing well, for `jobAttentionSeconds`; `bad`: its measurement is old, its oldest pending item has waited `jobBadSeconds`, or, switched on, it has gone that long without finishing well. |
| `outbox` | object | What waits in the outbox, read now. |
| `outbox.measuredAt` | string (date-time) | When the outbox was read: now. |
| `outbox.oldestPendingAgeSeconds` | number (double) | How long the oldest of them has waited, in seconds to the millisecond; 0 when none waits. |
| `outbox.oldestPendingAt` | string (date-time) | When the oldest of them was written; null when none waits. |
| `outbox.pending` | integer (int64) | How many events wait to be published, of every organization. |
| `outbox.stale` | boolean | Always false: the outbox is read now, never from an old measurement. |
| `outbox.state` | string | The outbox's state. `ok`: nothing waits, or the oldest event has waited less than `outboxAttentionSeconds`; `attention`: it has waited at least that long; `bad`: it has waited at least `outboxBadSeconds`. |
| `projections` | object[] | The projections: only `movements`. |
| `projections[].generation` | integer (int32) | How many rebuilds of the projection have started: 0 before the first. |
| `projections[].measuredAt` | string (date-time) | When the projection's state was read: now. |
| `projections[].name` | string | The projection's name; `movements` is the only one. |
| `projections[].rebuildFinishedAt` | string (date-time) | When the last rebuild finished; null while one runs, and before the first. |
| `projections[].rebuildStartedAt` | string (date-time) | When the last rebuild started; null before the first. |
| `projections[].state` | string | The projection's state. `ok`: no rebuild runs; `attention`: a rebuild runs. |
| `projections[].status` | string | Where the projection stands. `ready`: no rebuild runs; `rebuilding`: it is being rebuilt from the start of its topic. |
| `state` | string | The worst of the parts' states, the invariants' included when they are shown. `ok`: every part is ok; `attention`: a part asks for attention and none is bad; `bad`: a part is bad. |
| `thresholds` | object | The thresholds the states are set by, as configured. |
| `thresholds.consumerAttentionLag` | integer (int64) | The lag, in events, from which a consumer asks for attention: 100 unless configured otherwise. |
| `thresholds.consumerBadLag` | integer (int64) | The lag, in events, from which a consumer is bad: 1,000 unless configured otherwise. |
| `thresholds.jobAttentionSeconds` | integer (int64) | How long, in seconds, a job's oldest pending item may wait, or the job go without finishing well, before it asks for attention: 120 unless configured otherwise. |
| `thresholds.jobBadSeconds` | integer (int64) | How long, in seconds, a job's oldest pending item may wait, or a job that is switched on go without finishing well, before it is bad: 600 unless configured otherwise. |
| `thresholds.outboxAttentionSeconds` | integer (int64) | How long the oldest event may wait in the outbox, in seconds, before the outbox asks for attention: 30 unless configured otherwise. |
| `thresholds.outboxBadSeconds` | integer (int64) | How long the oldest event may wait in the outbox, in seconds, before the outbox is bad: 120 unless configured otherwise. |
| `thresholds.staleAfterSeconds` | integer (int64) | How old a measurement may be, in seconds, before it is marked as old: 60 unless configured otherwise. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Permission, Organization.

**Example**

```sh
curl -s -b jar -c jar -H "Organization-Id: $ORG" "$API/health"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "state": "ok",
  "checkedAt": "2026-12-02T15:00:03Z",
  "thresholds": {
    "staleAfterSeconds": 60,
    "outboxAttentionSeconds": 30,
    "outboxBadSeconds": 120,
    "consumerAttentionLag": 100,
    "consumerBadLag": 1000,
    "jobAttentionSeconds": 120,
    "jobBadSeconds": 600
  },
  "outbox": {
    "state": "ok",
    "pending": 0,
    "oldestPendingAt": null,
    "oldestPendingAgeSeconds": 0,
    "measuredAt": "2026-12-02T15:59:59Z",
    "stale": false
  },
  "consumers": [
    {
      "consumer": "movements-projection",
      "state": "ok",
      "lag": 0,
      "retrying": 0,
      "failed": 0,
      "measuredAt": "2026-12-02T15:59:59Z",
      "stale": false,
      "partitions": [
        {
          "topic": "ledger.movements-projection.failed",
          "partition": 0,
          "committedOffset": 0,
          "endOffset": 0,
          "lag": 0
        },
        {
          "topic": "ledger.movements-projection.retry.1",
          "partition": 0,
          "committedOffset": 0,
          "endOffset": 0,
          "lag": 0
        },
        {
          "topic": "ledger.movements-projection.retry.2",
          "partition": 0,
          "committedOffset": 0,
          "endOffset": 0,
          "lag": 0
        }
      ]
    },
    {
      "consumer": "reconciliation-movements",
      "state": "ok",
      "lag": 0,
      "retrying": 0,
      "failed": 0,
      "measuredAt": "2026-12-02T15:59:59Z",
      "stale": false,
      "partitions": [
        {
          "topic": "ledger.movements.v1",
          "partition": 0,
          "committedOffset": 0,
          "endOffset": 0,
          "lag": 0
        },
        {
          "topic": "ledger.movements.v1",
          "partition": 1,
          "committedOffset": 0,
          "endOffset": 0,
          "lag": 0
        },
        {
          "topic": "ledger.movements.v1",
          "partition": 2,
          "committedOffset": 0,
          "endOffset": 0,
          "lag": 0
        }
      ]
    },
    {
      "consumer": "webhooks",
      "state": "ok",
      "lag": 0,
      "retrying": 0,
      "failed": 0,
      "measuredAt": "2026-12-02T15:59:59Z",
      "stale": false,
      "partitions": [
        {
          "topic": "ledger.payments.v1",
          "partition": 0,
          "committedOffset": 0,
          "endOffset": 0,
          "lag": 0
        },
        {
          "topic": "ledger.payments.v1",
          "partition": 1,
          "committedOffset": 0,
          "endOffset": 0,
          "lag": 0
        },
        {
          "topic": "ledger.payments.v1",
          "partition": 2,
          "committedOffset": 0,
          "endOffset": 0,
          "lag": 0
        }
      ]
    }
  ],
  "projections": [
    {
      "name": "movements",
      "state": "ok",
      "status": "ready",
      "generation": 0,
      "rebuildStartedAt": null,
      "rebuildFinishedAt": null,
      "measuredAt": "2026-12-02T15:59:59Z"
    }
  ],
  "jobs": [
    {
      "job": "balance-folding",
      "state": "ok",
      "enabled": true,
      "lastSucceededAt": "2026-12-02T15:59:59Z",
      "lastFailedAt": null,
      "lastFailure": null,
      "pending": 0,
      "oldestPendingAt": null,
      "oldestPendingAgeSeconds": 0,
      "details": {},
      "measuredAt": "2026-12-02T15:59:59Z",
      "stale": false
    },
    {
      "job": "hold-expiry",
      "state": "ok",
      "enabled": true,
      "lastSucceededAt": "2026-12-02T15:59:59Z",
      "lastFailedAt": null,
      "lastFailure": null,
      "pending": 0,
      "oldestPendingAt": null,
      "oldestPendingAgeSeconds": 0,
      "details": {},
      "measuredAt": "2026-12-02T15:59:59Z",
      "stale": false
    },
    {
      "job": "invariant-evaluation",
      "state": "ok",
      "enabled": true,
      "lastSucceededAt": "2026-12-02T15:59:59Z",
      "lastFailedAt": null,
      "lastFailure": null,
      "pending": 0,
      "oldestPendingAt": null,
      "oldestPendingAgeSeconds": 0,
      "details": {},
      "measuredAt": "2026-12-02T15:59:59Z",
      "stale": false
    }
  ],
  "invariants": {
    "organizationId": "019ae000-0000-7000-8000-000000000041",
    "state": "ok",
    "rules": 9,
    "holding": 9,
    "failing": 0,
    "notEvaluable": 0,
    "notEvaluated": 0,
    "evaluatedAt": "2026-12-02T15:00:01Z"
  }
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/health.json) has them whole.
