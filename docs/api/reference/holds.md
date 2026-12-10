# Holds

[Español](../../es/api/reference/holds.md)

Holds that set money apart: placed, captured, released or expired.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/holds`](#get-apiv1holds) | Lists the organization's holds |
| [`POST /api/v1/holds`](#post-apiv1holds) | Places a hold on an account |
| [`GET /api/v1/holds/{holdId}`](#get-apiv1holdsholdid) | Reads a hold |
| [`POST /api/v1/holds/{holdId}/capture`](#post-apiv1holdsholdidcapture) | Captures a hold |
| [`POST /api/v1/holds/{holdId}/release`](#post-apiv1holdsholdidrelease) | Releases a hold |

## `GET /api/v1/holds`

**Lists the organization's holds**

Reads the organization's holds, whatever their status, each with the account it is on as that account is now.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `holds.view`; a session or an API token | not read | by cursor |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `accountId` | query | string (uuid) | Only the holds on this account; holds on every account when left out. |
| `status` | query | string | Only the holds with this status; every status when left out. `active`: it still sets its amount aside; `captured`: an entry took part or all of it, and the rest is available again; `released`: its whole amount is available again; `expired`: its expiry came first, and its whole amount is available again. |
| `cursor` | query | string | The `nextCursor` of the previous page; left out for the first page. |
| `limit` | query | integer (int32) | The page size, from 1 to 200; 50 when left out. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The page's holds, newest first. |
| `items[].account` | object | The account the hold is on, as it is now. |
| `items[].account.code` | string | The account's code in the chart of accounts. |
| `items[].account.id` | string (uuid) | The account's identifier. |
| `items[].account.name` | string | The account's name in the chart of accounts. |
| `items[].account.origin` | string | Who manages the account. `system`: the system's catalogue of accounts; `custom`: the organization, which created it; `wallet`: a wallet, which opened it. |
| `items[].account.purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `items[].account.walletId` | string (uuid) | The wallet's identifier when the account is a wallet's; null otherwise. |
| `items[].amount` | integer (int64) | What the hold sets aside, in the minor unit of its currency. |
| `items[].captureEntryId` | string (uuid) | The identifier of the capture's entry, of kind `hold_capture`; null unless the hold is captured. |
| `items[].capturedAmount` | integer (int64) | What the capture took out of the account, in the minor unit of its currency; 0 unless the hold is captured. |
| `items[].createdAt` | string (date-time) | When the hold was created. |
| `items[].createdBy` | string (uuid) | Who placed the hold: a member's identifier, an API token's, or the nil UUID for the system. |
| `items[].createdByKind` | string | The kind of actor that placed the hold. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the system itself, such as a scheduled job or an answer of the simulated instant-payment rail. |
| `items[].currency` | string | The currency, by its ISO 4217 code. |
| `items[].description` | string | What the hold is for. |
| `items[].expiresAt` | string (date-time) | When the hold expires, from 1 minute to 30 days after it was placed; from then on it can no longer be captured. |
| `items[].id` | string (uuid) | The hold's identifier. |
| `items[].origin` | object | The operation that placed the hold: type `incoming_payment` for a payment's release schedule, `payment_return` for a return, or `payment_refund` for a refund. Null for a hold placed through the holds endpoints. |
| `items[].origin.id` | string (uuid) | The operation's identifier: the hold's, the payment's, the return's, the refund's, the payout's or the adjustment's. |
| `items[].origin.type` | string | The type of operation, in lowercase words joined by underscores. The API writes these: `hold`: the hold whose capture the entry records; `incoming_payment`: an incoming payment; `payment_return`: the return of an incoming payment; `payment_refund`: the refund of part or all of an incoming payment, which only holds come from; `payout`: a payout by bank batch; `reconciliation_resolution`: the approved adjustment of a reconciliation difference. |
| `items[].releasedAmount` | integer (int64) | What became available again, in the minor unit of its currency: 0 while the hold is active, the amount minus the captured amount after a capture, and the whole amount once released or expired. |
| `items[].resolvedAt` | string (date-time) | When the hold was captured, released or expired; null while it is active. |
| `items[].resolvedBy` | string (uuid) | Who captured or released the hold, in the form of `createdBy`; null while the hold is active, and for a hold that expired. |
| `items[].resolvedByKind` | string | The kind of actor that captured or released the hold, with the values of `createdByKind`; null when `resolvedBy` is. |
| `items[].status` | string | Where the hold stands. `active`: it still sets its amount aside; `captured`: an entry took part or all of it, and the rest is available again; `released`: its whole amount is available again; `expired`: its expiry came first, and its whole amount is available again. |
| `nextCursor` | string | The cursor of the next page, passed back as `cursor`; null on the last page. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/holds?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000042",
      "status": "active",
      "account": {
        "id": "019ae000-0000-7000-8000-000000000034",
        "code": "2200.0000002",
        "name": "Café Demo Manila",
        "origin": "wallet",
        "purpose": null,
        "walletId": "019ae000-0000-7000-8000-000000000043"
      },
      "currency": "COP",
      "amount": 6500000,
      "capturedAmount": 0,
      "releasedAmount": 0,
      "description": "Flowers for the café, ordered from Flores Demo Santa Elena",
      "createdAt": "2026-12-02T15:13:35Z",
      "createdBy": "019ae000-0000-7000-8000-000000000003",
      "createdByKind": "token",
      "expiresAt": "2026-12-04T15:13:35Z",
      "resolvedAt": null,
      "resolvedBy": null,
      "resolvedByKind": null,
      "captureEntryId": null,
      "origin": null
    },
    {
      "id": "019ae000-0000-7000-8000-000000000044",
      "status": "active",
      "account": {
        "id": "019ae000-0000-7000-8000-000000000034",
        "code": "2200.0000002",
        "name": "Café Demo Manila",
        "origin": "wallet",
        "purpose": null,
        "walletId": "019ae000-0000-7000-8000-000000000043"
      },
      "currency": "COP",
      "amount": 964547,
      "capturedAmount": 0,
      "releasedAmount": 0,
      "description": "Release schedule of the incoming payment 019ae000-0000-7000-8000-000000000045",
      "createdAt": "2026-12-02T15:05:00Z",
      "createdBy": "019ae000-0000-7000-8000-000000000038",
      "createdByKind": "system",
      "expiresAt": "2026-12-09T15:05:00Z",
      "resolvedAt": null,
      "resolvedBy": null,
      "resolvedByKind": null,
      "captureEntryId": null,
      "origin": {
        "type": "incoming_payment",
        "id": "019ae000-0000-7000-8000-000000000046"
      }
    }
  ],
  "nextCursor": "EXAMPLE-cursor-2"
}
```

## `POST /api/v1/holds`

**Places a hold on an account**

Sets an amount aside on an active posting account that may not go negative, in the account's currency. The account's balance stays the same and its available balance goes down by the amount, until the hold is captured, released or expires. No entry is recorded. Answers 201 with the created hold.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `holds.manage`; a session or an API token | required | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string, required | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. Required: a request without it is answered 400 idempotency-key-required. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `accountId` | string (uuid), required | The account to set the amount aside on: an active posting account of the organization that may not go negative. |
| `amount` | integer (int64), required | The amount to set aside, in the minor unit of its currency: from 1 to 999,999,999,999,999, and at most the account's available balance. |
| `currency` | string, required | The currency, by its ISO 4217 code. It must be the account's; lower-case letters are taken as capitals. |
| `description` | string, required | What the hold is for, from 1 to 200 characters; spaces at either end are removed. |
| `expiresIn` | integer (int64) | How long the hold lasts before it expires, in seconds: from 60 (1 minute) to 2,592,000 (30 days); 604,800 (7 days) when left out. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `account` | object | The account the hold is on, as it is now. |
| `account.code` | string | The account's code in the chart of accounts. |
| `account.id` | string (uuid) | The account's identifier. |
| `account.name` | string | The account's name in the chart of accounts. |
| `account.origin` | string | Who manages the account. `system`: the system's catalogue of accounts; `custom`: the organization, which created it; `wallet`: a wallet, which opened it. |
| `account.purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `account.walletId` | string (uuid) | The wallet's identifier when the account is a wallet's; null otherwise. |
| `amount` | integer (int64) | What the hold sets aside, in the minor unit of its currency. |
| `captureEntryId` | string (uuid) | The identifier of the capture's entry, of kind `hold_capture`; null unless the hold is captured. |
| `capturedAmount` | integer (int64) | What the capture took out of the account, in the minor unit of its currency; 0 unless the hold is captured. |
| `createdAt` | string (date-time) | When the hold was created. |
| `createdBy` | string (uuid) | Who placed the hold: a member's identifier, an API token's, or the nil UUID for the system. |
| `createdByKind` | string | The kind of actor that placed the hold. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the system itself, such as a scheduled job or an answer of the simulated instant-payment rail. |
| `currency` | string | The currency, by its ISO 4217 code. |
| `description` | string | What the hold is for. |
| `expiresAt` | string (date-time) | When the hold expires, from 1 minute to 30 days after it was placed; from then on it can no longer be captured. |
| `id` | string (uuid) | The hold's identifier. |
| `origin` | object | The operation that placed the hold: type `incoming_payment` for a payment's release schedule, `payment_return` for a return, or `payment_refund` for a refund. Null for a hold placed through the holds endpoints. |
| `origin.id` | string (uuid) | The operation's identifier: the hold's, the payment's, the return's, the refund's, the payout's or the adjustment's. |
| `origin.type` | string | The type of operation, in lowercase words joined by underscores. The API writes these: `hold`: the hold whose capture the entry records; `incoming_payment`: an incoming payment; `payment_return`: the return of an incoming payment; `payment_refund`: the refund of part or all of an incoming payment, which only holds come from; `payout`: a payout by bank batch; `reconciliation_resolution`: the approved adjustment of a reconciliation difference. |
| `releasedAmount` | integer (int64) | What became available again, in the minor unit of its currency: 0 while the hold is active, the amount minus the captured amount after a capture, and the whole amount once released or expired. |
| `resolvedAt` | string (date-time) | When the hold was captured, released or expired; null while it is active. |
| `resolvedBy` | string (uuid) | Who captured or released the hold, in the form of `createdBy`; null while the hold is active, and for a hold that expired. |
| `resolvedByKind` | string | The kind of actor that captured or released the hold, with the values of `createdByKind`; null when `resolvedBy` is. |
| `status` | string | Where the hold stands. `active`: it still sets its amount aside; `captured`: an entry took part or all of it, and the rest is available again; `released`: its whole amount is available again; `expired`: its expiry came first, and its whole amount is available again. |

**Errors**

Of its own: [`unknown-account`](../problems.md#unknown-account) (422), [`account-takes-no-holds`](../problems.md#account-takes-no-holds) (422), [`amount-out-of-range`](../problems.md#amount-out-of-range) (422), [`currency-mismatch`](../problems.md#currency-mismatch) (422), [`hold-expiry-out-of-range`](../problems.md#hold-expiry-out-of-range) (422), [`insufficient-available-funds`](../problems.md#insufficient-available-funds) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Body, JSON, Credential, Write, Permission, Organization, Key required.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-hold-0001' -H 'Content-Type: application/json' "$API/holds" \
  --data-binary @- <<'JSON'
{
  "accountId": "019ae000-0000-7000-8000-000000000034",
  "amount": 6500000,
  "currency": "COP",
  "description": "Flowers for the café, ordered from Flores Demo Santa Elena",
  "expiresIn": 172800
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000042",
  "status": "active",
  "account": {
    "id": "019ae000-0000-7000-8000-000000000034",
    "code": "2200.0000002",
    "name": "Café Demo Manila",
    "origin": "wallet",
    "purpose": null,
    "walletId": "019ae000-0000-7000-8000-000000000043"
  },
  "currency": "COP",
  "amount": 6500000,
  "capturedAmount": 0,
  "releasedAmount": 0,
  "description": "Flowers for the café, ordered from Flores Demo Santa Elena",
  "createdAt": "2026-12-02T15:13:35Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "expiresAt": "2026-12-04T15:13:35Z",
  "resolvedAt": null,
  "resolvedBy": null,
  "resolvedByKind": null,
  "captureEntryId": null,
  "origin": null
}
```

## `GET /api/v1/holds/{holdId}`

**Reads a hold**

Reads one hold of the organization, with the account it is on as that account is now and, once the hold is resolved, when and by whom.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `holds.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `holdId` | path | string (uuid), required | The hold's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `account` | object | The account the hold is on, as it is now. |
| `account.code` | string | The account's code in the chart of accounts. |
| `account.id` | string (uuid) | The account's identifier. |
| `account.name` | string | The account's name in the chart of accounts. |
| `account.origin` | string | Who manages the account. `system`: the system's catalogue of accounts; `custom`: the organization, which created it; `wallet`: a wallet, which opened it. |
| `account.purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `account.walletId` | string (uuid) | The wallet's identifier when the account is a wallet's; null otherwise. |
| `amount` | integer (int64) | What the hold sets aside, in the minor unit of its currency. |
| `captureEntryId` | string (uuid) | The identifier of the capture's entry, of kind `hold_capture`; null unless the hold is captured. |
| `capturedAmount` | integer (int64) | What the capture took out of the account, in the minor unit of its currency; 0 unless the hold is captured. |
| `createdAt` | string (date-time) | When the hold was created. |
| `createdBy` | string (uuid) | Who placed the hold: a member's identifier, an API token's, or the nil UUID for the system. |
| `createdByKind` | string | The kind of actor that placed the hold. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the system itself, such as a scheduled job or an answer of the simulated instant-payment rail. |
| `currency` | string | The currency, by its ISO 4217 code. |
| `description` | string | What the hold is for. |
| `expiresAt` | string (date-time) | When the hold expires, from 1 minute to 30 days after it was placed; from then on it can no longer be captured. |
| `id` | string (uuid) | The hold's identifier. |
| `origin` | object | The operation that placed the hold: type `incoming_payment` for a payment's release schedule, `payment_return` for a return, or `payment_refund` for a refund. Null for a hold placed through the holds endpoints. |
| `origin.id` | string (uuid) | The operation's identifier: the hold's, the payment's, the return's, the refund's, the payout's or the adjustment's. |
| `origin.type` | string | The type of operation, in lowercase words joined by underscores. The API writes these: `hold`: the hold whose capture the entry records; `incoming_payment`: an incoming payment; `payment_return`: the return of an incoming payment; `payment_refund`: the refund of part or all of an incoming payment, which only holds come from; `payout`: a payout by bank batch; `reconciliation_resolution`: the approved adjustment of a reconciliation difference. |
| `releasedAmount` | integer (int64) | What became available again, in the minor unit of its currency: 0 while the hold is active, the amount minus the captured amount after a capture, and the whole amount once released or expired. |
| `resolvedAt` | string (date-time) | When the hold was captured, released or expired; null while it is active. |
| `resolvedBy` | string (uuid) | Who captured or released the hold, in the form of `createdBy`; null while the hold is active, and for a hold that expired. |
| `resolvedByKind` | string | The kind of actor that captured or released the hold, with the values of `createdByKind`; null when `resolvedBy` is. |
| `status` | string | Where the hold stands. `active`: it still sets its amount aside; `captured`: an entry took part or all of it, and the rest is available again; `released`: its whole amount is available again; `expired`: its expiry came first, and its whole amount is available again. |

**Errors**

Of its own: [`hold-not-found`](../problems.md#hold-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/holds/019ae000-0000-7000-8000-000000000042"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000042",
  "status": "active",
  "account": {
    "id": "019ae000-0000-7000-8000-000000000034",
    "code": "2200.0000002",
    "name": "Café Demo Manila",
    "origin": "wallet",
    "purpose": null,
    "walletId": "019ae000-0000-7000-8000-000000000043"
  },
  "currency": "COP",
  "amount": 6500000,
  "capturedAmount": 0,
  "releasedAmount": 0,
  "description": "Flowers for the café, ordered from Flores Demo Santa Elena",
  "createdAt": "2026-12-02T15:13:35Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "expiresAt": "2026-12-04T15:13:35Z",
  "resolvedAt": null,
  "resolvedBy": null,
  "resolvedByKind": null,
  "captureEntryId": null,
  "origin": null
}
```

## `POST /api/v1/holds/{holdId}/capture`

**Captures a hold**

Captures an active hold before its expiry, once. One entry of kind `hold_capture` takes the captured amount out of the held account and puts it into the destinations, and the rest of the hold is available again. Without `amount`, the whole hold is captured. A hold that comes from an operation, such as a return or a payment's release schedule, is captured only by that operation. The answer is the captured hold, with the entry's identifier.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `holds.manage`; a session or an API token | required | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `holdId` | path | string (uuid), required | The hold's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string, required | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. Required: a request without it is answered 400 idempotency-key-required. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `amount` | integer (int64) | How much of the hold to capture, in the minor unit of its currency: from 1 to the hold's amount. The whole hold is captured when left out. |
| `description` | string | The description of the capture's entry, at most 200 characters; the hold's description when left out or blank. |
| `destinations` | object[], required | Where the captured amount goes: 1 to 99 parts whose amounts add up to the captured amount. |
| `destinations[].accountId` | string (uuid), required | The account that receives this part: an active posting account of the organization, in the hold's currency, other than the held account. Each destination names a different account. |
| `destinations[].amount` | integer (int64), required | This part of the capture, in the minor unit of its currency, from 1 to 999,999,999,999,999. The parts add up to the captured amount. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `account` | object | The account the hold is on, as it is now. |
| `account.code` | string | The account's code in the chart of accounts. |
| `account.id` | string (uuid) | The account's identifier. |
| `account.name` | string | The account's name in the chart of accounts. |
| `account.origin` | string | Who manages the account. `system`: the system's catalogue of accounts; `custom`: the organization, which created it; `wallet`: a wallet, which opened it. |
| `account.purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `account.walletId` | string (uuid) | The wallet's identifier when the account is a wallet's; null otherwise. |
| `amount` | integer (int64) | What the hold sets aside, in the minor unit of its currency. |
| `captureEntryId` | string (uuid) | The identifier of the capture's entry, of kind `hold_capture`; null unless the hold is captured. |
| `capturedAmount` | integer (int64) | What the capture took out of the account, in the minor unit of its currency; 0 unless the hold is captured. |
| `createdAt` | string (date-time) | When the hold was created. |
| `createdBy` | string (uuid) | Who placed the hold: a member's identifier, an API token's, or the nil UUID for the system. |
| `createdByKind` | string | The kind of actor that placed the hold. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the system itself, such as a scheduled job or an answer of the simulated instant-payment rail. |
| `currency` | string | The currency, by its ISO 4217 code. |
| `description` | string | What the hold is for. |
| `expiresAt` | string (date-time) | When the hold expires, from 1 minute to 30 days after it was placed; from then on it can no longer be captured. |
| `id` | string (uuid) | The hold's identifier. |
| `origin` | object | The operation that placed the hold: type `incoming_payment` for a payment's release schedule, `payment_return` for a return, or `payment_refund` for a refund. Null for a hold placed through the holds endpoints. |
| `origin.id` | string (uuid) | The operation's identifier: the hold's, the payment's, the return's, the refund's, the payout's or the adjustment's. |
| `origin.type` | string | The type of operation, in lowercase words joined by underscores. The API writes these: `hold`: the hold whose capture the entry records; `incoming_payment`: an incoming payment; `payment_return`: the return of an incoming payment; `payment_refund`: the refund of part or all of an incoming payment, which only holds come from; `payout`: a payout by bank batch; `reconciliation_resolution`: the approved adjustment of a reconciliation difference. |
| `releasedAmount` | integer (int64) | What became available again, in the minor unit of its currency: 0 while the hold is active, the amount minus the captured amount after a capture, and the whole amount once released or expired. |
| `resolvedAt` | string (date-time) | When the hold was captured, released or expired; null while it is active. |
| `resolvedBy` | string (uuid) | Who captured or released the hold, in the form of `createdBy`; null while the hold is active, and for a hold that expired. |
| `resolvedByKind` | string | The kind of actor that captured or released the hold, with the values of `createdByKind`; null when `resolvedBy` is. |
| `status` | string | Where the hold stands. `active`: it still sets its amount aside; `captured`: an entry took part or all of it, and the rest is available again; `released`: its whole amount is available again; `expired`: its expiry came first, and its whole amount is available again. |

**Errors**

Of its own: [`hold-not-found`](../problems.md#hold-not-found) (404), [`hold-from-operation`](../problems.md#hold-from-operation) (409), [`hold-expired`](../problems.md#hold-expired) (409), [`hold-not-active`](../problems.md#hold-not-active) (409), [`amount-out-of-range`](../problems.md#amount-out-of-range) (422), [`capture-exceeds-hold`](../problems.md#capture-exceeds-hold) (422), [`capture-destinations-mismatch`](../problems.md#capture-destinations-mismatch) (422), [`unknown-account`](../problems.md#unknown-account) (422), [`not-a-posting-account`](../problems.md#not-a-posting-account) (422), [`account-closed`](../problems.md#account-closed) (422), [`currency-mismatch`](../problems.md#currency-mismatch) (422), [`insufficient-funds`](../problems.md#insufficient-funds) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Body, JSON, Credential, Write, Permission, Organization, Key required.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-capture-0001' -H 'Content-Type: application/json' "$API/holds/019ae000-0000-7000-8000-000000000042/capture" \
  --data-binary @- <<'JSON'
{
  "amount": 5800000,
  "description": "Flowers delivered: the final price",
  "destinations": [
    {
      "accountId": "019ae000-0000-7000-8000-000000000039",
      "amount": 5800000
    }
  ]
}
JSON
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000042",
  "status": "captured",
  "account": {
    "id": "019ae000-0000-7000-8000-000000000034",
    "code": "2200.0000002",
    "name": "Café Demo Manila",
    "origin": "wallet",
    "purpose": null,
    "walletId": "019ae000-0000-7000-8000-000000000043"
  },
  "currency": "COP",
  "amount": 6500000,
  "capturedAmount": 5800000,
  "releasedAmount": 700000,
  "description": "Flowers for the café, ordered from Flores Demo Santa Elena",
  "createdAt": "2026-12-02T15:13:35Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "expiresAt": "2026-12-04T15:13:35Z",
  "resolvedAt": "2026-12-02T15:13:50Z",
  "resolvedBy": "019ae000-0000-7000-8000-000000000003",
  "resolvedByKind": "token",
  "captureEntryId": "019ae000-0000-7000-8000-000000000047",
  "origin": null
}
```

## `POST /api/v1/holds/{holdId}/release`

**Releases a hold**

Releases an active hold: its whole amount is available again on the held account, and no entry is recorded. A hold that is already released is answered as it is. A hold that comes from an operation is released only by that operation, or expires.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `holds.manage`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `holdId` | path | string (uuid), required | The hold's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `account` | object | The account the hold is on, as it is now. |
| `account.code` | string | The account's code in the chart of accounts. |
| `account.id` | string (uuid) | The account's identifier. |
| `account.name` | string | The account's name in the chart of accounts. |
| `account.origin` | string | Who manages the account. `system`: the system's catalogue of accounts; `custom`: the organization, which created it; `wallet`: a wallet, which opened it. |
| `account.purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `account.walletId` | string (uuid) | The wallet's identifier when the account is a wallet's; null otherwise. |
| `amount` | integer (int64) | What the hold sets aside, in the minor unit of its currency. |
| `captureEntryId` | string (uuid) | The identifier of the capture's entry, of kind `hold_capture`; null unless the hold is captured. |
| `capturedAmount` | integer (int64) | What the capture took out of the account, in the minor unit of its currency; 0 unless the hold is captured. |
| `createdAt` | string (date-time) | When the hold was created. |
| `createdBy` | string (uuid) | Who placed the hold: a member's identifier, an API token's, or the nil UUID for the system. |
| `createdByKind` | string | The kind of actor that placed the hold. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the system itself, such as a scheduled job or an answer of the simulated instant-payment rail. |
| `currency` | string | The currency, by its ISO 4217 code. |
| `description` | string | What the hold is for. |
| `expiresAt` | string (date-time) | When the hold expires, from 1 minute to 30 days after it was placed; from then on it can no longer be captured. |
| `id` | string (uuid) | The hold's identifier. |
| `origin` | object | The operation that placed the hold: type `incoming_payment` for a payment's release schedule, `payment_return` for a return, or `payment_refund` for a refund. Null for a hold placed through the holds endpoints. |
| `origin.id` | string (uuid) | The operation's identifier: the hold's, the payment's, the return's, the refund's, the payout's or the adjustment's. |
| `origin.type` | string | The type of operation, in lowercase words joined by underscores. The API writes these: `hold`: the hold whose capture the entry records; `incoming_payment`: an incoming payment; `payment_return`: the return of an incoming payment; `payment_refund`: the refund of part or all of an incoming payment, which only holds come from; `payout`: a payout by bank batch; `reconciliation_resolution`: the approved adjustment of a reconciliation difference. |
| `releasedAmount` | integer (int64) | What became available again, in the minor unit of its currency: 0 while the hold is active, the amount minus the captured amount after a capture, and the whole amount once released or expired. |
| `resolvedAt` | string (date-time) | When the hold was captured, released or expired; null while it is active. |
| `resolvedBy` | string (uuid) | Who captured or released the hold, in the form of `createdBy`; null while the hold is active, and for a hold that expired. |
| `resolvedByKind` | string | The kind of actor that captured or released the hold, with the values of `createdByKind`; null when `resolvedBy` is. |
| `status` | string | Where the hold stands. `active`: it still sets its amount aside; `captured`: an entry took part or all of it, and the rest is available again; `released`: its whole amount is available again; `expired`: its expiry came first, and its whole amount is available again. |

**Errors**

Of its own: [`hold-not-found`](../problems.md#hold-not-found) (404), [`hold-from-operation`](../problems.md#hold-from-operation) (409), [`hold-not-active`](../problems.md#hold-not-active) (409); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/holds/019ae000-0000-7000-8000-000000000048/release"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000048",
  "status": "released",
  "account": {
    "id": "019ae000-0000-7000-8000-000000000034",
    "code": "2200.0000002",
    "name": "Café Demo Manila",
    "origin": "wallet",
    "purpose": null,
    "walletId": "019ae000-0000-7000-8000-000000000043"
  },
  "currency": "COP",
  "amount": 2000000,
  "capturedAmount": 0,
  "releasedAmount": 2000000,
  "description": "A table kept for a private event",
  "createdAt": "2026-12-02T15:13:50Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "expiresAt": "2026-12-09T15:13:50Z",
  "resolvedAt": "2026-12-02T15:13:55Z",
  "resolvedBy": "019ae000-0000-7000-8000-000000000003",
  "resolvedByKind": "token",
  "captureEntryId": null,
  "origin": null
}
```
