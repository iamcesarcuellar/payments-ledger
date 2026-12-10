# Movements

[Español](../../es/api/reference/movements.md)

Each line that moved an account, read from the movements projection.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/accounts/{accountId}/movements`](#get-apiv1accountsaccountidmovements) | Lists an account's movements from the movements projection |
| [`GET /api/v1/accounts/{accountId}/movements/summary`](#get-apiv1accountsaccountidmovementssummary) | Summarizes an account's movements in a period |

## `GET /api/v1/accounts/{accountId}/movements`

**Lists an account's movements from the movements projection**

Lists the movements of a posting account of the organization, newest first: each is a line of an entry on the account, with the account's balance on its normal side after it. They come from the movements projection, which follows the ledger's events; `projection` says how up to date it is for the account. GET /entries reads the journal entries themselves.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `entries.view`; a session or an API token | not read | by cursor |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `accountId` | path | string (uuid), required | The account's identifier; the account must be a posting account. |
| `from` | query | string (date-time) | The start of the period, included; it must come before `to`. |
| `to` | query | string (date-time) | The end of the period, excluded. |
| `cursor` | query | string | The `nextCursor` of the previous page; left out for the first page. |
| `limit` | query | integer (int32) | The page size, from 1 to 200; 50 when left out. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `accountId` | string (uuid) | The account's identifier. |
| `currency` | string | The currency, by its ISO 4217 code. |
| `items` | object[] | The page's movements, newest first, the lines of one entry from the last to the first. |
| `items[].amount` | integer (int64) | The line's amount, in the minor unit of its currency. |
| `items[].balanceAfter` | integer (int64) | The account's balance on its normal side just after this movement, in the minor unit of its currency, counted from the movements the projection holds. |
| `items[].currency` | string | The currency, by its ISO 4217 code. |
| `items[].entryId` | string (uuid) | The identifier of the entry the movement is a line of. |
| `items[].entryKind` | string | Why the entry exists. `manual`: recorded by hand through the API; `reversal`: undoes another entry; `hold_capture`: moves the money a hold set aside; `incoming_payment`: credits an incoming payment the simulated instant-payment rail settled; `payment_return`: gives back, through the rail, a payment that could not be applied, or what a returned payment was charged; `payout_request`: takes a payout's money out of its wallet into payouts in transit; `payout_cancellation`: gives back the money of a payout cancelled before any batch; `payout_settlement`: records that the simulated bank paid a payout, from the payout bank account; `payout_rejection`: gives back the money of a payout the bank rejected; `payout_return`: gives back, from the payout bank account, the money of a payout the bank returned after paying it; `reconciliation_adjustment`: settles a difference reconciliation found between the rail's clearing account and its settlement file. |
| `items[].lineNumber` | integer (int32) | The line's number in its entry. |
| `items[].origin` | object | The operation the entry comes from; null for manual entries and reversals. |
| `items[].origin.id` | string (uuid) | The operation's identifier: the hold's, the payment's, the return's, the payout's or the adjustment's. |
| `items[].origin.type` | string | The type of operation, in lowercase words joined by underscores. The API writes these: `hold`: the hold whose capture the entry records; `incoming_payment`: an incoming payment; `payment_return`: the return of an incoming payment; `payout`: a payout by bank batch; `reconciliation_resolution`: the approved adjustment of a reconciliation difference. |
| `items[].recordedAt` | string (date-time) | When the entry was recorded. |
| `items[].reverses` | string (uuid) | The identifier of the entry that the movement's entry undoes; null unless that entry is a reversal. |
| `items[].side` | string | The side of the line. `debit`: raises an asset or expense account and lowers the others; `credit`: raises a liability, equity or income account and lowers the others. |
| `nextCursor` | string | The cursor of the next page, passed back as `cursor`; null on the last page. |
| `normalSide` | string | The side on which the balance grows, set by the type. `debit`: debits raise the balance, for assets and expenses; `credit`: credits raise it, for the other types. |
| `projection` | object | How up to date the movements projection is for the account. |
| `projection.checkedAt` | string (date-time) | When the projection was compared with the ledger. |
| `projection.complete` | boolean | Whether the projection shows every movement the ledger had for the account at `checkedAt`: true when its debits and credits for the account equal the ledger's. |
| `projection.status` | string | The state of the movements projection. `ready`: it follows the ledger's events as they come; `rebuilding`: it was emptied and is being filled again from the first event. |
| `projection.upToDate` | string (date-time) | The projection shows every movement of the account recorded before this instant: the instant of the oldest line it lacks, or `checkedAt` when it lacks none. |

**Errors**

Of its own: [`account-not-found`](../problems.md#account-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/accounts/019ae000-0000-7000-8000-000000000039/movements?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "accountId": "019ae000-0000-7000-8000-000000000039",
  "currency": "COP",
  "normalSide": "credit",
  "items": [
    {
      "entryId": "019ae000-0000-7000-8000-000000000036",
      "lineNumber": 7,
      "entryKind": "incoming_payment",
      "origin": {
        "type": "incoming_payment",
        "id": "019ae000-0000-7000-8000-000000000035"
      },
      "reverses": null,
      "side": "debit",
      "amount": 65700,
      "currency": "COP",
      "recordedAt": "2026-12-02T15:05:00Z",
      "balanceAfter": 215018382
    },
    {
      "entryId": "019ae000-0000-7000-8000-000000000036",
      "lineNumber": 5,
      "entryKind": "incoming_payment",
      "origin": {
        "type": "incoming_payment",
        "id": "019ae000-0000-7000-8000-000000000035"
      },
      "reverses": null,
      "side": "debit",
      "amount": 15686,
      "currency": "COP",
      "recordedAt": "2026-12-02T15:05:00Z",
      "balanceAfter": 215084082
    }
  ],
  "nextCursor": "EXAMPLE-cursor-3",
  "projection": {
    "status": "ready",
    "complete": true,
    "upToDate": "2026-12-02T15:13:25Z",
    "checkedAt": "2026-12-02T15:13:25Z"
  }
}
```

## `GET /api/v1/accounts/{accountId}/movements/summary`

**Summarizes an account's movements in a period**

Summarizes the movements of a posting account of the organization in a period: its balance on its normal side before the period, its debits and credits within it, its balance at the end and how many movements the period holds. The figures come from the movements projection; `projection` says how up to date it is for the account.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `entries.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `accountId` | path | string (uuid), required | The account's identifier; the account must be a posting account. |
| `from` | query | string (date-time) | The start of the period, included; left out, the period starts at the account's first movement. It must come before `to`, or before the time of the request when `to` is left out. |
| `to` | query | string (date-time) | The end of the period, excluded; left out, the period ends at the time of the request. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `accountId` | string (uuid) | The account's identifier. |
| `closingBalance` | integer (int64) | The account's balance on its normal side at the end of the period, in the minor unit of its currency: the opening balance moved by the period's debits and credits. |
| `credits` | integer (int64) | The sum of the account's credit movements in the period, in the minor unit of its currency. |
| `currency` | string | The currency, by its ISO 4217 code. |
| `debits` | integer (int64) | The sum of the account's debit movements in the period, in the minor unit of its currency. |
| `from` | string (date-time) | The start of the period, included; null when the request left it out, and the period starts at the account's first movement. |
| `movements` | integer (int64) | How many movements the period holds. |
| `normalSide` | string | The side on which the balance grows, set by the type. `debit`: debits raise the balance, for assets and expenses; `credit`: credits raise it, for the other types. |
| `openingBalance` | integer (int64) | The account's balance on its normal side before the period, in the minor unit of its currency; 0 when `from` is null. |
| `projection` | object | How up to date the movements projection is for the account. |
| `projection.checkedAt` | string (date-time) | When the projection was compared with the ledger. |
| `projection.complete` | boolean | Whether the projection shows every movement the ledger had for the account at `checkedAt`: true when its debits and credits for the account equal the ledger's. |
| `projection.status` | string | The state of the movements projection. `ready`: it follows the ledger's events as they come; `rebuilding`: it was emptied and is being filled again from the first event. |
| `projection.upToDate` | string (date-time) | The projection shows every movement of the account recorded before this instant: the instant of the oldest line it lacks, or `checkedAt` when it lacks none. |
| `to` | string (date-time) | The end of the period, excluded: the request's `to`, or the time of the request when it left `to` out. |

**Errors**

Of its own: [`account-not-found`](../problems.md#account-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/accounts/019ae000-0000-7000-8000-000000000039/movements/summary"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "accountId": "019ae000-0000-7000-8000-000000000039",
  "currency": "COP",
  "normalSide": "credit",
  "from": null,
  "to": "2026-12-02T15:13:30Z",
  "openingBalance": 0,
  "debits": 319201618,
  "credits": 534220000,
  "closingBalance": 215018382,
  "movements": 33,
  "projection": {
    "status": "ready",
    "complete": true,
    "upToDate": "2026-12-02T15:13:30Z",
    "checkedAt": "2026-12-02T15:13:30Z"
  }
}
```
