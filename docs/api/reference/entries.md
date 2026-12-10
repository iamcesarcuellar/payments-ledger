# Entries

[Español](../../es/api/reference/entries.md)

Journal entries: recorded, read and reversed.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/entries`](#get-apiv1entries) | Lists the organization's journal entries |
| [`POST /api/v1/entries`](#post-apiv1entries) | Records a manual journal entry |
| [`GET /api/v1/entries/trail`](#get-apiv1entriestrail) | Reads the trail of entries of one or several operations |
| [`GET /api/v1/entries/{entryId}`](#get-apiv1entriesentryid) | Reads a journal entry with its lines and T accounts |
| [`POST /api/v1/entries/{entryId}/reverse`](#post-apiv1entriesentryidreverse) | Reverses a journal entry |

## `GET /api/v1/entries`

**Lists the organization's journal entries**

Lists the organization's entries, newest first, each with its totals per currency but without its lines. The filters combine: an entry must match every filter given.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `entries.view`; a session or an API token | not read | by cursor |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `accountId` | query | string (uuid) | Only the entries with a line on this account. |
| `kind` | query | string | Only the entries of this kind. `manual`: recorded by hand through the API; `reversal`: undoes another entry; `hold_capture`: moves the money a hold set aside; `incoming_payment`: credits an incoming payment the simulated instant-payment rail settled; `payment_return`: gives back, through the rail, a payment that could not be applied, or what a returned payment was charged; `payout_request`: takes a payout's money out of its wallet into payouts in transit; `payout_cancellation`: gives back the money of a payout cancelled before any batch; `payout_settlement`: records that the simulated bank paid a payout, from the payout bank account; `payout_rejection`: gives back the money of a payout the bank rejected; `payout_return`: gives back, from the payout bank account, the money of a payout the bank returned after paying it; `reconciliation_adjustment`: settles a difference reconciliation found between the rail's clearing account and its settlement file. |
| `from` | query | string (date-time) | The start of the period, included; it must come before `to`. Only the entries recorded in the period are listed. |
| `to` | query | string (date-time) | The end of the period, excluded. |
| `originType` | query | string | Only the entries that come from an operation of this type, in lowercase words joined by underscores, such as `payout`. |
| `originId` | query | string (uuid) | Only the entries that come from the operation with this identifier. |
| `recordedByKind` | query | string | Only the entries recorded by this kind of actor. `person`: a person signed in; `token`: an API token of the organization; `system`: the system itself. |
| `recordedBy` | query | string (uuid) | Only the entries recorded by this actor: a person's or an API token's identifier, or `00000000-0000-0000-0000-000000000000` for the system. |
| `cursor` | query | string | The `nextCursor` of the previous page; left out for the first page. |
| `limit` | query | integer (int32) | The page size, from 1 to 200; 50 when left out. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The page's entries, newest first. |
| `items[].description` | string | What the entry records; a reversal recorded without one has the original's. |
| `items[].id` | string (uuid) | The entry's identifier. |
| `items[].kind` | string | Why the entry exists. `manual`: recorded by hand through the API; `reversal`: undoes another entry; `hold_capture`: moves the money a hold set aside; `incoming_payment`: credits an incoming payment the simulated instant-payment rail settled; `payment_return`: gives back, through the rail, a payment that could not be applied, or what a returned payment was charged; `payout_request`: takes a payout's money out of its wallet into payouts in transit; `payout_cancellation`: gives back the money of a payout cancelled before any batch; `payout_settlement`: records that the simulated bank paid a payout, from the payout bank account; `payout_rejection`: gives back the money of a payout the bank rejected; `payout_return`: gives back, from the payout bank account, the money of a payout the bank returned after paying it; `reconciliation_adjustment`: settles a difference reconciliation found between the rail's clearing account and its settlement file. |
| `items[].lineCount` | integer (int32) | How many lines the entry has, from 2 to 100. |
| `items[].origin` | object | The operation the entry comes from; null for manual entries and reversals. |
| `items[].origin.id` | string (uuid) | The operation's identifier: the hold's, the payment's, the return's, the refund's, the payout's or the adjustment's. |
| `items[].origin.type` | string | The type of operation, in lowercase words joined by underscores. The API writes these: `hold`: the hold whose capture the entry records; `incoming_payment`: an incoming payment; `payment_return`: the return of an incoming payment; `payment_refund`: the refund of part or all of an incoming payment, which only holds come from; `payout`: a payout by bank batch; `reconciliation_resolution`: the approved adjustment of a reconciliation difference. |
| `items[].recordedAt` | string (date-time) | When the entry was recorded; an entry has no other date. |
| `items[].recordedBy` | string (uuid) | Who recorded the entry: a person's or an API token's identifier, or `00000000-0000-0000-0000-000000000000` for the system. |
| `items[].recordedByKind` | string | What kind of actor recorded the entry. `person`: a person signed in; `token`: an API token of the organization; `system`: the system itself. |
| `items[].reversedBy` | string (uuid) | The identifier of the reversal that undoes this entry; null while it has none. |
| `items[].reverses` | string (uuid) | The identifier of the entry this reversal undoes; null for any other kind. |
| `items[].sealNumber` | integer (int64) | The number of the seal that holds the entry; null while it waits for a seal. |
| `items[].totals` | object[] | What the entry moves, one total per currency, ordered by currency. |
| `items[].totals[].amount` | integer (int64) | The total of the entry's debit lines in this currency, equal to the total of its credit lines, in the minor unit of its currency. |
| `items[].totals[].currency` | string | The currency, by its ISO 4217 code. |
| `nextCursor` | string | The cursor of the next page, passed back as `cursor`; null on the last page. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/entries?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000030",
      "kind": "manual",
      "description": "Cleaning supplies for the Laureles branch, paid from the bank",
      "recordedAt": "2026-12-02T15:12:55Z",
      "recordedBy": "019ae000-0000-7000-8000-000000000003",
      "recordedByKind": "token",
      "origin": null,
      "reverses": null,
      "reversedBy": null,
      "lineCount": 2,
      "totals": [
        {
          "currency": "COP",
          "amount": 18450000
        }
      ],
      "sealNumber": null
    },
    {
      "id": "019ae000-0000-7000-8000-000000000031",
      "kind": "reconciliation_adjustment",
      "description": "Reconciliation adjustment: amount mismatch of rail reference 019ae000-0000-7000-8000-000000000032 (settlement file 2)",
      "recordedAt": "2026-12-02T15:05:00Z",
      "recordedBy": "019ac7a0-0000-7000-8000-000000000102",
      "recordedByKind": "person",
      "origin": {
        "type": "reconciliation_resolution",
        "id": "019ae000-0000-7000-8000-000000000033"
      },
      "reverses": null,
      "reversedBy": null,
      "lineCount": 2,
      "totals": [
        {
          "currency": "COP",
          "amount": 1200000
        }
      ],
      "sealNumber": 1
    }
  ],
  "nextCursor": "EXAMPLE-cursor-1"
}
```

## `POST /api/v1/entries`

**Records a manual journal entry**

Records a manual entry of 2 to 100 lines on active posting accounts of the organization. In each currency the debits must equal the credits, and the entry may not take the available balance of a `non_negative` account below zero. An entry is never changed: a reversal undoes it. Answers 201 with the recorded entry, its T accounts and its checks.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `entries.record`; a session or an API token | required | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string, required | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. Required: a request without it is answered 400 idempotency-key-required. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `description` | string, required | What the entry records, 1 to 200 characters; surrounding spaces are dropped. |
| `lines` | object[], required | The entry's lines, from 2 to 100, numbered from 1 in this order. In each currency the debits must equal the credits, and neither side may pass 999,999,999,999,999. |
| `lines[].accountId` | string (uuid), required | The identifier of the account the line moves: an active posting account of the organization, in the line's currency. |
| `lines[].amount` | integer (int64), required | The line's amount, in the minor unit of its currency: from 1 to 999,999,999,999,999. |
| `lines[].currency` | string, required | The currency, by its ISO 4217 code, in upper or lower case; it must be the account's. |
| `lines[].side` | string, required | The side of the line. `debit`: raises an asset or expense account and lowers the others; `credit`: raises a liability, equity or income account and lowers the others. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `checks` | object[] | The entry's debits and credits, one check per currency, ordered by currency. |
| `checks[].balanced` | boolean | Whether the debits equal the credits. |
| `checks[].credits` | integer (int64) | The sum of the credit lines in this currency, in the minor unit of its currency. |
| `checks[].currency` | string | The currency, by its ISO 4217 code. |
| `checks[].debits` | integer (int64) | The sum of the debit lines in this currency, in the minor unit of its currency. |
| `description` | string | What the entry records; a reversal recorded without one has the original's. |
| `id` | string (uuid) | The entry's identifier. |
| `kind` | string | Why the entry exists. `manual`: recorded by hand through the API; `reversal`: undoes another entry; `hold_capture`: moves the money a hold set aside; `incoming_payment`: credits an incoming payment the simulated instant-payment rail settled; `payment_return`: gives back, through the rail, a payment that could not be applied, or what a returned payment was charged; `payout_request`: takes a payout's money out of its wallet into payouts in transit; `payout_cancellation`: gives back the money of a payout cancelled before any batch; `payout_settlement`: records that the simulated bank paid a payout, from the payout bank account; `payout_rejection`: gives back the money of a payout the bank rejected; `payout_return`: gives back, from the payout bank account, the money of a payout the bank returned after paying it; `reconciliation_adjustment`: settles a difference reconciliation found between the rail's clearing account and its settlement file. |
| `lines` | object[] | The entry's lines, by number. |
| `lines[].account` | object | The account the line moves, as it is now. |
| `lines[].account.code` | string | The account's code. |
| `lines[].account.id` | string (uuid) | The account's identifier. |
| `lines[].account.name` | string | The account's name, as it is now. |
| `lines[].account.origin` | string | Who manages the account. `system`: part of the chart every organization starts with, never renamed, closed or reopened through the API; `custom`: created by the organization; `wallet`: a wallet's account, opened with the wallet and closed or reopened only through it. |
| `lines[].account.purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `lines[].amount` | integer (int64) | The line's amount, in the minor unit of its currency. |
| `lines[].currency` | string | The currency, by its ISO 4217 code. |
| `lines[].number` | integer (int32) | The line's number in the entry, from 1, in the order the lines were given. |
| `lines[].side` | string | The side of the line. `debit`: raises an asset or expense account and lowers the others; `credit`: raises a liability, equity or income account and lowers the others. |
| `origin` | object | The operation the entry comes from; null for manual entries and reversals. |
| `origin.id` | string (uuid) | The operation's identifier: the hold's, the payment's, the return's, the refund's, the payout's or the adjustment's. |
| `origin.type` | string | The type of operation, in lowercase words joined by underscores. The API writes these: `hold`: the hold whose capture the entry records; `incoming_payment`: an incoming payment; `payment_return`: the return of an incoming payment; `payment_refund`: the refund of part or all of an incoming payment, which only holds come from; `payout`: a payout by bank batch; `reconciliation_resolution`: the approved adjustment of a reconciliation difference. |
| `recordedAt` | string (date-time) | When the entry was recorded; an entry has no other date. |
| `recordedBy` | string (uuid) | Who recorded the entry: a person's or an API token's identifier, or `00000000-0000-0000-0000-000000000000` for the system. |
| `recordedByKind` | string | What kind of actor recorded the entry. `person`: a person signed in; `token`: an API token of the organization; `system`: the system itself. |
| `reversedBy` | string (uuid) | The identifier of the reversal that undoes this entry; null while it has none. |
| `reverses` | string (uuid) | The identifier of the entry this reversal undoes; null for any other kind. |
| `reversible` | boolean | Whether the entry can be reversed through the API: false for a reversal, for an entry reversed already, and for an entry an operation recorded, including the capture of a hold that comes from an operation, which only that operation undoes. |
| `sealNumber` | integer (int64) | The number of the seal that holds the entry; null while it waits for a seal. |
| `tAccounts` | object[] | The entry's T accounts, one per account and currency, in the order each first appears in the lines. |
| `tAccounts[].account` | object | The account, as it is now. |
| `tAccounts[].account.code` | string | The account's code. |
| `tAccounts[].account.id` | string (uuid) | The account's identifier. |
| `tAccounts[].account.name` | string | The account's name, as it is now. |
| `tAccounts[].account.origin` | string | Who manages the account. `system`: part of the chart every organization starts with, never renamed, closed or reopened through the API; `custom`: created by the organization; `wallet`: a wallet's account, opened with the wallet and closed or reopened only through it. |
| `tAccounts[].account.purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `tAccounts[].change` | integer (int64) | What the lines do to the balance on the account's normal side, in the minor unit of its currency: positive when it grows, negative when it falls. |
| `tAccounts[].credits` | object[] | The account's credit lines in this currency, the right side of the T, in recording order. |
| `tAccounts[].credits[].amount` | integer (int64) | The line's amount, in the minor unit of its currency. |
| `tAccounts[].credits[].entryId` | string (uuid) | The identifier of the entry the line belongs to. |
| `tAccounts[].credits[].number` | integer (int32) | The line's number in its entry. |
| `tAccounts[].currency` | string | The currency, by its ISO 4217 code. |
| `tAccounts[].debits` | object[] | The account's debit lines in this currency, the left side of the T, in recording order. |
| `tAccounts[].debits[].amount` | integer (int64) | The line's amount, in the minor unit of its currency. |
| `tAccounts[].debits[].entryId` | string (uuid) | The identifier of the entry the line belongs to. |
| `tAccounts[].debits[].number` | integer (int32) | The line's number in its entry. |
| `tAccounts[].effect` | string | What the lines do to the balance. `increase`: it grows; `decrease`: it falls; `none`: it does not change. |
| `tAccounts[].normalSide` | string | The side on which the balance grows, set by the type. `debit`: debits raise the balance, for assets and expenses; `credit`: credits raise it, for the other types. |
| `tAccounts[].totalCredits` | integer (int64) | The sum of the credit lines, in the minor unit of its currency. |
| `tAccounts[].totalDebits` | integer (int64) | The sum of the debit lines, in the minor unit of its currency. |
| `tAccounts[].type` | string | The account's class in the chart, the same as its parent's. `asset`: what the organization owns or is owed; `liability`: what it owes; `equity`: the owners' stake; `income`: what it earns; `expense`: what it spends. |
| `totals` | object[] | What the entry moves, one total per currency, ordered by currency. |
| `totals[].amount` | integer (int64) | The total of the entry's debit lines in this currency, equal to the total of its credit lines, in the minor unit of its currency. |
| `totals[].currency` | string | The currency, by its ISO 4217 code. |

**Errors**

Of its own: [`too-few-lines`](../problems.md#too-few-lines) (422), [`too-many-lines`](../problems.md#too-many-lines) (422), [`amount-out-of-range`](../problems.md#amount-out-of-range) (422), [`entry-unbalanced`](../problems.md#entry-unbalanced) (422), [`unknown-account`](../problems.md#unknown-account) (422), [`not-a-posting-account`](../problems.md#not-a-posting-account) (422), [`account-closed`](../problems.md#account-closed) (422), [`currency-mismatch`](../problems.md#currency-mismatch) (422), [`insufficient-funds`](../problems.md#insufficient-funds) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Body, JSON, Credential, Write, Permission, Organization, Key required.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-entry-0001' -H 'Content-Type: application/json' "$API/entries" \
  --data-binary @- <<'JSON'
{
  "description": "Cleaning supplies for the Laureles branch, paid from the bank",
  "lines": [
    {
      "accountId": "019ae000-0000-7000-8000-000000000028",
      "side": "debit",
      "amount": 18450000,
      "currency": "COP"
    },
    {
      "accountId": "019ae000-0000-7000-8000-000000000007",
      "side": "credit",
      "amount": 18450000,
      "currency": "COP"
    }
  ]
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000030",
  "kind": "manual",
  "description": "Cleaning supplies for the Laureles branch, paid from the bank",
  "recordedAt": "2026-12-02T15:12:55Z",
  "recordedBy": "019ae000-0000-7000-8000-000000000003",
  "recordedByKind": "token",
  "origin": null,
  "reverses": null,
  "reversedBy": null,
  "reversible": true,
  "totals": [
    {
      "currency": "COP",
      "amount": 18450000
    }
  ],
  "lines": [
    {
      "number": 1,
      "account": {
        "id": "019ae000-0000-7000-8000-000000000028",
        "code": "5000.10",
        "name": "Cleaning and coffee supplies, Laureles branch",
        "origin": "custom",
        "purpose": null
      },
      "side": "debit",
      "amount": 18450000,
      "currency": "COP"
    },
    {
      "number": 2,
      "account": {
        "id": "019ae000-0000-7000-8000-000000000007",
        "code": "1200",
        "name": "Payout bank",
        "origin": "system",
        "purpose": "payout_bank"
      },
      "side": "credit",
      "amount": 18450000,
      "currency": "COP"
    }
  ],
  "sealNumber": null,
  "tAccounts": [
    {
      "account": {
        "id": "019ae000-0000-7000-8000-000000000028",
        "code": "5000.10",
        "name": "Cleaning and coffee supplies, Laureles branch",
        "origin": "custom",
        "purpose": null
      },
      "currency": "COP",
      "type": "expense",
      "normalSide": "debit",
      "debits": [
        {
          "entryId": "019ae000-0000-7000-8000-000000000030",
          "number": 1,
          "amount": 18450000
        }
      ],
      "credits": [],
      "totalDebits": 18450000,
      "totalCredits": 0,
      "change": 18450000,
      "effect": "increase"
    },
    {
      "account": {
        "id": "019ae000-0000-7000-8000-000000000007",
        "code": "1200",
        "name": "Payout bank",
        "origin": "system",
        "purpose": "payout_bank"
      },
      "currency": "COP",
      "type": "asset",
      "normalSide": "debit",
      "debits": [],
      "credits": [
        {
          "entryId": "019ae000-0000-7000-8000-000000000030",
          "number": 2,
          "amount": 18450000
        }
      ],
      "totalDebits": 0,
      "totalCredits": 18450000,
      "change": -18450000,
      "effect": "decrease"
    }
  ],
  "checks": [
    {
      "currency": "COP",
      "debits": 18450000,
      "credits": 18450000,
      "balanced": true
    }
  ]
}
```

**Example: `idempotency-key-reused`**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-entry-0001' -H 'Content-Type: application/json' "$API/entries" \
  --data-binary @- <<'JSON'
{
  "description": "Coffee supplies for the Laureles branch, paid from the bank",
  "lines": [
    {
      "accountId": "019ae000-0000-7000-8000-000000000028",
      "side": "debit",
      "amount": 9900000,
      "currency": "COP"
    },
    {
      "accountId": "019ae000-0000-7000-8000-000000000007",
      "side": "credit",
      "amount": 9900000,
      "currency": "COP"
    }
  ]
}
JSON
```

```http
HTTP/1.1 422
Content-Type: application/problem+json

{
  "detail": "That idempotency key was already used for a different request. Nothing was executed; use a new key for a new request.",
  "status": 422,
  "title": "Idempotency key reused",
  "type": "https://github.com/iamcesarcuellar/payments-ledger/blob/main/docs/api/problems.md#idempotency-key-reused"
}
```

**Example: `insufficient-funds`**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-entry-0002' -H 'Content-Type: application/json' "$API/entries" \
  --data-binary @- <<'JSON'
{
  "description": "A transfer larger than what the café holds",
  "lines": [
    {
      "accountId": "019ae000-0000-7000-8000-000000000034",
      "side": "debit",
      "amount": 100000000000,
      "currency": "COP"
    },
    {
      "accountId": "019ae000-0000-7000-8000-000000000006",
      "side": "credit",
      "amount": 100000000000,
      "currency": "COP"
    }
  ]
}
JSON
```

```http
HTTP/1.1 422
Content-Type: application/problem+json

{
  "detail": "Account 2200.0000002 may not go negative, and the entry would take its available balance (its balance minus what is held) below zero in COP.",
  "status": 422,
  "title": "Insufficient funds",
  "type": "https://github.com/iamcesarcuellar/payments-ledger/blob/main/docs/api/problems.md#insufficient-funds",
  "accountId": "019ae000-0000-7000-8000-000000000034",
  "currency": "COP"
}
```

## `GET /api/v1/entries/trail`

**Reads the trail of entries of one or several operations**

Reads, in one snapshot, every entry that comes from the operations named, in recording order, each with its lines and T accounts; then their net effect on every account they touch and their debits and credits per currency. An operation with no entry adds nothing. To follow a payment, name the payment, its return, and the holds of its return and refunds.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `entries.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `origin` | query | string[], required | An operation whose entries to read, as `type:identifier`, such as `payout:<identifier>` or `hold:<identifier>`; the type is in lowercase words joined by underscores. Repeat the parameter to name several, from 1 to 20. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `checks` | object[] | The debits and credits of all the entries together, one check per currency, ordered by currency. |
| `checks[].balanced` | boolean | Whether the debits equal the credits. |
| `checks[].credits` | integer (int64) | The sum of the credit lines in this currency, in the minor unit of its currency. |
| `checks[].currency` | string | The currency, by its ISO 4217 code. |
| `checks[].debits` | integer (int64) | The sum of the debit lines in this currency, in the minor unit of its currency. |
| `entries` | object[] | The entries that come from the operations named, in recording order, each with its lines and T accounts; empty when none does. |
| `entries[].checks` | object[] | The entry's debits and credits, one check per currency, ordered by currency. |
| `entries[].checks[].balanced` | boolean | Whether the debits equal the credits. |
| `entries[].checks[].credits` | integer (int64) | The sum of the credit lines in this currency, in the minor unit of its currency. |
| `entries[].checks[].currency` | string | The currency, by its ISO 4217 code. |
| `entries[].checks[].debits` | integer (int64) | The sum of the debit lines in this currency, in the minor unit of its currency. |
| `entries[].description` | string | What the entry records; a reversal recorded without one has the original's. |
| `entries[].id` | string (uuid) | The entry's identifier. |
| `entries[].kind` | string | Why the entry exists. `manual`: recorded by hand through the API; `reversal`: undoes another entry; `hold_capture`: moves the money a hold set aside; `incoming_payment`: credits an incoming payment the simulated instant-payment rail settled; `payment_return`: gives back, through the rail, a payment that could not be applied, or what a returned payment was charged; `payout_request`: takes a payout's money out of its wallet into payouts in transit; `payout_cancellation`: gives back the money of a payout cancelled before any batch; `payout_settlement`: records that the simulated bank paid a payout, from the payout bank account; `payout_rejection`: gives back the money of a payout the bank rejected; `payout_return`: gives back, from the payout bank account, the money of a payout the bank returned after paying it; `reconciliation_adjustment`: settles a difference reconciliation found between the rail's clearing account and its settlement file. |
| `entries[].lines` | object[] | The entry's lines, by number. |
| `entries[].lines[].account` | object | The account the line moves, as it is now. |
| `entries[].lines[].account.code` | string | The account's code. |
| `entries[].lines[].account.id` | string (uuid) | The account's identifier. |
| `entries[].lines[].account.name` | string | The account's name, as it is now. |
| `entries[].lines[].account.origin` | string | Who manages the account. `system`: part of the chart every organization starts with, never renamed, closed or reopened through the API; `custom`: created by the organization; `wallet`: a wallet's account, opened with the wallet and closed or reopened only through it. |
| `entries[].lines[].account.purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `entries[].lines[].amount` | integer (int64) | The line's amount, in the minor unit of its currency. |
| `entries[].lines[].currency` | string | The currency, by its ISO 4217 code. |
| `entries[].lines[].number` | integer (int32) | The line's number in the entry, from 1, in the order the lines were given. |
| `entries[].lines[].side` | string | The side of the line. `debit`: raises an asset or expense account and lowers the others; `credit`: raises a liability, equity or income account and lowers the others. |
| `entries[].origin` | object | The operation the entry comes from; null for manual entries and reversals. |
| `entries[].origin.id` | string (uuid) | The operation's identifier: the hold's, the payment's, the return's, the refund's, the payout's or the adjustment's. |
| `entries[].origin.type` | string | The type of operation, in lowercase words joined by underscores. The API writes these: `hold`: the hold whose capture the entry records; `incoming_payment`: an incoming payment; `payment_return`: the return of an incoming payment; `payment_refund`: the refund of part or all of an incoming payment, which only holds come from; `payout`: a payout by bank batch; `reconciliation_resolution`: the approved adjustment of a reconciliation difference. |
| `entries[].recordedAt` | string (date-time) | When the entry was recorded; an entry has no other date. |
| `entries[].recordedBy` | string (uuid) | Who recorded the entry: a person's or an API token's identifier, or `00000000-0000-0000-0000-000000000000` for the system. |
| `entries[].recordedByKind` | string | What kind of actor recorded the entry. `person`: a person signed in; `token`: an API token of the organization; `system`: the system itself. |
| `entries[].reversedBy` | string (uuid) | The identifier of the reversal that undoes this entry; null while it has none. |
| `entries[].reverses` | string (uuid) | The identifier of the entry this reversal undoes; null for any other kind. |
| `entries[].reversible` | boolean | Whether the entry can be reversed through the API: false for a reversal, for an entry reversed already, and for an entry an operation recorded, including the capture of a hold that comes from an operation, which only that operation undoes. |
| `entries[].sealNumber` | integer (int64) | The number of the seal that holds the entry; null while it waits for a seal. |
| `entries[].tAccounts` | object[] | The entry's T accounts, one per account and currency, in the order each first appears in the lines. |
| `entries[].tAccounts[].account` | object | The account, as it is now. |
| `entries[].tAccounts[].account.code` | string | The account's code. |
| `entries[].tAccounts[].account.id` | string (uuid) | The account's identifier. |
| `entries[].tAccounts[].account.name` | string | The account's name, as it is now. |
| `entries[].tAccounts[].account.origin` | string | Who manages the account. `system`: part of the chart every organization starts with, never renamed, closed or reopened through the API; `custom`: created by the organization; `wallet`: a wallet's account, opened with the wallet and closed or reopened only through it. |
| `entries[].tAccounts[].account.purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `entries[].tAccounts[].change` | integer (int64) | What the lines do to the balance on the account's normal side, in the minor unit of its currency: positive when it grows, negative when it falls. |
| `entries[].tAccounts[].credits` | object[] | The account's credit lines in this currency, the right side of the T, in recording order. |
| `entries[].tAccounts[].credits[].amount` | integer (int64) | The line's amount, in the minor unit of its currency. |
| `entries[].tAccounts[].credits[].entryId` | string (uuid) | The identifier of the entry the line belongs to. |
| `entries[].tAccounts[].credits[].number` | integer (int32) | The line's number in its entry. |
| `entries[].tAccounts[].currency` | string | The currency, by its ISO 4217 code. |
| `entries[].tAccounts[].debits` | object[] | The account's debit lines in this currency, the left side of the T, in recording order. |
| `entries[].tAccounts[].debits[].amount` | integer (int64) | The line's amount, in the minor unit of its currency. |
| `entries[].tAccounts[].debits[].entryId` | string (uuid) | The identifier of the entry the line belongs to. |
| `entries[].tAccounts[].debits[].number` | integer (int32) | The line's number in its entry. |
| `entries[].tAccounts[].effect` | string | What the lines do to the balance. `increase`: it grows; `decrease`: it falls; `none`: it does not change. |
| `entries[].tAccounts[].normalSide` | string | The side on which the balance grows, set by the type. `debit`: debits raise the balance, for assets and expenses; `credit`: credits raise it, for the other types. |
| `entries[].tAccounts[].totalCredits` | integer (int64) | The sum of the credit lines, in the minor unit of its currency. |
| `entries[].tAccounts[].totalDebits` | integer (int64) | The sum of the debit lines, in the minor unit of its currency. |
| `entries[].tAccounts[].type` | string | The account's class in the chart, the same as its parent's. `asset`: what the organization owns or is owed; `liability`: what it owes; `equity`: the owners' stake; `income`: what it earns; `expense`: what it spends. |
| `entries[].totals` | object[] | What the entry moves, one total per currency, ordered by currency. |
| `entries[].totals[].amount` | integer (int64) | The total of the entry's debit lines in this currency, equal to the total of its credit lines, in the minor unit of its currency. |
| `entries[].totals[].currency` | string | The currency, by its ISO 4217 code. |
| `netEffect` | object[] | The T accounts of all the entries together, one per account and currency, in the order each first appears. |
| `netEffect[].account` | object | The account, as it is now. |
| `netEffect[].account.code` | string | The account's code. |
| `netEffect[].account.id` | string (uuid) | The account's identifier. |
| `netEffect[].account.name` | string | The account's name, as it is now. |
| `netEffect[].account.origin` | string | Who manages the account. `system`: part of the chart every organization starts with, never renamed, closed or reopened through the API; `custom`: created by the organization; `wallet`: a wallet's account, opened with the wallet and closed or reopened only through it. |
| `netEffect[].account.purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `netEffect[].change` | integer (int64) | What the lines do to the balance on the account's normal side, in the minor unit of its currency: positive when it grows, negative when it falls. |
| `netEffect[].credits` | object[] | The account's credit lines in this currency, the right side of the T, in recording order. |
| `netEffect[].credits[].amount` | integer (int64) | The line's amount, in the minor unit of its currency. |
| `netEffect[].credits[].entryId` | string (uuid) | The identifier of the entry the line belongs to. |
| `netEffect[].credits[].number` | integer (int32) | The line's number in its entry. |
| `netEffect[].currency` | string | The currency, by its ISO 4217 code. |
| `netEffect[].debits` | object[] | The account's debit lines in this currency, the left side of the T, in recording order. |
| `netEffect[].debits[].amount` | integer (int64) | The line's amount, in the minor unit of its currency. |
| `netEffect[].debits[].entryId` | string (uuid) | The identifier of the entry the line belongs to. |
| `netEffect[].debits[].number` | integer (int32) | The line's number in its entry. |
| `netEffect[].effect` | string | What the lines do to the balance. `increase`: it grows; `decrease`: it falls; `none`: it does not change. |
| `netEffect[].normalSide` | string | The side on which the balance grows, set by the type. `debit`: debits raise the balance, for assets and expenses; `credit`: credits raise it, for the other types. |
| `netEffect[].totalCredits` | integer (int64) | The sum of the credit lines, in the minor unit of its currency. |
| `netEffect[].totalDebits` | integer (int64) | The sum of the debit lines, in the minor unit of its currency. |
| `netEffect[].type` | string | The account's class in the chart, the same as its parent's. `asset`: what the organization owns or is owed; `liability`: what it owes; `equity`: the owners' stake; `income`: what it earns; `expense`: what it spends. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/entries/trail?origin=incoming_payment:019ae000-0000-7000-8000-000000000035"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "entries": [
    {
      "id": "019ae000-0000-7000-8000-000000000036",
      "kind": "incoming_payment",
      "description": "Incoming payment 019ae000-0000-7000-8000-000000000037",
      "recordedAt": "2026-12-02T15:05:00Z",
      "recordedBy": "019ae000-0000-7000-8000-000000000038",
      "recordedByKind": "system",
      "origin": {
        "type": "incoming_payment",
        "id": "019ae000-0000-7000-8000-000000000035"
      },
      "reverses": null,
      "reversedBy": null,
      "reversible": false,
      "totals": [
        {
          "currency": "COP",
          "amount": 4543946
        }
      ],
      "lines": [
        {
          "number": 1,
          "account": {
            "id": "019ae000-0000-7000-8000-000000000006",
            "code": "1100",
            "name": "Instant-payment rail clearing",
            "origin": "system",
            "purpose": "rail_clearing"
          },
          "side": "debit",
          "amount": 4380000,
          "currency": "COP"
        },
        {
          "number": 2,
          "account": {
            "id": "019ae000-0000-7000-8000-000000000039",
            "code": "2200.0000001",
            "name": "Flores Demo Santa Elena",
            "origin": "wallet",
            "purpose": null
          },
          "side": "credit",
          "amount": 4380000,
          "currency": "COP"
        },
        {
          "number": 3,
          "account": {
            "id": "019ae000-0000-7000-8000-000000000039",
            "code": "2200.0000001",
            "name": "Flores Demo Santa Elena",
            "origin": "wallet",
            "purpose": null
          },
          "side": "debit",
          "amount": 82560,
          "currency": "COP"
        }
      ],
      "sealNumber": 1,
      "tAccounts": [
        {
          "account": {
            "id": "019ae000-0000-7000-8000-000000000006",
            "code": "1100",
            "name": "Instant-payment rail clearing",
            "origin": "system",
            "purpose": "rail_clearing"
          },
          "currency": "COP",
          "type": "asset",
          "normalSide": "debit",
          "debits": [
            {
              "entryId": "019ae000-0000-7000-8000-000000000036",
              "number": 1,
              "amount": 4380000
            }
          ],
          "credits": [],
          "totalDebits": 4380000,
          "totalCredits": 0,
          "change": 4380000,
          "effect": "increase"
        },
        {
          "account": {
            "id": "019ae000-0000-7000-8000-000000000039",
            "code": "2200.0000001",
            "name": "Flores Demo Santa Elena",
            "origin": "wallet",
            "purpose": null
          },
          "currency": "COP",
          "type": "liability",
          "normalSide": "credit",
          "debits": [
            {
              "entryId": "019ae000-0000-7000-8000-000000000036",
              "number": 3,
              "amount": 82560
            },
            {
              "entryId": "019ae000-0000-7000-8000-000000000036",
              "number": 5,
              "amount": 15686
            },
            {
              "entryId": "019ae000-0000-7000-8000-000000000036",
              "number": 7,
              "amount": 65700
            }
          ],
          "credits": [
            {
              "entryId": "019ae000-0000-7000-8000-000000000036",
              "number": 2,
              "amount": 4380000
            }
          ],
          "totalDebits": 163946,
          "totalCredits": 4380000,
          "change": 4216054,
          "effect": "increase"
        },
        {
          "account": {
            "id": "019ae000-0000-7000-8000-000000000022",
            "code": "4100",
            "name": "Fee income",
            "origin": "system",
            "purpose": "fee_income"
          },
          "currency": "COP",
          "type": "income",
          "normalSide": "credit",
          "debits": [],
          "credits": [
            {
              "entryId": "019ae000-0000-7000-8000-000000000036",
              "number": 4,
              "amount": 82560
            }
          ],
          "totalDebits": 0,
          "totalCredits": 82560,
          "change": 82560,
          "effect": "increase"
        }
      ],
      "checks": [
        {
          "currency": "COP",
          "debits": 4543946,
          "credits": 4543946,
          "balanced": true
        }
      ]
    }
  ],
  "netEffect": [
    {
      "account": {
        "id": "019ae000-0000-7000-8000-000000000006",
        "code": "1100",
        "name": "Instant-payment rail clearing",
        "origin": "system",
        "purpose": "rail_clearing"
      },
      "currency": "COP",
      "type": "asset",
      "normalSide": "debit",
      "debits": [
        {
          "entryId": "019ae000-0000-7000-8000-000000000036",
          "number": 1,
          "amount": 4380000
        }
      ],
      "credits": [],
      "totalDebits": 4380000,
      "totalCredits": 0,
      "change": 4380000,
      "effect": "increase"
    },
    {
      "account": {
        "id": "019ae000-0000-7000-8000-000000000039",
        "code": "2200.0000001",
        "name": "Flores Demo Santa Elena",
        "origin": "wallet",
        "purpose": null
      },
      "currency": "COP",
      "type": "liability",
      "normalSide": "credit",
      "debits": [
        {
          "entryId": "019ae000-0000-7000-8000-000000000036",
          "number": 3,
          "amount": 82560
        },
        {
          "entryId": "019ae000-0000-7000-8000-000000000036",
          "number": 5,
          "amount": 15686
        },
        {
          "entryId": "019ae000-0000-7000-8000-000000000036",
          "number": 7,
          "amount": 65700
        }
      ],
      "credits": [
        {
          "entryId": "019ae000-0000-7000-8000-000000000036",
          "number": 2,
          "amount": 4380000
        }
      ],
      "totalDebits": 163946,
      "totalCredits": 4380000,
      "change": 4216054,
      "effect": "increase"
    },
    {
      "account": {
        "id": "019ae000-0000-7000-8000-000000000022",
        "code": "4100",
        "name": "Fee income",
        "origin": "system",
        "purpose": "fee_income"
      },
      "currency": "COP",
      "type": "income",
      "normalSide": "credit",
      "debits": [],
      "credits": [
        {
          "entryId": "019ae000-0000-7000-8000-000000000036",
          "number": 4,
          "amount": 82560
        }
      ],
      "totalDebits": 0,
      "totalCredits": 82560,
      "change": 82560,
      "effect": "increase"
    }
  ],
  "checks": [
    {
      "currency": "COP",
      "debits": 4543946,
      "credits": 4543946,
      "balanced": true
    }
  ]
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/entries.json) has them whole.

## `GET /api/v1/entries/{entryId}`

**Reads a journal entry with its lines and T accounts**

Reads one entry of the organization with its lines, the accounts they move as they are now, its T accounts and its check of debits and credits per currency. It also says whether the entry can be reversed through the API, and which seal holds it.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `entries.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `entryId` | path | string (uuid), required | The entry's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `checks` | object[] | The entry's debits and credits, one check per currency, ordered by currency. |
| `checks[].balanced` | boolean | Whether the debits equal the credits. |
| `checks[].credits` | integer (int64) | The sum of the credit lines in this currency, in the minor unit of its currency. |
| `checks[].currency` | string | The currency, by its ISO 4217 code. |
| `checks[].debits` | integer (int64) | The sum of the debit lines in this currency, in the minor unit of its currency. |
| `description` | string | What the entry records; a reversal recorded without one has the original's. |
| `id` | string (uuid) | The entry's identifier. |
| `kind` | string | Why the entry exists. `manual`: recorded by hand through the API; `reversal`: undoes another entry; `hold_capture`: moves the money a hold set aside; `incoming_payment`: credits an incoming payment the simulated instant-payment rail settled; `payment_return`: gives back, through the rail, a payment that could not be applied, or what a returned payment was charged; `payout_request`: takes a payout's money out of its wallet into payouts in transit; `payout_cancellation`: gives back the money of a payout cancelled before any batch; `payout_settlement`: records that the simulated bank paid a payout, from the payout bank account; `payout_rejection`: gives back the money of a payout the bank rejected; `payout_return`: gives back, from the payout bank account, the money of a payout the bank returned after paying it; `reconciliation_adjustment`: settles a difference reconciliation found between the rail's clearing account and its settlement file. |
| `lines` | object[] | The entry's lines, by number. |
| `lines[].account` | object | The account the line moves, as it is now. |
| `lines[].account.code` | string | The account's code. |
| `lines[].account.id` | string (uuid) | The account's identifier. |
| `lines[].account.name` | string | The account's name, as it is now. |
| `lines[].account.origin` | string | Who manages the account. `system`: part of the chart every organization starts with, never renamed, closed or reopened through the API; `custom`: created by the organization; `wallet`: a wallet's account, opened with the wallet and closed or reopened only through it. |
| `lines[].account.purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `lines[].amount` | integer (int64) | The line's amount, in the minor unit of its currency. |
| `lines[].currency` | string | The currency, by its ISO 4217 code. |
| `lines[].number` | integer (int32) | The line's number in the entry, from 1, in the order the lines were given. |
| `lines[].side` | string | The side of the line. `debit`: raises an asset or expense account and lowers the others; `credit`: raises a liability, equity or income account and lowers the others. |
| `origin` | object | The operation the entry comes from; null for manual entries and reversals. |
| `origin.id` | string (uuid) | The operation's identifier: the hold's, the payment's, the return's, the refund's, the payout's or the adjustment's. |
| `origin.type` | string | The type of operation, in lowercase words joined by underscores. The API writes these: `hold`: the hold whose capture the entry records; `incoming_payment`: an incoming payment; `payment_return`: the return of an incoming payment; `payment_refund`: the refund of part or all of an incoming payment, which only holds come from; `payout`: a payout by bank batch; `reconciliation_resolution`: the approved adjustment of a reconciliation difference. |
| `recordedAt` | string (date-time) | When the entry was recorded; an entry has no other date. |
| `recordedBy` | string (uuid) | Who recorded the entry: a person's or an API token's identifier, or `00000000-0000-0000-0000-000000000000` for the system. |
| `recordedByKind` | string | What kind of actor recorded the entry. `person`: a person signed in; `token`: an API token of the organization; `system`: the system itself. |
| `reversedBy` | string (uuid) | The identifier of the reversal that undoes this entry; null while it has none. |
| `reverses` | string (uuid) | The identifier of the entry this reversal undoes; null for any other kind. |
| `reversible` | boolean | Whether the entry can be reversed through the API: false for a reversal, for an entry reversed already, and for an entry an operation recorded, including the capture of a hold that comes from an operation, which only that operation undoes. |
| `sealNumber` | integer (int64) | The number of the seal that holds the entry; null while it waits for a seal. |
| `tAccounts` | object[] | The entry's T accounts, one per account and currency, in the order each first appears in the lines. |
| `tAccounts[].account` | object | The account, as it is now. |
| `tAccounts[].account.code` | string | The account's code. |
| `tAccounts[].account.id` | string (uuid) | The account's identifier. |
| `tAccounts[].account.name` | string | The account's name, as it is now. |
| `tAccounts[].account.origin` | string | Who manages the account. `system`: part of the chart every organization starts with, never renamed, closed or reopened through the API; `custom`: created by the organization; `wallet`: a wallet's account, opened with the wallet and closed or reopened only through it. |
| `tAccounts[].account.purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `tAccounts[].change` | integer (int64) | What the lines do to the balance on the account's normal side, in the minor unit of its currency: positive when it grows, negative when it falls. |
| `tAccounts[].credits` | object[] | The account's credit lines in this currency, the right side of the T, in recording order. |
| `tAccounts[].credits[].amount` | integer (int64) | The line's amount, in the minor unit of its currency. |
| `tAccounts[].credits[].entryId` | string (uuid) | The identifier of the entry the line belongs to. |
| `tAccounts[].credits[].number` | integer (int32) | The line's number in its entry. |
| `tAccounts[].currency` | string | The currency, by its ISO 4217 code. |
| `tAccounts[].debits` | object[] | The account's debit lines in this currency, the left side of the T, in recording order. |
| `tAccounts[].debits[].amount` | integer (int64) | The line's amount, in the minor unit of its currency. |
| `tAccounts[].debits[].entryId` | string (uuid) | The identifier of the entry the line belongs to. |
| `tAccounts[].debits[].number` | integer (int32) | The line's number in its entry. |
| `tAccounts[].effect` | string | What the lines do to the balance. `increase`: it grows; `decrease`: it falls; `none`: it does not change. |
| `tAccounts[].normalSide` | string | The side on which the balance grows, set by the type. `debit`: debits raise the balance, for assets and expenses; `credit`: credits raise it, for the other types. |
| `tAccounts[].totalCredits` | integer (int64) | The sum of the credit lines, in the minor unit of its currency. |
| `tAccounts[].totalDebits` | integer (int64) | The sum of the debit lines, in the minor unit of its currency. |
| `tAccounts[].type` | string | The account's class in the chart, the same as its parent's. `asset`: what the organization owns or is owed; `liability`: what it owes; `equity`: the owners' stake; `income`: what it earns; `expense`: what it spends. |
| `totals` | object[] | What the entry moves, one total per currency, ordered by currency. |
| `totals[].amount` | integer (int64) | The total of the entry's debit lines in this currency, equal to the total of its credit lines, in the minor unit of its currency. |
| `totals[].currency` | string | The currency, by its ISO 4217 code. |

**Errors**

Of its own: [`entry-not-found`](../problems.md#entry-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/entries/019ae000-0000-7000-8000-000000000030"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000030",
  "kind": "manual",
  "description": "Cleaning supplies for the Laureles branch, paid from the bank",
  "recordedAt": "2026-12-02T15:12:55Z",
  "recordedBy": "019ae000-0000-7000-8000-000000000003",
  "recordedByKind": "token",
  "origin": null,
  "reverses": null,
  "reversedBy": null,
  "reversible": true,
  "totals": [
    {
      "currency": "COP",
      "amount": 18450000
    }
  ],
  "lines": [
    {
      "number": 1,
      "account": {
        "id": "019ae000-0000-7000-8000-000000000028",
        "code": "5000.10",
        "name": "Cleaning and coffee supplies, Laureles branch",
        "origin": "custom",
        "purpose": null
      },
      "side": "debit",
      "amount": 18450000,
      "currency": "COP"
    },
    {
      "number": 2,
      "account": {
        "id": "019ae000-0000-7000-8000-000000000007",
        "code": "1200",
        "name": "Payout bank",
        "origin": "system",
        "purpose": "payout_bank"
      },
      "side": "credit",
      "amount": 18450000,
      "currency": "COP"
    }
  ],
  "sealNumber": null,
  "tAccounts": [
    {
      "account": {
        "id": "019ae000-0000-7000-8000-000000000028",
        "code": "5000.10",
        "name": "Cleaning and coffee supplies, Laureles branch",
        "origin": "custom",
        "purpose": null
      },
      "currency": "COP",
      "type": "expense",
      "normalSide": "debit",
      "debits": [
        {
          "entryId": "019ae000-0000-7000-8000-000000000030",
          "number": 1,
          "amount": 18450000
        }
      ],
      "credits": [],
      "totalDebits": 18450000,
      "totalCredits": 0,
      "change": 18450000,
      "effect": "increase"
    },
    {
      "account": {
        "id": "019ae000-0000-7000-8000-000000000007",
        "code": "1200",
        "name": "Payout bank",
        "origin": "system",
        "purpose": "payout_bank"
      },
      "currency": "COP",
      "type": "asset",
      "normalSide": "debit",
      "debits": [],
      "credits": [
        {
          "entryId": "019ae000-0000-7000-8000-000000000030",
          "number": 2,
          "amount": 18450000
        }
      ],
      "totalDebits": 0,
      "totalCredits": 18450000,
      "change": -18450000,
      "effect": "decrease"
    }
  ],
  "checks": [
    {
      "currency": "COP",
      "debits": 18450000,
      "credits": 18450000,
      "balanced": true
    }
  ]
}
```

## `POST /api/v1/entries/{entryId}/reverse`

**Reverses a journal entry**

Records a reversal: a new entry with the original's lines on their opposite sides, linked to the original through `reverses` and `reversedBy`; the original is never changed. An entry is reversed once, a reversal is not reversed, and an entry an operation recorded is undone only by that operation. The body may be left out. Answers 201 with the reversal.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `entries.record`; a session or an API token | required | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `entryId` | path | string (uuid), required | The entry's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string, required | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. Required: a request without it is answered 400 idempotency-key-required. |

**Request body** (`application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `description` | string | What the reversal records, at most 200 characters; surrounding spaces are dropped. Left out or blank, the reversal takes the original entry's description. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `checks` | object[] | The entry's debits and credits, one check per currency, ordered by currency. |
| `checks[].balanced` | boolean | Whether the debits equal the credits. |
| `checks[].credits` | integer (int64) | The sum of the credit lines in this currency, in the minor unit of its currency. |
| `checks[].currency` | string | The currency, by its ISO 4217 code. |
| `checks[].debits` | integer (int64) | The sum of the debit lines in this currency, in the minor unit of its currency. |
| `description` | string | What the entry records; a reversal recorded without one has the original's. |
| `id` | string (uuid) | The entry's identifier. |
| `kind` | string | Why the entry exists. `manual`: recorded by hand through the API; `reversal`: undoes another entry; `hold_capture`: moves the money a hold set aside; `incoming_payment`: credits an incoming payment the simulated instant-payment rail settled; `payment_return`: gives back, through the rail, a payment that could not be applied, or what a returned payment was charged; `payout_request`: takes a payout's money out of its wallet into payouts in transit; `payout_cancellation`: gives back the money of a payout cancelled before any batch; `payout_settlement`: records that the simulated bank paid a payout, from the payout bank account; `payout_rejection`: gives back the money of a payout the bank rejected; `payout_return`: gives back, from the payout bank account, the money of a payout the bank returned after paying it; `reconciliation_adjustment`: settles a difference reconciliation found between the rail's clearing account and its settlement file. |
| `lines` | object[] | The entry's lines, by number. |
| `lines[].account` | object | The account the line moves, as it is now. |
| `lines[].account.code` | string | The account's code. |
| `lines[].account.id` | string (uuid) | The account's identifier. |
| `lines[].account.name` | string | The account's name, as it is now. |
| `lines[].account.origin` | string | Who manages the account. `system`: part of the chart every organization starts with, never renamed, closed or reopened through the API; `custom`: created by the organization; `wallet`: a wallet's account, opened with the wallet and closed or reopened only through it. |
| `lines[].account.purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `lines[].amount` | integer (int64) | The line's amount, in the minor unit of its currency. |
| `lines[].currency` | string | The currency, by its ISO 4217 code. |
| `lines[].number` | integer (int32) | The line's number in the entry, from 1, in the order the lines were given. |
| `lines[].side` | string | The side of the line. `debit`: raises an asset or expense account and lowers the others; `credit`: raises a liability, equity or income account and lowers the others. |
| `origin` | object | The operation the entry comes from; null for manual entries and reversals. |
| `origin.id` | string (uuid) | The operation's identifier: the hold's, the payment's, the return's, the refund's, the payout's or the adjustment's. |
| `origin.type` | string | The type of operation, in lowercase words joined by underscores. The API writes these: `hold`: the hold whose capture the entry records; `incoming_payment`: an incoming payment; `payment_return`: the return of an incoming payment; `payment_refund`: the refund of part or all of an incoming payment, which only holds come from; `payout`: a payout by bank batch; `reconciliation_resolution`: the approved adjustment of a reconciliation difference. |
| `recordedAt` | string (date-time) | When the entry was recorded; an entry has no other date. |
| `recordedBy` | string (uuid) | Who recorded the entry: a person's or an API token's identifier, or `00000000-0000-0000-0000-000000000000` for the system. |
| `recordedByKind` | string | What kind of actor recorded the entry. `person`: a person signed in; `token`: an API token of the organization; `system`: the system itself. |
| `reversedBy` | string (uuid) | The identifier of the reversal that undoes this entry; null while it has none. |
| `reverses` | string (uuid) | The identifier of the entry this reversal undoes; null for any other kind. |
| `reversible` | boolean | Whether the entry can be reversed through the API: false for a reversal, for an entry reversed already, and for an entry an operation recorded, including the capture of a hold that comes from an operation, which only that operation undoes. |
| `sealNumber` | integer (int64) | The number of the seal that holds the entry; null while it waits for a seal. |
| `tAccounts` | object[] | The entry's T accounts, one per account and currency, in the order each first appears in the lines. |
| `tAccounts[].account` | object | The account, as it is now. |
| `tAccounts[].account.code` | string | The account's code. |
| `tAccounts[].account.id` | string (uuid) | The account's identifier. |
| `tAccounts[].account.name` | string | The account's name, as it is now. |
| `tAccounts[].account.origin` | string | Who manages the account. `system`: part of the chart every organization starts with, never renamed, closed or reopened through the API; `custom`: created by the organization; `wallet`: a wallet's account, opened with the wallet and closed or reopened only through it. |
| `tAccounts[].account.purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `tAccounts[].change` | integer (int64) | What the lines do to the balance on the account's normal side, in the minor unit of its currency: positive when it grows, negative when it falls. |
| `tAccounts[].credits` | object[] | The account's credit lines in this currency, the right side of the T, in recording order. |
| `tAccounts[].credits[].amount` | integer (int64) | The line's amount, in the minor unit of its currency. |
| `tAccounts[].credits[].entryId` | string (uuid) | The identifier of the entry the line belongs to. |
| `tAccounts[].credits[].number` | integer (int32) | The line's number in its entry. |
| `tAccounts[].currency` | string | The currency, by its ISO 4217 code. |
| `tAccounts[].debits` | object[] | The account's debit lines in this currency, the left side of the T, in recording order. |
| `tAccounts[].debits[].amount` | integer (int64) | The line's amount, in the minor unit of its currency. |
| `tAccounts[].debits[].entryId` | string (uuid) | The identifier of the entry the line belongs to. |
| `tAccounts[].debits[].number` | integer (int32) | The line's number in its entry. |
| `tAccounts[].effect` | string | What the lines do to the balance. `increase`: it grows; `decrease`: it falls; `none`: it does not change. |
| `tAccounts[].normalSide` | string | The side on which the balance grows, set by the type. `debit`: debits raise the balance, for assets and expenses; `credit`: credits raise it, for the other types. |
| `tAccounts[].totalCredits` | integer (int64) | The sum of the credit lines, in the minor unit of its currency. |
| `tAccounts[].totalDebits` | integer (int64) | The sum of the debit lines, in the minor unit of its currency. |
| `tAccounts[].type` | string | The account's class in the chart, the same as its parent's. `asset`: what the organization owns or is owed; `liability`: what it owes; `equity`: the owners' stake; `income`: what it earns; `expense`: what it spends. |
| `totals` | object[] | What the entry moves, one total per currency, ordered by currency. |
| `totals[].amount` | integer (int64) | The total of the entry's debit lines in this currency, equal to the total of its credit lines, in the minor unit of its currency. |
| `totals[].currency` | string | The currency, by its ISO 4217 code. |

**Errors**

Of its own: [`entry-not-found`](../problems.md#entry-not-found) (404), [`entry-from-operation`](../problems.md#entry-from-operation) (409), [`reversal-not-reversible`](../problems.md#reversal-not-reversible) (409), [`entry-already-reversed`](../problems.md#entry-already-reversed) (409), [`account-closed`](../problems.md#account-closed) (422), [`insufficient-funds`](../problems.md#insufficient-funds) (422), [`amount-out-of-range`](../problems.md#amount-out-of-range) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Body, JSON, Credential, Write, Permission, Organization, Key required.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-reversal-0001' -H 'Content-Type: application/json' "$API/entries/019ae000-0000-7000-8000-000000000030/reverse" \
  -d '{"description":"The cleaning supplies were charged to the wrong branch"}'
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000040",
  "kind": "reversal",
  "description": "The cleaning supplies were charged to the wrong branch",
  "recordedAt": "2026-12-02T15:13:10Z",
  "recordedBy": "019ae000-0000-7000-8000-000000000003",
  "recordedByKind": "token",
  "origin": null,
  "reverses": "019ae000-0000-7000-8000-000000000030",
  "reversedBy": null,
  "reversible": false,
  "totals": [
    {
      "currency": "COP",
      "amount": 18450000
    }
  ],
  "lines": [
    {
      "number": 1,
      "account": {
        "id": "019ae000-0000-7000-8000-000000000028",
        "code": "5000.10",
        "name": "Cleaning and coffee supplies, Laureles branch",
        "origin": "custom",
        "purpose": null
      },
      "side": "credit",
      "amount": 18450000,
      "currency": "COP"
    },
    {
      "number": 2,
      "account": {
        "id": "019ae000-0000-7000-8000-000000000007",
        "code": "1200",
        "name": "Payout bank",
        "origin": "system",
        "purpose": "payout_bank"
      },
      "side": "debit",
      "amount": 18450000,
      "currency": "COP"
    }
  ],
  "sealNumber": null,
  "tAccounts": [
    {
      "account": {
        "id": "019ae000-0000-7000-8000-000000000028",
        "code": "5000.10",
        "name": "Cleaning and coffee supplies, Laureles branch",
        "origin": "custom",
        "purpose": null
      },
      "currency": "COP",
      "type": "expense",
      "normalSide": "debit",
      "debits": [],
      "credits": [
        {
          "entryId": "019ae000-0000-7000-8000-000000000040",
          "number": 1,
          "amount": 18450000
        }
      ],
      "totalDebits": 0,
      "totalCredits": 18450000,
      "change": -18450000,
      "effect": "decrease"
    },
    {
      "account": {
        "id": "019ae000-0000-7000-8000-000000000007",
        "code": "1200",
        "name": "Payout bank",
        "origin": "system",
        "purpose": "payout_bank"
      },
      "currency": "COP",
      "type": "asset",
      "normalSide": "debit",
      "debits": [
        {
          "entryId": "019ae000-0000-7000-8000-000000000040",
          "number": 2,
          "amount": 18450000
        }
      ],
      "credits": [],
      "totalDebits": 18450000,
      "totalCredits": 0,
      "change": 18450000,
      "effect": "increase"
    }
  ],
  "checks": [
    {
      "currency": "COP",
      "debits": 18450000,
      "credits": 18450000,
      "balanced": true
    }
  ]
}
```
