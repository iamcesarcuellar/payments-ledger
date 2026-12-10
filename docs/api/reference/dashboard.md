# Dashboard

[Español](../../es/api/reference/dashboard.md)

What asks for attention, and the activity of recent periods.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/attention`](#get-apiv1attention) | Lists what asks for attention in the organization |
| [`GET /api/v1/movements/activity`](#get-apiv1movementsactivity) | Reads the organization's activity by period, hour and day |

## `GET /api/v1/attention`

**Lists what asks for attention in the organization**

Reads, from each module the caller may see, what asks for attention now: open reconciliation differences and adjustments that wait for a decision, late payouts, disabled webhook destinations and failed deliveries, failing invariants, entries that wait for a seal longer than a margin, and API tokens about to expire. What the caller may not see is neither read nor answered. Each item says how many and, when it has one, its oldest or soonest instant.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `dashboard.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `asOf` | string (date-time) | When the items were read. |
| `items` | object[] | The items, in the order of `kind`. |
| `items[].canApprove` | integer (int64) | How many of the adjustments that wait the caller may approve: none they proposed, nor one an API token they created proposed; 0 for a caller who may not approve adjustments. Null for the other kinds. |
| `items[].count` | integer (int64) | How many there are; 0 when there are none. |
| `items[].kind` | string | What the item counts. An item appears only to a caller who may see what it is about, even when its count is 0, and the two reconciliation items only when the organization takes part in reconciliation. `differences_open`: reconciliation differences still open; `adjustments_pending`: adjustments that wait for a decision; `payouts_late`: payouts still requested, batched or sent that were requested before the cutoff before the last one that has passed; `webhook_destinations_disabled`: webhook destinations that are disabled; `webhook_deliveries_failed`: webhook deliveries that failed; `invariants_failing`: invariants whose last result fails; `entries_waiting_for_seal`: entries that no seal holds yet, recorded more than a margin ago (1 minute unless configured otherwise); `tokens_expiring`: API tokens, not revoked, that expire within 7 days unless configured otherwise. |
| `items[].since` | string (date-time) | When the oldest open difference was opened, the oldest late payout was requested, the oldest waiting entry was recorded, or the first of the tokens expires. Null for the other kinds, and when the count is 0. |
| `organizationId` | string (uuid) | The organization's identifier. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/attention"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "organizationId": "019ae000-0000-7000-8000-000000000029",
  "asOf": "2026-12-02T15:19:35Z",
  "items": [
    {
      "kind": "differences_open",
      "count": 2,
      "since": "2026-12-02T15:05:00Z",
      "canApprove": null
    },
    {
      "kind": "adjustments_pending",
      "count": 0,
      "since": null,
      "canApprove": 0
    },
    {
      "kind": "payouts_late",
      "count": 0,
      "since": null,
      "canApprove": null
    }
  ]
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/dashboard.json) has them whole.

## `GET /api/v1/movements/activity`

**Reads the organization's activity by period, hour and day**

Reads, from the movements projection in one snapshot, what moved in each currency today, in the last 7 days and in the last 30 days, with a series by hour of the last 24 hours and by day of the last 30 days, in the time zone of the product's cutoffs. For each period, hour and day, it counts and adds up the payments received, returns, refunds, payouts requested and paid, and fees charged, and adds up the fees taken back, income, expenses and their result. The answer also says how far behind the ledger the projection is. Currencies are never added together.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `dashboard.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `asOf` | string (date-time) | When the activity was read: the end of every period. |
| `currencies` | string[] | The currencies the organization has posting accounts in, by currency code. |
| `daily` | object[] | The days of the last 30 in `timeZone`, today included, oldest first, from the day of the organization's first movement when that is later; empty when it has none. |
| `daily[].currencies` | object | The activity of each currency that moved in the hour or the day, by currency code; empty when nothing moved. |
| `daily[].from` | string (date-time) | When the hour or the day starts: on the hour, or at the start of a day in `timeZone`. |
| `hourly` | object[] | The hours of the last 24, oldest first, from the hour of the organization's first movement when that is later; empty when it has none. |
| `hourly[].currencies` | object | The activity of each currency that moved in the hour or the day, by currency code; empty when nothing moved. |
| `hourly[].from` | string (date-time) | When the hour or the day starts: on the hour, or at the start of a day in `timeZone`. |
| `organizationId` | string (uuid) | The organization's identifier. |
| `periods` | object[] | The three periods, in this order: `today`, `last_7_days` and `last_30_days`. |
| `periods[].currencies` | object | The activity of each currency that moved in the period, by currency code; empty when nothing moved. |
| `periods[].from` | string (date-time) | The start of the period, included: the start of a day in `timeZone`. |
| `periods[].name` | string | Which period it is, each counting today in `timeZone`. `today`: since the start of today; `last_7_days`: since the start of the day 6 days ago; `last_30_days`: since the start of the day 29 days ago. |
| `periods[].to` | string (date-time) | The end of the period: when the activity was read. |
| `projection` | object | How far behind the ledger the movements projection is. |
| `projection.consumerLag` | integer (int64) | How many events of the movements topic the projection's consumer has not committed yet, over all its partitions and for every organization, as last measured; 0 when it was never measured. |
| `projection.lagMeasuredAt` | string (date-time) | When the oldest of those measurements was taken; null when the lag was never measured. |
| `projection.missingLines` | integer (int64) | How many of the organization's ledger lines the projection does not show yet. |
| `projection.upToDate` | string (date-time) | Until when the projection shows every line of the organization: the instant of the oldest entry it lacks a line of, or when the activity was read if it lacks none. |
| `timeZone` | string | The time zone of the periods and the days, as an IANA name: America/Bogota unless configured otherwise. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/movements/activity"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "organizationId": "019ae000-0000-7000-8000-000000000029",
  "timeZone": "America/Bogota",
  "asOf": "2026-12-02T15:19:40Z",
  "projection": {
    "consumerLag": 0,
    "lagMeasuredAt": "2026-12-02T15:59:59Z",
    "missingLines": 0,
    "upToDate": "2026-12-02T15:19:40Z"
  },
  "currencies": [
    "COP",
    "USD"
  ],
  "periods": [
    {
      "name": "today",
      "from": "2026-12-02T05:00:00Z",
      "to": "2026-12-02T15:19:40Z",
      "currencies": {
        "COP": {
          "paymentsReceived": {
            "count": 12,
            "amount": 61520000
          },
          "returns": {
            "count": 2,
            "amount": 15690000
          },
          "refunds": {
            "count": 2,
            "amount": 3500000
          },
          "payoutsRequested": {
            "count": 6,
            "amount": 125000000
          },
          "payoutsPaid": {
            "count": 4,
            "amount": 102000000
          },
          "fees": {
            "count": 12,
            "amount": 881340
          },
          "feesUndone": 248280,
          "income": 633060,
          "expenses": 0,
          "result": 633060
        }
      }
    },
    {
      "name": "last_7_days",
      "from": "2026-11-26T05:00:00Z",
      "to": "2026-12-02T15:19:40Z",
      "currencies": {
        "COP": {
          "paymentsReceived": {
            "count": 12,
            "amount": 61520000
          },
          "returns": {
            "count": 2,
            "amount": 15690000
          },
          "refunds": {
            "count": 2,
            "amount": 3500000
          },
          "payoutsRequested": {
            "count": 6,
            "amount": 125000000
          },
          "payoutsPaid": {
            "count": 4,
            "amount": 102000000
          },
          "fees": {
            "count": 12,
            "amount": 881340
          },
          "feesUndone": 248280,
          "income": 633060,
          "expenses": 0,
          "result": 633060
        }
      }
    },
    {
      "name": "last_30_days",
      "from": "2026-11-03T05:00:00Z",
      "to": "2026-12-02T15:19:40Z",
      "currencies": {
        "COP": {
          "paymentsReceived": {
            "count": 12,
            "amount": 61520000
          },
          "returns": {
            "count": 2,
            "amount": 15690000
          },
          "refunds": {
            "count": 2,
            "amount": 3500000
          },
          "payoutsRequested": {
            "count": 6,
            "amount": 125000000
          },
          "payoutsPaid": {
            "count": 4,
            "amount": 102000000
          },
          "fees": {
            "count": 12,
            "amount": 881340
          },
          "feesUndone": 248280,
          "income": 633060,
          "expenses": 0,
          "result": 633060
        }
      }
    }
  ],
  "hourly": [
    {
      "from": "2026-12-02T15:00:00Z",
      "currencies": {
        "COP": {
          "paymentsReceived": {
            "count": 12,
            "amount": 61520000
          },
          "returns": {
            "count": 2,
            "amount": 15690000
          },
          "refunds": {
            "count": 2,
            "amount": 3500000
          },
          "payoutsRequested": {
            "count": 6,
            "amount": 125000000
          },
          "payoutsPaid": {
            "count": 4,
            "amount": 102000000
          },
          "fees": {
            "count": 12,
            "amount": 881340
          },
          "feesUndone": 248280,
          "income": 633060,
          "expenses": 0,
          "result": 633060
        }
      }
    }
  ],
  "daily": [
    {
      "from": "2026-12-02T05:00:00Z",
      "currencies": {
        "COP": {
          "paymentsReceived": {
            "count": 12,
            "amount": 61520000
          },
          "returns": {
            "count": 2,
            "amount": 15690000
          },
          "refunds": {
            "count": 2,
            "amount": 3500000
          },
          "payoutsRequested": {
            "count": 6,
            "amount": 125000000
          },
          "payoutsPaid": {
            "count": 4,
            "amount": 102000000
          },
          "fees": {
            "count": 12,
            "amount": 881340
          },
          "feesUndone": 248280,
          "income": 633060,
          "expenses": 0,
          "result": 633060
        }
      }
    }
  ]
}
```
