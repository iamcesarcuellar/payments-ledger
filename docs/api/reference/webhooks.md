# Webhooks

[Español](../../es/api/reference/webhooks.md)

Destinations of webhooks, their secrets and deliveries.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/webhooks`](#get-apiv1webhooks) | Lists the organization's webhook destinations |
| [`POST /api/v1/webhooks`](#post-apiv1webhooks) | Creates a webhook destination |
| [`GET /api/v1/webhooks/event-types`](#get-apiv1webhooksevent-types) | Lists the event types a webhook destination may take |
| [`GET /api/v1/webhooks/{webhookId}`](#get-apiv1webhookswebhookid) | Gets a webhook destination |
| [`GET /api/v1/webhooks/{webhookId}/deliveries`](#get-apiv1webhookswebhookiddeliveries) | Lists the deliveries of a webhook destination |
| [`GET /api/v1/webhooks/{webhookId}/deliveries/{deliveryId}`](#get-apiv1webhookswebhookiddeliveriesdeliveryid) | Gets a delivery with its attempts and its event |
| [`POST /api/v1/webhooks/{webhookId}/deliveries/{deliveryId}/resend`](#post-apiv1webhookswebhookiddeliveriesdeliveryidresend) | Resends a delivery by hand |
| [`POST /api/v1/webhooks/{webhookId}/disable`](#post-apiv1webhookswebhookiddisable) | Disables a webhook destination |
| [`POST /api/v1/webhooks/{webhookId}/pause`](#post-apiv1webhookswebhookidpause) | Pauses a webhook destination |
| [`POST /api/v1/webhooks/{webhookId}/resume`](#post-apiv1webhookswebhookidresume) | Resumes a webhook destination |
| [`POST /api/v1/webhooks/{webhookId}/secret`](#post-apiv1webhookswebhookidsecret) | Rotates the secret of a webhook destination |

## `GET /api/v1/webhooks`

**Lists the organization's webhook destinations**

Reads every webhook destination of the organization, newest first, whatever its status, without their secrets.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `webhooks.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The organization's webhook destinations, newest first, without their secrets. |
| `items[].consecutiveFailures` | integer (int32) | How many of its deliveries failed in a row; back to 0 when one is delivered or the destination is resumed. At 3, unless configured otherwise, the system disables it. |
| `items[].createdAt` | string (date-time) | When the webhook destination was created. |
| `items[].createdBy` | string (uuid) | Who created the destination: a member's or an API token's identifier. |
| `items[].createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `items[].description` | string | What the destination is for. |
| `items[].disabledReason` | string | Who disabled the destination; null unless it is disabled. `by_member`: a member or an API token, by hand; `consecutive_failures`: the system, after 3 deliveries in a row failed (unless configured otherwise). |
| `items[].eventTypes` | string[] | The types of event the destination takes, in the order they were named. |
| `items[].id` | string (uuid) | The webhook destination's identifier. |
| `items[].secret` | string | The secret that signs its deliveries, 43 characters of URL-safe Base64. Only in the answer that created the destination or rotated its secret, and left out of every other answer, replays of those answers included. |
| `items[].secretRotatedAt` | string (date-time) | When its secret was last replaced; when the destination was created, if never. |
| `items[].status` | string | Where the destination stands. `active`: events of its types get a delivery to it, and its deliveries are sent; `paused`: events that arrive get no delivery to it, and its pending deliveries wait; `disabled`: events that arrive get no delivery to it, and its pending deliveries ended failed. |
| `items[].statusChangedAt` | string (date-time) | When the destination's status last changed; when it was created, if it never has. |
| `items[].statusChangedBy` | string (uuid) | Who last changed its status: a member's or an API token's identifier, or the nil identifier when the system disabled it; its creator, if it never changed. |
| `items[].statusChangedByKind` | string | The kind of actor `statusChangedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `items[].url` | string | Where the deliveries go: an `http` or `https` URL. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/webhooks"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000166",
      "url": "http://simulator:8080/webhooks/demo-marketplace",
      "description": "Back office of the marketplace in Medellín (the simulator's test receiver)",
      "eventTypes": [
        "payment.accepted",
        "payment.rejected",
        "payment.completed"
      ],
      "status": "active",
      "disabledReason": null,
      "statusChangedAt": "2026-12-02T15:05:00Z",
      "statusChangedBy": "019ac7a0-0000-7000-8000-000000000101",
      "statusChangedByKind": "person",
      "consecutiveFailures": 0,
      "secretRotatedAt": "2026-12-02T15:05:00Z",
      "createdAt": "2026-12-02T15:05:00Z",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person"
    }
  ]
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/webhooks.json) has them whole.

## `POST /api/v1/webhooks`

**Creates a webhook destination**

Creates an active destination: from then on, each event of a type it takes gets one delivery to it while it is active, signed with its secret. Its host is checked again before each attempt, on the addresses it resolves to then. An event may reach it more than once, and events arrive in no particular order. Answers 201 with the destination and its secret, which no other answer shows, and its address in the `Location` header.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `webhooks.manage`; a session or an API token | optional | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `description` | string, required | What the destination is for: 1 to 200 characters once the spaces around it are dropped. |
| `eventTypes` | string[], required | The types of event the destination takes: 1 to 64 named, each one that `GET /api/v1/webhooks/event-types` lists. The spaces around each are dropped, and a type named twice is kept once. |
| `url` | string (uri), required | Where the deliveries go: an absolute `http` or `https` URL of at most 2000 characters, with a host and without user information, a fragment or whitespace; the spaces around it are dropped. Its host must resolve, and only to public addresses, unless it is a receiver a local stack names. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `consecutiveFailures` | integer (int32) | How many of its deliveries failed in a row; back to 0 when one is delivered or the destination is resumed. At 3, unless configured otherwise, the system disables it. |
| `createdAt` | string (date-time) | When the webhook destination was created. |
| `createdBy` | string (uuid) | Who created the destination: a member's or an API token's identifier. |
| `createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `description` | string | What the destination is for. |
| `disabledReason` | string | Who disabled the destination; null unless it is disabled. `by_member`: a member or an API token, by hand; `consecutive_failures`: the system, after 3 deliveries in a row failed (unless configured otherwise). |
| `eventTypes` | string[] | The types of event the destination takes, in the order they were named. |
| `id` | string (uuid) | The webhook destination's identifier. |
| `secret` | string | The secret that signs its deliveries, 43 characters of URL-safe Base64. Only in the answer that created the destination or rotated its secret, and left out of every other answer, replays of those answers included. |
| `secretRotatedAt` | string (date-time) | When its secret was last replaced; when the destination was created, if never. |
| `status` | string | Where the destination stands. `active`: events of its types get a delivery to it, and its deliveries are sent; `paused`: events that arrive get no delivery to it, and its pending deliveries wait; `disabled`: events that arrive get no delivery to it, and its pending deliveries ended failed. |
| `statusChangedAt` | string (date-time) | When the destination's status last changed; when it was created, if it never has. |
| `statusChangedBy` | string (uuid) | Who last changed its status: a member's or an API token's identifier, or the nil identifier when the system disabled it; its creator, if it never changed. |
| `statusChangedByKind` | string | The kind of actor `statusChangedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `url` | string | Where the deliveries go: an `http` or `https` URL. |

**Errors**

Of its own: [`webhook-url-invalid`](../problems.md#webhook-url-invalid) (422), [`webhook-url-not-allowed`](../problems.md#webhook-url-not-allowed) (422), [`webhook-event-type-not-offered`](../problems.md#webhook-event-type-not-offered) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Body, JSON, Credential, Write, Permission, Organization, Key optional.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-webhook-0001' -H 'Content-Type: application/json' "$API/webhooks" \
  --data-binary @- <<'JSON'
{
  "url": "http://simulator:8080/webhooks/reference-examples",
  "description": "Payouts, for the accounting team in Medellín",
  "eventTypes": [
    "payout.requested",
    "payout.cancelled",
    "payout.batched",
    "payout.sent",
    "payout.paid",
    "payout.rejected",
    "payout.returned"
  ]
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000167",
  "url": "http://simulator:8080/webhooks/reference-examples",
  "description": "Payouts, for the accounting team in Medellín",
  "eventTypes": [
    "payout.requested",
    "payout.cancelled",
    "payout.batched"
  ],
  "status": "active",
  "disabledReason": null,
  "statusChangedAt": "2026-12-02T15:17:50Z",
  "statusChangedBy": "019ae000-0000-7000-8000-000000000003",
  "statusChangedByKind": "token",
  "consecutiveFailures": 0,
  "secretRotatedAt": "2026-12-02T15:17:50Z",
  "createdAt": "2026-12-02T15:17:50Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "secret": "EXAMPLE-not-a-real-webhook-secret-200000000"
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/webhooks.json) has them whole.

## `GET /api/v1/webhooks/event-types`

**Lists the event types a webhook destination may take**

Reads the types of event that webhooks offer, each with the version of its schema and its topic: those of payments, their returns, refunds, payouts and reconciliation. Movements, holds and seals are not offered.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `webhooks.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The types of event webhooks offer. |
| `items[].topic` | string | The topic its events are published on, such as `ledger.payments.v1`. |
| `items[].type` | string | The event type's name, such as `payment.completed`. |
| `items[].version` | integer (int32) | The version of its schema. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/webhooks/event-types"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "type": "payment.accepted",
      "version": 1,
      "topic": "ledger.payments.v1"
    },
    {
      "type": "payment.rejected",
      "version": 1,
      "topic": "ledger.payments.v1"
    },
    {
      "type": "payment.completed",
      "version": 1,
      "topic": "ledger.payments.v1"
    }
  ]
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/webhooks.json) has them whole.

## `GET /api/v1/webhooks/{webhookId}`

**Gets a webhook destination**

Reads one webhook destination of the organization, without its secret.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `webhooks.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `webhookId` | path | string (uuid), required | The webhook destination's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `consecutiveFailures` | integer (int32) | How many of its deliveries failed in a row; back to 0 when one is delivered or the destination is resumed. At 3, unless configured otherwise, the system disables it. |
| `createdAt` | string (date-time) | When the webhook destination was created. |
| `createdBy` | string (uuid) | Who created the destination: a member's or an API token's identifier. |
| `createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `description` | string | What the destination is for. |
| `disabledReason` | string | Who disabled the destination; null unless it is disabled. `by_member`: a member or an API token, by hand; `consecutive_failures`: the system, after 3 deliveries in a row failed (unless configured otherwise). |
| `eventTypes` | string[] | The types of event the destination takes, in the order they were named. |
| `id` | string (uuid) | The webhook destination's identifier. |
| `secret` | string | The secret that signs its deliveries, 43 characters of URL-safe Base64. Only in the answer that created the destination or rotated its secret, and left out of every other answer, replays of those answers included. |
| `secretRotatedAt` | string (date-time) | When its secret was last replaced; when the destination was created, if never. |
| `status` | string | Where the destination stands. `active`: events of its types get a delivery to it, and its deliveries are sent; `paused`: events that arrive get no delivery to it, and its pending deliveries wait; `disabled`: events that arrive get no delivery to it, and its pending deliveries ended failed. |
| `statusChangedAt` | string (date-time) | When the destination's status last changed; when it was created, if it never has. |
| `statusChangedBy` | string (uuid) | Who last changed its status: a member's or an API token's identifier, or the nil identifier when the system disabled it; its creator, if it never changed. |
| `statusChangedByKind` | string | The kind of actor `statusChangedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `url` | string | Where the deliveries go: an `http` or `https` URL. |

**Errors**

Of its own: [`webhook-not-found`](../problems.md#webhook-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/webhooks/019ae000-0000-7000-8000-000000000167"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000167",
  "url": "http://simulator:8080/webhooks/reference-examples",
  "description": "Payouts, for the accounting team in Medellín",
  "eventTypes": [
    "payout.requested",
    "payout.cancelled",
    "payout.batched"
  ],
  "status": "active",
  "disabledReason": null,
  "statusChangedAt": "2026-12-02T15:17:50Z",
  "statusChangedBy": "019ae000-0000-7000-8000-000000000003",
  "statusChangedByKind": "token",
  "consecutiveFailures": 0,
  "secretRotatedAt": "2026-12-02T15:17:50Z",
  "createdAt": "2026-12-02T15:17:50Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token"
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/webhooks.json) has them whole.

## `GET /api/v1/webhooks/{webhookId}/deliveries`

**Lists the deliveries of a webhook destination**

Reads the destination's deliveries, newest first, each with its event's identifier and type, its count of attempts and where it stands. A delivery is one event to this destination, created once however often the event arrives.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `webhooks.view`; a session or an API token | not read | by cursor |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `webhookId` | path | string (uuid), required | The webhook destination's identifier. |
| `status` | query | string | Only the deliveries in this status. `pending`: waiting for its next attempt; `delivered`: an attempt was answered with a 2xx status; `failed`: its attempts ran out, an attempt asked for by hand failed, or its destination was disabled while it waited. |
| `cursor` | query | string | The `nextCursor` of the previous page; left out for the first page. |
| `limit` | query | integer (int32) | The page size, from 1 to 200; 50 when left out. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The page's deliveries, newest first. |
| `items[].attemptCount` | integer (int32) | How many attempts it had, those asked for by hand included. |
| `items[].createdAt` | string (date-time) | When the delivery was created. |
| `items[].deliveredAt` | string (date-time) | When an attempt last delivered it; null if none has. It stays when a later attempt fails. |
| `items[].eventId` | string (uuid) | The identifier of the event it carries, sent as `Ledger-Event-Id`: the envelope's `id`. |
| `items[].eventOccurredAt` | string (date-time) | When the event happened: the envelope's `occurredAt`. |
| `items[].eventType` | string | The type of the event, sent as `Ledger-Event-Type`, such as `payment.completed`. |
| `items[].failedAt` | string (date-time) | When it last ended failed; null if it never has. It stays when a later attempt delivers it. |
| `items[].id` | string (uuid) | The delivery's identifier. |
| `items[].lastAttemptAt` | string (date-time) | When its last attempt ended; null before the first. |
| `items[].nextAttemptAt` | string (date-time) | When the sender may take it next; null unless it is pending. |
| `items[].resendRequestedAt` | string (date-time) | When an attempt by hand was asked for, until that attempt is made; null otherwise. |
| `items[].status` | string | Where the delivery stands. `pending`: waiting for its next attempt; `delivered`: an attempt was answered with a 2xx status; `failed`: its attempts ran out, an attempt asked for by hand failed, or its destination was disabled while it waited. |
| `nextCursor` | string | The cursor of the next page, passed back as `cursor`; null on the last page. |

**Errors**

Of its own: [`webhook-not-found`](../problems.md#webhook-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/webhooks/019ae000-0000-7000-8000-000000000166/deliveries?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000168",
      "eventId": "019ae000-0000-7000-8000-000000000169",
      "eventType": "reconciliation_adjustment.rejected",
      "eventOccurredAt": "2026-12-02T15:17:30Z",
      "status": "delivered",
      "attemptCount": 1,
      "nextAttemptAt": null,
      "lastAttemptAt": "2026-12-02T15:17:30Z",
      "deliveredAt": "2026-12-02T15:17:30Z",
      "failedAt": null,
      "resendRequestedAt": null,
      "createdAt": "2026-12-02T15:17:30Z"
    },
    {
      "id": "019ae000-0000-7000-8000-000000000170",
      "eventId": "019ae000-0000-7000-8000-000000000171",
      "eventType": "reconciliation_adjustment.proposed",
      "eventOccurredAt": "2026-12-02T15:17:25Z",
      "status": "delivered",
      "attemptCount": 1,
      "nextAttemptAt": null,
      "lastAttemptAt": "2026-12-02T15:17:25Z",
      "deliveredAt": "2026-12-02T15:17:25Z",
      "failedAt": null,
      "resendRequestedAt": null,
      "createdAt": "2026-12-02T15:17:25Z"
    }
  ],
  "nextCursor": "EXAMPLE-cursor-10"
}
```

## `GET /api/v1/webhooks/{webhookId}/deliveries/{deliveryId}`

**Gets a delivery with its attempts and its event**

Reads one delivery of the destination with every attempt it had, oldest first, and the event it carries.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `webhooks.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `webhookId` | path | string (uuid), required | The webhook destination's identifier. |
| `deliveryId` | path | string (uuid), required | The delivery's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `attempts` | object[] | Every attempt the delivery had, oldest first. |
| `attempts[].durationMs` | integer (int32) | How long the attempt took, in milliseconds; null when it is `unreachable`. |
| `attempts[].error` | string | What went wrong, in English, for `http_error`: the status the destination answered; null otherwise. |
| `attempts[].manual` | boolean | Whether the attempt was asked for by hand, by a resend. |
| `attempts[].number` | integer (int32) | The attempt's number in its delivery, from 1. |
| `attempts[].outcome` | string | How the attempt ended. `delivered`: the destination answered with a 2xx status; `http_error`: it answered with another status; `unreachable`: no answer came, whatever the reason, and the attempt tells nothing more. |
| `attempts[].startedAt` | string (date-time) | When the attempt started. |
| `attempts[].statusCode` | integer (int32) | The HTTP status the destination answered; null when it is `unreachable`. |
| `delivery` | object | The delivery. |
| `delivery.attemptCount` | integer (int32) | How many attempts it had, those asked for by hand included. |
| `delivery.createdAt` | string (date-time) | When the delivery was created. |
| `delivery.deliveredAt` | string (date-time) | When an attempt last delivered it; null if none has. It stays when a later attempt fails. |
| `delivery.eventId` | string (uuid) | The identifier of the event it carries, sent as `Ledger-Event-Id`: the envelope's `id`. |
| `delivery.eventOccurredAt` | string (date-time) | When the event happened: the envelope's `occurredAt`. |
| `delivery.eventType` | string | The type of the event, sent as `Ledger-Event-Type`, such as `payment.completed`. |
| `delivery.failedAt` | string (date-time) | When it last ended failed; null if it never has. It stays when a later attempt delivers it. |
| `delivery.id` | string (uuid) | The delivery's identifier. |
| `delivery.lastAttemptAt` | string (date-time) | When its last attempt ended; null before the first. |
| `delivery.nextAttemptAt` | string (date-time) | When the sender may take it next; null unless it is pending. |
| `delivery.resendRequestedAt` | string (date-time) | When an attempt by hand was asked for, until that attempt is made; null otherwise. |
| `delivery.status` | string | Where the delivery stands. `pending`: waiting for its next attempt; `delivered`: an attempt was answered with a 2xx status; `failed`: its attempts ran out, an attempt asked for by hand failed, or its destination was disabled while it waited. |
| `event` | any | The event the delivery carries, its envelope as JSON: the content of the body each attempt sends, not its exact bytes, which the signature covers. |

**Errors**

Of its own: [`webhook-not-found`](../problems.md#webhook-not-found) (404), [`webhook-delivery-not-found`](../problems.md#webhook-delivery-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/webhooks/019ae000-0000-7000-8000-000000000166/deliveries/019ae000-0000-7000-8000-000000000168"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "delivery": {
    "id": "019ae000-0000-7000-8000-000000000168",
    "eventId": "019ae000-0000-7000-8000-000000000169",
    "eventType": "reconciliation_adjustment.rejected",
    "eventOccurredAt": "2026-12-02T15:17:30Z",
    "status": "delivered",
    "attemptCount": 1,
    "nextAttemptAt": null,
    "lastAttemptAt": "2026-12-02T15:17:30Z",
    "deliveredAt": "2026-12-02T15:17:30Z",
    "failedAt": null,
    "resendRequestedAt": null,
    "createdAt": "2026-12-02T15:17:30Z"
  },
  "attempts": [
    {
      "number": 1,
      "startedAt": "2026-12-02T15:17:30Z",
      "durationMs": 10,
      "statusCode": 200,
      "outcome": "delivered",
      "error": null,
      "manual": false
    }
  ],
  "event": {
    "id": "019ae000-0000-7000-8000-000000000169",
    "type": "reconciliation_adjustment.rejected",
    "schemaVersion": 1,
    "occurredAt": "2026-12-02T15:17:30Z",
    "organizationId": "019ae000-0000-7000-8000-000000000029",
    "key": "019ae000-0000-7000-8000-000000000006",
    "traceparent": "00-0008dddddddddddddddddddddddddddd-0001cccccccccccc-00",
    "data": {
      "adjustmentId": "019ae000-0000-7000-8000-000000000106",
      "differenceId": "019ae000-0000-7000-8000-000000000107",
      "proposedBy": "019ac7a0-0000-7000-8000-000000000103",
      "rejectedBy": "019ac7a0-0000-7000-8000-000000000101"
    }
  }
}
```

## `POST /api/v1/webhooks/{webhookId}/deliveries/{deliveryId}/resend`

**Resends a delivery by hand**

Makes the delivery pending again, whatever it became, for one attempt by hand as soon as the sender takes it. If that attempt fails, the delivery ends failed, with no retries, and counts as one more failure in a row of the destination. When an attempt is out at that moment, the one asked for follows it. Only an active destination's deliveries are resent. Answers 202 with the delivery as it stands, its attempts and its event.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `webhooks.manage`; a session or an API token | optional | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `webhookId` | path | string (uuid), required | The webhook destination's identifier. |
| `deliveryId` | path | string (uuid), required | The delivery's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. |

**Response** (`202`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `attempts` | object[] | Every attempt the delivery had, oldest first. |
| `attempts[].durationMs` | integer (int32) | How long the attempt took, in milliseconds; null when it is `unreachable`. |
| `attempts[].error` | string | What went wrong, in English, for `http_error`: the status the destination answered; null otherwise. |
| `attempts[].manual` | boolean | Whether the attempt was asked for by hand, by a resend. |
| `attempts[].number` | integer (int32) | The attempt's number in its delivery, from 1. |
| `attempts[].outcome` | string | How the attempt ended. `delivered`: the destination answered with a 2xx status; `http_error`: it answered with another status; `unreachable`: no answer came, whatever the reason, and the attempt tells nothing more. |
| `attempts[].startedAt` | string (date-time) | When the attempt started. |
| `attempts[].statusCode` | integer (int32) | The HTTP status the destination answered; null when it is `unreachable`. |
| `delivery` | object | The delivery. |
| `delivery.attemptCount` | integer (int32) | How many attempts it had, those asked for by hand included. |
| `delivery.createdAt` | string (date-time) | When the delivery was created. |
| `delivery.deliveredAt` | string (date-time) | When an attempt last delivered it; null if none has. It stays when a later attempt fails. |
| `delivery.eventId` | string (uuid) | The identifier of the event it carries, sent as `Ledger-Event-Id`: the envelope's `id`. |
| `delivery.eventOccurredAt` | string (date-time) | When the event happened: the envelope's `occurredAt`. |
| `delivery.eventType` | string | The type of the event, sent as `Ledger-Event-Type`, such as `payment.completed`. |
| `delivery.failedAt` | string (date-time) | When it last ended failed; null if it never has. It stays when a later attempt delivers it. |
| `delivery.id` | string (uuid) | The delivery's identifier. |
| `delivery.lastAttemptAt` | string (date-time) | When its last attempt ended; null before the first. |
| `delivery.nextAttemptAt` | string (date-time) | When the sender may take it next; null unless it is pending. |
| `delivery.resendRequestedAt` | string (date-time) | When an attempt by hand was asked for, until that attempt is made; null otherwise. |
| `delivery.status` | string | Where the delivery stands. `pending`: waiting for its next attempt; `delivered`: an attempt was answered with a 2xx status; `failed`: its attempts ran out, an attempt asked for by hand failed, or its destination was disabled while it waited. |
| `event` | any | The event the delivery carries, its envelope as JSON: the content of the body each attempt sends, not its exact bytes, which the signature covers. |

**Errors**

Of its own: [`webhook-not-found`](../problems.md#webhook-not-found) (404), [`webhook-delivery-not-found`](../problems.md#webhook-delivery-not-found) (404), [`webhook-not-active`](../problems.md#webhook-not-active) (409); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Write, Permission, Organization, Key optional.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/webhooks/019ae000-0000-7000-8000-000000000166/deliveries/019ae000-0000-7000-8000-000000000168/resend"
```

```http
HTTP/1.1 202
Content-Type: application/json

{
  "delivery": {
    "id": "019ae000-0000-7000-8000-000000000168",
    "eventId": "019ae000-0000-7000-8000-000000000169",
    "eventType": "reconciliation_adjustment.rejected",
    "eventOccurredAt": "2026-12-02T15:17:30Z",
    "status": "pending",
    "attemptCount": 1,
    "nextAttemptAt": "2026-12-02T15:18:30Z",
    "lastAttemptAt": "2026-12-02T15:17:30Z",
    "deliveredAt": "2026-12-02T15:17:30Z",
    "failedAt": null,
    "resendRequestedAt": "2026-12-02T15:18:30Z",
    "createdAt": "2026-12-02T15:17:30Z"
  },
  "attempts": [
    {
      "number": 1,
      "startedAt": "2026-12-02T15:17:30Z",
      "durationMs": 10,
      "statusCode": 200,
      "outcome": "delivered",
      "error": null,
      "manual": false
    }
  ],
  "event": {
    "id": "019ae000-0000-7000-8000-000000000169",
    "type": "reconciliation_adjustment.rejected",
    "schemaVersion": 1,
    "occurredAt": "2026-12-02T15:17:30Z",
    "organizationId": "019ae000-0000-7000-8000-000000000029",
    "key": "019ae000-0000-7000-8000-000000000006",
    "traceparent": "00-0008dddddddddddddddddddddddddddd-0001cccccccccccc-00",
    "data": {
      "adjustmentId": "019ae000-0000-7000-8000-000000000106",
      "differenceId": "019ae000-0000-7000-8000-000000000107",
      "proposedBy": "019ac7a0-0000-7000-8000-000000000103",
      "rejectedBy": "019ac7a0-0000-7000-8000-000000000101"
    }
  }
}
```

## `POST /api/v1/webhooks/{webhookId}/disable`

**Disables a webhook destination**

Disables a destination by hand: events that arrive while it is disabled get no delivery to it, and every pending delivery ends failed. Disabling a disabled destination answers it as it is.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `webhooks.manage`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `webhookId` | path | string (uuid), required | The webhook destination's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `consecutiveFailures` | integer (int32) | How many of its deliveries failed in a row; back to 0 when one is delivered or the destination is resumed. At 3, unless configured otherwise, the system disables it. |
| `createdAt` | string (date-time) | When the webhook destination was created. |
| `createdBy` | string (uuid) | Who created the destination: a member's or an API token's identifier. |
| `createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `description` | string | What the destination is for. |
| `disabledReason` | string | Who disabled the destination; null unless it is disabled. `by_member`: a member or an API token, by hand; `consecutive_failures`: the system, after 3 deliveries in a row failed (unless configured otherwise). |
| `eventTypes` | string[] | The types of event the destination takes, in the order they were named. |
| `id` | string (uuid) | The webhook destination's identifier. |
| `secret` | string | The secret that signs its deliveries, 43 characters of URL-safe Base64. Only in the answer that created the destination or rotated its secret, and left out of every other answer, replays of those answers included. |
| `secretRotatedAt` | string (date-time) | When its secret was last replaced; when the destination was created, if never. |
| `status` | string | Where the destination stands. `active`: events of its types get a delivery to it, and its deliveries are sent; `paused`: events that arrive get no delivery to it, and its pending deliveries wait; `disabled`: events that arrive get no delivery to it, and its pending deliveries ended failed. |
| `statusChangedAt` | string (date-time) | When the destination's status last changed; when it was created, if it never has. |
| `statusChangedBy` | string (uuid) | Who last changed its status: a member's or an API token's identifier, or the nil identifier when the system disabled it; its creator, if it never changed. |
| `statusChangedByKind` | string | The kind of actor `statusChangedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `url` | string | Where the deliveries go: an `http` or `https` URL. |

**Errors**

Of its own: [`webhook-not-found`](../problems.md#webhook-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/webhooks/019ae000-0000-7000-8000-000000000167/disable"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000167",
  "url": "http://simulator:8080/webhooks/reference-examples",
  "description": "Payouts, for the accounting team in Medellín",
  "eventTypes": [
    "payout.requested",
    "payout.cancelled",
    "payout.batched"
  ],
  "status": "disabled",
  "disabledReason": "by_member",
  "statusChangedAt": "2026-12-02T15:18:15Z",
  "statusChangedBy": "019ae000-0000-7000-8000-000000000003",
  "statusChangedByKind": "token",
  "consecutiveFailures": 0,
  "secretRotatedAt": "2026-12-02T15:18:10Z",
  "createdAt": "2026-12-02T15:17:50Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token"
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/webhooks.json) has them whole.

## `POST /api/v1/webhooks/{webhookId}/pause`

**Pauses a webhook destination**

Pauses an active destination: events that arrive while it is paused get no delivery to it, and its pending deliveries wait, unsent, until it is resumed. Pausing a paused destination answers it as it is; a disabled one is not paused.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `webhooks.manage`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `webhookId` | path | string (uuid), required | The webhook destination's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `consecutiveFailures` | integer (int32) | How many of its deliveries failed in a row; back to 0 when one is delivered or the destination is resumed. At 3, unless configured otherwise, the system disables it. |
| `createdAt` | string (date-time) | When the webhook destination was created. |
| `createdBy` | string (uuid) | Who created the destination: a member's or an API token's identifier. |
| `createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `description` | string | What the destination is for. |
| `disabledReason` | string | Who disabled the destination; null unless it is disabled. `by_member`: a member or an API token, by hand; `consecutive_failures`: the system, after 3 deliveries in a row failed (unless configured otherwise). |
| `eventTypes` | string[] | The types of event the destination takes, in the order they were named. |
| `id` | string (uuid) | The webhook destination's identifier. |
| `secret` | string | The secret that signs its deliveries, 43 characters of URL-safe Base64. Only in the answer that created the destination or rotated its secret, and left out of every other answer, replays of those answers included. |
| `secretRotatedAt` | string (date-time) | When its secret was last replaced; when the destination was created, if never. |
| `status` | string | Where the destination stands. `active`: events of its types get a delivery to it, and its deliveries are sent; `paused`: events that arrive get no delivery to it, and its pending deliveries wait; `disabled`: events that arrive get no delivery to it, and its pending deliveries ended failed. |
| `statusChangedAt` | string (date-time) | When the destination's status last changed; when it was created, if it never has. |
| `statusChangedBy` | string (uuid) | Who last changed its status: a member's or an API token's identifier, or the nil identifier when the system disabled it; its creator, if it never changed. |
| `statusChangedByKind` | string | The kind of actor `statusChangedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `url` | string | Where the deliveries go: an `http` or `https` URL. |

**Errors**

Of its own: [`webhook-not-found`](../problems.md#webhook-not-found) (404), [`webhook-not-active`](../problems.md#webhook-not-active) (409); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/webhooks/019ae000-0000-7000-8000-000000000167/pause"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000167",
  "url": "http://simulator:8080/webhooks/reference-examples",
  "description": "Payouts, for the accounting team in Medellín",
  "eventTypes": [
    "payout.requested",
    "payout.cancelled",
    "payout.batched"
  ],
  "status": "paused",
  "disabledReason": null,
  "statusChangedAt": "2026-12-02T15:18:00Z",
  "statusChangedBy": "019ae000-0000-7000-8000-000000000003",
  "statusChangedByKind": "token",
  "consecutiveFailures": 0,
  "secretRotatedAt": "2026-12-02T15:17:50Z",
  "createdAt": "2026-12-02T15:17:50Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token"
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/webhooks.json) has them whole.

## `POST /api/v1/webhooks/{webhookId}/resume`

**Resumes a webhook destination**

Makes a paused or disabled destination active again, with its count of failed deliveries in a row back at zero: its pending deliveries go out when due, and events that arrived meanwhile get no delivery. Deliveries that ended failed when it was disabled go again only when resent by hand. Resuming an active destination answers it as it is.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `webhooks.manage`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `webhookId` | path | string (uuid), required | The webhook destination's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `consecutiveFailures` | integer (int32) | How many of its deliveries failed in a row; back to 0 when one is delivered or the destination is resumed. At 3, unless configured otherwise, the system disables it. |
| `createdAt` | string (date-time) | When the webhook destination was created. |
| `createdBy` | string (uuid) | Who created the destination: a member's or an API token's identifier. |
| `createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `description` | string | What the destination is for. |
| `disabledReason` | string | Who disabled the destination; null unless it is disabled. `by_member`: a member or an API token, by hand; `consecutive_failures`: the system, after 3 deliveries in a row failed (unless configured otherwise). |
| `eventTypes` | string[] | The types of event the destination takes, in the order they were named. |
| `id` | string (uuid) | The webhook destination's identifier. |
| `secret` | string | The secret that signs its deliveries, 43 characters of URL-safe Base64. Only in the answer that created the destination or rotated its secret, and left out of every other answer, replays of those answers included. |
| `secretRotatedAt` | string (date-time) | When its secret was last replaced; when the destination was created, if never. |
| `status` | string | Where the destination stands. `active`: events of its types get a delivery to it, and its deliveries are sent; `paused`: events that arrive get no delivery to it, and its pending deliveries wait; `disabled`: events that arrive get no delivery to it, and its pending deliveries ended failed. |
| `statusChangedAt` | string (date-time) | When the destination's status last changed; when it was created, if it never has. |
| `statusChangedBy` | string (uuid) | Who last changed its status: a member's or an API token's identifier, or the nil identifier when the system disabled it; its creator, if it never changed. |
| `statusChangedByKind` | string | The kind of actor `statusChangedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `url` | string | Where the deliveries go: an `http` or `https` URL. |

**Errors**

Of its own: [`webhook-not-found`](../problems.md#webhook-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/webhooks/019ae000-0000-7000-8000-000000000167/resume"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000167",
  "url": "http://simulator:8080/webhooks/reference-examples",
  "description": "Payouts, for the accounting team in Medellín",
  "eventTypes": [
    "payout.requested",
    "payout.cancelled",
    "payout.batched"
  ],
  "status": "active",
  "disabledReason": null,
  "statusChangedAt": "2026-12-02T15:18:05Z",
  "statusChangedBy": "019ae000-0000-7000-8000-000000000003",
  "statusChangedByKind": "token",
  "consecutiveFailures": 0,
  "secretRotatedAt": "2026-12-02T15:17:50Z",
  "createdAt": "2026-12-02T15:17:50Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token"
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/webhooks.json) has them whole.

## `POST /api/v1/webhooks/{webhookId}/secret`

**Rotates the secret of a webhook destination**

Replaces the destination's secret with a new one at once: every attempt the sender takes from then on is signed with it, while one it took before may still go out signed with the old one. Answers with the destination and its new secret, which no other answer shows.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `webhooks.manage`; a session or an API token | optional | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `webhookId` | path | string (uuid), required | The webhook destination's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `consecutiveFailures` | integer (int32) | How many of its deliveries failed in a row; back to 0 when one is delivered or the destination is resumed. At 3, unless configured otherwise, the system disables it. |
| `createdAt` | string (date-time) | When the webhook destination was created. |
| `createdBy` | string (uuid) | Who created the destination: a member's or an API token's identifier. |
| `createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `description` | string | What the destination is for. |
| `disabledReason` | string | Who disabled the destination; null unless it is disabled. `by_member`: a member or an API token, by hand; `consecutive_failures`: the system, after 3 deliveries in a row failed (unless configured otherwise). |
| `eventTypes` | string[] | The types of event the destination takes, in the order they were named. |
| `id` | string (uuid) | The webhook destination's identifier. |
| `secret` | string | The secret that signs its deliveries, 43 characters of URL-safe Base64. Only in the answer that created the destination or rotated its secret, and left out of every other answer, replays of those answers included. |
| `secretRotatedAt` | string (date-time) | When its secret was last replaced; when the destination was created, if never. |
| `status` | string | Where the destination stands. `active`: events of its types get a delivery to it, and its deliveries are sent; `paused`: events that arrive get no delivery to it, and its pending deliveries wait; `disabled`: events that arrive get no delivery to it, and its pending deliveries ended failed. |
| `statusChangedAt` | string (date-time) | When the destination's status last changed; when it was created, if it never has. |
| `statusChangedBy` | string (uuid) | Who last changed its status: a member's or an API token's identifier, or the nil identifier when the system disabled it; its creator, if it never changed. |
| `statusChangedByKind` | string | The kind of actor `statusChangedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `url` | string | Where the deliveries go: an `http` or `https` URL. |

**Errors**

Of its own: [`webhook-not-found`](../problems.md#webhook-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Write, Permission, Organization, Key optional.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/webhooks/019ae000-0000-7000-8000-000000000167/secret"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000167",
  "url": "http://simulator:8080/webhooks/reference-examples",
  "description": "Payouts, for the accounting team in Medellín",
  "eventTypes": [
    "payout.requested",
    "payout.cancelled",
    "payout.batched"
  ],
  "status": "active",
  "disabledReason": null,
  "statusChangedAt": "2026-12-02T15:18:05Z",
  "statusChangedBy": "019ae000-0000-7000-8000-000000000003",
  "statusChangedByKind": "token",
  "consecutiveFailures": 0,
  "secretRotatedAt": "2026-12-02T15:18:10Z",
  "createdAt": "2026-12-02T15:17:50Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "secret": "EXAMPLE-not-a-real-webhook-secret-300000000"
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/webhooks.json) has them whole.
