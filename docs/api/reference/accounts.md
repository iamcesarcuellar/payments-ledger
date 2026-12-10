# Accounts

[Español](../../es/api/reference/accounts.md)

The chart of accounts and the currencies it keeps.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/accounts`](#get-apiv1accounts) | Lists the organization's chart of accounts, without wallet accounts |
| [`POST /api/v1/accounts`](#post-apiv1accounts) | Creates an account of the organization's own under a group of the chart |
| [`GET /api/v1/accounts/{accountId}`](#get-apiv1accountsaccountid) | Reads an account, with its balance or its totals |
| [`PATCH /api/v1/accounts/{accountId}`](#patch-apiv1accountsaccountid) | Renames an account |
| [`POST /api/v1/accounts/{accountId}/close`](#post-apiv1accountsaccountidclose) | Closes an account |
| [`POST /api/v1/accounts/{accountId}/reopen`](#post-apiv1accountsaccountidreopen) | Reopens a closed account |
| [`GET /api/v1/currencies`](#get-apiv1currencies) | Lists the currencies accounts and wallets can hold |

## `GET /api/v1/accounts`

**Lists the organization's chart of accounts, without wallet accounts**

Lists every account of the chart except wallets' accounts, ordered by code; each account's `parentId` names the group it sits under. A posting account carries its balance, and a group its totals per currency, which include wallets' accounts.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `accounts.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The items, ordered by code. |
| `items[].balance` | object | The posting account's balance; null for a group, and when the caller lacks the `entries.view` permission. |
| `items[].balance.available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `items[].balance.balance` | integer (int64) | The ledger balance on the account's normal side, in the minor unit of its currency: debits minus credits on a debit-normal account, credits minus debits on a credit-normal one. |
| `items[].balance.credits` | integer (int64) | The total of the account's credit lines, in the minor unit of its currency. |
| `items[].balance.debits` | integer (int64) | The total of the account's debit lines, in the minor unit of its currency. |
| `items[].balance.held` | integer (int64) | What holds set aside of the balance, in the minor unit of its currency; always zero on an account without the `non_negative` constraint. |
| `items[].balanceConstraint` | string | What the ledger enforces on the balance. `none`: the balance may go below zero; `non_negative`: the balance, less what holds set aside, may not go below zero. Groups and system accounts have `none`, and wallets' accounts `non_negative`. |
| `items[].closedAt` | string (date-time) | When the account was closed; null while it is active. |
| `items[].code` | string | The account's code, unique in the organization: four digits for a system account; for any other, its parent's code, a dot and a segment, such as `2100.0000001` for a wallet's account. |
| `items[].createdAt` | string (date-time) | When the account was created. |
| `items[].currency` | string | The currency, by its ISO 4217 code; null for a group. |
| `items[].id` | string (uuid) | The account's identifier. |
| `items[].kind` | string | Whether the account gathers other accounts or receives entries. `group`: gathers other accounts and receives no entries; `posting`: receives entries, in one currency. |
| `items[].name` | string | The account's name; a wallet's account has its holder's name. |
| `items[].normalSide` | string | The side on which the balance grows, set by the type. `debit`: debits raise the balance, for assets and expenses; `credit`: credits raise it, for the other types. |
| `items[].origin` | string | Who manages the account. `system`: part of the chart every organization starts with, never renamed, closed or reopened through the API; `custom`: created by the organization; `wallet`: a wallet's account, opened with the wallet and closed or reopened only through it. |
| `items[].parentId` | string (uuid) | The identifier of the group the account sits under; null for the top group of each type. |
| `items[].purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `items[].status` | string | Whether the account takes entries. `active`: it takes new entries; `closed`: it takes no new entries until it is reopened. Accounts are never deleted. |
| `items[].totals` | object[] | The totals of the posting accounts beneath the group, wallets' accounts included, one per currency, ordered by currency; empty when no posting account is beneath. Null for a posting account, and when the caller lacks the `entries.view` permission. |
| `items[].totals[].available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `items[].totals[].balance` | integer (int64) | The sum of the balances of the posting accounts beneath the group in this currency, in the minor unit of its currency. |
| `items[].totals[].currency` | string | The currency, by its ISO 4217 code. |
| `items[].totals[].held` | integer (int64) | What holds set aside of those balances, in the minor unit of its currency. |
| `items[].type` | string | The account's class in the chart, the same as its parent's. `asset`: what the organization owns or is owed; `liability`: what it owes; `equity`: the owners' stake; `income`: what it earns; `expense`: what it spends. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/accounts"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000005",
      "code": "1000",
      "name": "Assets",
      "type": "asset",
      "normalSide": "debit",
      "kind": "group",
      "currency": null,
      "parentId": null,
      "balanceConstraint": "none",
      "origin": "system",
      "purpose": "assets",
      "status": "active",
      "createdAt": "2026-12-02T15:05:00Z",
      "closedAt": null,
      "balance": null,
      "totals": [
        {
          "currency": "COP",
          "balance": 2860030000,
          "held": 0,
          "available": 2860030000
        },
        {
          "currency": "USD",
          "balance": 0,
          "held": 0,
          "available": 0
        }
      ]
    },
    {
      "id": "019ae000-0000-7000-8000-000000000006",
      "code": "1100",
      "name": "Instant-payment rail clearing",
      "type": "asset",
      "normalSide": "debit",
      "kind": "posting",
      "currency": "COP",
      "parentId": "019ae000-0000-7000-8000-000000000005",
      "balanceConstraint": "none",
      "origin": "system",
      "purpose": "rail_clearing",
      "status": "active",
      "createdAt": "2026-12-02T15:05:00Z",
      "closedAt": null,
      "balance": {
        "debits": 415720000,
        "credits": 358690000,
        "balance": 57030000,
        "held": 0,
        "available": 57030000
      },
      "totals": null
    },
    {
      "id": "019ae000-0000-7000-8000-000000000007",
      "code": "1200",
      "name": "Payout bank",
      "type": "asset",
      "normalSide": "debit",
      "kind": "posting",
      "currency": "COP",
      "parentId": "019ae000-0000-7000-8000-000000000005",
      "balanceConstraint": "none",
      "origin": "system",
      "purpose": "payout_bank",
      "status": "active",
      "createdAt": "2026-12-02T15:05:00Z",
      "closedAt": null,
      "balance": {
        "debits": 2868000000,
        "credits": 65000000,
        "balance": 2803000000,
        "held": 0,
        "available": 2803000000
      },
      "totals": null
    }
  ]
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/accounts.json) has them whole.

**Example: `permission-denied`**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/accounts"
```

```http
HTTP/1.1 403
Content-Type: application/problem+json

{
  "detail": "This API token's scopes do not include accounts.view.",
  "status": 403,
  "title": "Permission denied",
  "type": "https://github.com/iamcesarcuellar/payments-ledger/blob/main/docs/api/problems.md#permission-denied",
  "permission": "accounts.view"
}
```

## `POST /api/v1/accounts`

**Creates an account of the organization's own under a group of the chart**

Creates a group, or a posting account in one currency, under an active group of the chart other than the customer and merchant wallet groups. The account takes the group's type, starts active and has the origin `custom`. Answers 201 with the created account.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `accounts.manage`; a session or an API token | optional | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `balanceConstraint` | string | What the ledger enforces on the account's balance. `none`: the balance may go below zero; `non_negative`: the balance, less what holds set aside, may not go below zero. Left out means `none`, the only value a group takes. |
| `code` | string, required | The account's code, at most 64 characters: the parent's code, a dot and 1 to 12 letters or digits, such as `5000.TRAVEL`. Surrounding spaces are dropped and letters are uppercased; no other account of the organization may have the code. |
| `currency` | string | The currency, by its ISO 4217 code, in upper or lower case: one of the currencies the API lists. A posting account needs one and a group takes none; a blank value counts as left out. |
| `kind` | string, required | Whether the account gathers other accounts or receives entries. `group`: gathers other accounts and receives no entries; `posting`: receives entries, in one currency. |
| `name` | string, required | The account's name, at most 120 characters; surrounding spaces are dropped. |
| `parentId` | string (uuid), required | The identifier of the group the account goes under: an active group of the chart, other than the customer and merchant wallet groups. The account takes the group's type. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `balance` | object | The posting account's balance; null for a group, and when the caller lacks the `entries.view` permission. |
| `balance.available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `balance.balance` | integer (int64) | The ledger balance on the account's normal side, in the minor unit of its currency: debits minus credits on a debit-normal account, credits minus debits on a credit-normal one. |
| `balance.credits` | integer (int64) | The total of the account's credit lines, in the minor unit of its currency. |
| `balance.debits` | integer (int64) | The total of the account's debit lines, in the minor unit of its currency. |
| `balance.held` | integer (int64) | What holds set aside of the balance, in the minor unit of its currency; always zero on an account without the `non_negative` constraint. |
| `balanceConstraint` | string | What the ledger enforces on the balance. `none`: the balance may go below zero; `non_negative`: the balance, less what holds set aside, may not go below zero. Groups and system accounts have `none`, and wallets' accounts `non_negative`. |
| `closedAt` | string (date-time) | When the account was closed; null while it is active. |
| `code` | string | The account's code, unique in the organization: four digits for a system account; for any other, its parent's code, a dot and a segment, such as `2100.0000001` for a wallet's account. |
| `createdAt` | string (date-time) | When the account was created. |
| `currency` | string | The currency, by its ISO 4217 code; null for a group. |
| `id` | string (uuid) | The account's identifier. |
| `kind` | string | Whether the account gathers other accounts or receives entries. `group`: gathers other accounts and receives no entries; `posting`: receives entries, in one currency. |
| `name` | string | The account's name; a wallet's account has its holder's name. |
| `normalSide` | string | The side on which the balance grows, set by the type. `debit`: debits raise the balance, for assets and expenses; `credit`: credits raise it, for the other types. |
| `origin` | string | Who manages the account. `system`: part of the chart every organization starts with, never renamed, closed or reopened through the API; `custom`: created by the organization; `wallet`: a wallet's account, opened with the wallet and closed or reopened only through it. |
| `parentId` | string (uuid) | The identifier of the group the account sits under; null for the top group of each type. |
| `purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `status` | string | Whether the account takes entries. `active`: it takes new entries; `closed`: it takes no new entries until it is reopened. Accounts are never deleted. |
| `totals` | object[] | The totals of the posting accounts beneath the group, wallets' accounts included, one per currency, ordered by currency; empty when no posting account is beneath. Null for a posting account, and when the caller lacks the `entries.view` permission. |
| `totals[].available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `totals[].balance` | integer (int64) | The sum of the balances of the posting accounts beneath the group in this currency, in the minor unit of its currency. |
| `totals[].currency` | string | The currency, by its ISO 4217 code. |
| `totals[].held` | integer (int64) | What holds set aside of those balances, in the minor unit of its currency. |
| `type` | string | The account's class in the chart, the same as its parent's. `asset`: what the organization owns or is owed; `liability`: what it owes; `equity`: the owners' stake; `income`: what it earns; `expense`: what it spends. |

**Errors**

Of its own: [`parent-account-closed`](../problems.md#parent-account-closed) (409), [`account-code-taken`](../problems.md#account-code-taken) (409), [`parent-account-not-found`](../problems.md#parent-account-not-found) (422), [`parent-not-a-group`](../problems.md#parent-not-a-group) (422), [`parent-reserved-for-wallets`](../problems.md#parent-reserved-for-wallets) (422), [`currency-not-supported`](../problems.md#currency-not-supported) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Body, JSON, Credential, Write, Permission, Organization, Key optional.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/accounts" \
  --data-binary @- <<'JSON'
{
  "code": "5000.10",
  "name": "Cleaning supplies, Laureles branch",
  "kind": "posting",
  "parentId": "019ae000-0000-7000-8000-000000000023",
  "currency": "COP",
  "balanceConstraint": "none"
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000028",
  "code": "5000.10",
  "name": "Cleaning supplies, Laureles branch",
  "type": "expense",
  "normalSide": "debit",
  "kind": "posting",
  "currency": "COP",
  "parentId": "019ae000-0000-7000-8000-000000000023",
  "balanceConstraint": "none",
  "origin": "custom",
  "purpose": null,
  "status": "active",
  "createdAt": "2026-12-02T15:11:55Z",
  "closedAt": null,
  "balance": {
    "debits": 0,
    "credits": 0,
    "balance": 0,
    "held": 0,
    "available": 0
  },
  "totals": null
}
```

**Example: `invalid-request`**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/accounts" \
  --data-binary @- <<'JSON'
{
  "code": "",
  "name": "Petty cash, Laureles branch",
  "kind": "posting",
  "parentId": "019ae000-0000-7000-8000-000000000023"
}
JSON
```

```http
HTTP/1.1 400
Content-Type: application/problem+json

{
  "detail": "One or more fields of the request are not valid.",
  "status": 400,
  "title": "The request is not valid",
  "type": "https://github.com/iamcesarcuellar/payments-ledger/blob/main/docs/api/problems.md#invalid-request",
  "errors": [
    {
      "pointer": "#/code",
      "code": "NotBlank",
      "detail": "must not be blank"
    }
  ]
}
```

## `GET /api/v1/accounts/{accountId}`

**Reads an account, with its balance or its totals**

Reads one account of the organization, wallets' accounts included. A posting account carries its balance, and a group its totals per currency.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `accounts.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `accountId` | path | string (uuid), required | The account's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `balance` | object | The posting account's balance; null for a group, and when the caller lacks the `entries.view` permission. |
| `balance.available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `balance.balance` | integer (int64) | The ledger balance on the account's normal side, in the minor unit of its currency: debits minus credits on a debit-normal account, credits minus debits on a credit-normal one. |
| `balance.credits` | integer (int64) | The total of the account's credit lines, in the minor unit of its currency. |
| `balance.debits` | integer (int64) | The total of the account's debit lines, in the minor unit of its currency. |
| `balance.held` | integer (int64) | What holds set aside of the balance, in the minor unit of its currency; always zero on an account without the `non_negative` constraint. |
| `balanceConstraint` | string | What the ledger enforces on the balance. `none`: the balance may go below zero; `non_negative`: the balance, less what holds set aside, may not go below zero. Groups and system accounts have `none`, and wallets' accounts `non_negative`. |
| `closedAt` | string (date-time) | When the account was closed; null while it is active. |
| `code` | string | The account's code, unique in the organization: four digits for a system account; for any other, its parent's code, a dot and a segment, such as `2100.0000001` for a wallet's account. |
| `createdAt` | string (date-time) | When the account was created. |
| `currency` | string | The currency, by its ISO 4217 code; null for a group. |
| `id` | string (uuid) | The account's identifier. |
| `kind` | string | Whether the account gathers other accounts or receives entries. `group`: gathers other accounts and receives no entries; `posting`: receives entries, in one currency. |
| `name` | string | The account's name; a wallet's account has its holder's name. |
| `normalSide` | string | The side on which the balance grows, set by the type. `debit`: debits raise the balance, for assets and expenses; `credit`: credits raise it, for the other types. |
| `origin` | string | Who manages the account. `system`: part of the chart every organization starts with, never renamed, closed or reopened through the API; `custom`: created by the organization; `wallet`: a wallet's account, opened with the wallet and closed or reopened only through it. |
| `parentId` | string (uuid) | The identifier of the group the account sits under; null for the top group of each type. |
| `purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `status` | string | Whether the account takes entries. `active`: it takes new entries; `closed`: it takes no new entries until it is reopened. Accounts are never deleted. |
| `totals` | object[] | The totals of the posting accounts beneath the group, wallets' accounts included, one per currency, ordered by currency; empty when no posting account is beneath. Null for a posting account, and when the caller lacks the `entries.view` permission. |
| `totals[].available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `totals[].balance` | integer (int64) | The sum of the balances of the posting accounts beneath the group in this currency, in the minor unit of its currency. |
| `totals[].currency` | string | The currency, by its ISO 4217 code. |
| `totals[].held` | integer (int64) | What holds set aside of those balances, in the minor unit of its currency. |
| `type` | string | The account's class in the chart, the same as its parent's. `asset`: what the organization owns or is owed; `liability`: what it owes; `equity`: the owners' stake; `income`: what it earns; `expense`: what it spends. |

**Errors**

Of its own: [`account-not-found`](../problems.md#account-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/accounts/019ae000-0000-7000-8000-000000000028"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000028",
  "code": "5000.10",
  "name": "Cleaning supplies, Laureles branch",
  "type": "expense",
  "normalSide": "debit",
  "kind": "posting",
  "currency": "COP",
  "parentId": "019ae000-0000-7000-8000-000000000023",
  "balanceConstraint": "none",
  "origin": "custom",
  "purpose": null,
  "status": "active",
  "createdAt": "2026-12-02T15:11:55Z",
  "closedAt": null,
  "balance": {
    "debits": 0,
    "credits": 0,
    "balance": 0,
    "held": 0,
    "available": 0
  },
  "totals": null
}
```

## `PATCH /api/v1/accounts/{accountId}`

**Renames an account**

Renames an account the organization created, active or closed; system accounts and wallets' accounts cannot be renamed. Nothing but the name changes.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `accounts.manage`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `accountId` | path | string (uuid), required | The account's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `name` | string, required | The account's new name, at most 120 characters; surrounding spaces are dropped. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `balance` | object | The posting account's balance; null for a group, and when the caller lacks the `entries.view` permission. |
| `balance.available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `balance.balance` | integer (int64) | The ledger balance on the account's normal side, in the minor unit of its currency: debits minus credits on a debit-normal account, credits minus debits on a credit-normal one. |
| `balance.credits` | integer (int64) | The total of the account's credit lines, in the minor unit of its currency. |
| `balance.debits` | integer (int64) | The total of the account's debit lines, in the minor unit of its currency. |
| `balance.held` | integer (int64) | What holds set aside of the balance, in the minor unit of its currency; always zero on an account without the `non_negative` constraint. |
| `balanceConstraint` | string | What the ledger enforces on the balance. `none`: the balance may go below zero; `non_negative`: the balance, less what holds set aside, may not go below zero. Groups and system accounts have `none`, and wallets' accounts `non_negative`. |
| `closedAt` | string (date-time) | When the account was closed; null while it is active. |
| `code` | string | The account's code, unique in the organization: four digits for a system account; for any other, its parent's code, a dot and a segment, such as `2100.0000001` for a wallet's account. |
| `createdAt` | string (date-time) | When the account was created. |
| `currency` | string | The currency, by its ISO 4217 code; null for a group. |
| `id` | string (uuid) | The account's identifier. |
| `kind` | string | Whether the account gathers other accounts or receives entries. `group`: gathers other accounts and receives no entries; `posting`: receives entries, in one currency. |
| `name` | string | The account's name; a wallet's account has its holder's name. |
| `normalSide` | string | The side on which the balance grows, set by the type. `debit`: debits raise the balance, for assets and expenses; `credit`: credits raise it, for the other types. |
| `origin` | string | Who manages the account. `system`: part of the chart every organization starts with, never renamed, closed or reopened through the API; `custom`: created by the organization; `wallet`: a wallet's account, opened with the wallet and closed or reopened only through it. |
| `parentId` | string (uuid) | The identifier of the group the account sits under; null for the top group of each type. |
| `purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `status` | string | Whether the account takes entries. `active`: it takes new entries; `closed`: it takes no new entries until it is reopened. Accounts are never deleted. |
| `totals` | object[] | The totals of the posting accounts beneath the group, wallets' accounts included, one per currency, ordered by currency; empty when no posting account is beneath. Null for a posting account, and when the caller lacks the `entries.view` permission. |
| `totals[].available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `totals[].balance` | integer (int64) | The sum of the balances of the posting accounts beneath the group in this currency, in the minor unit of its currency. |
| `totals[].currency` | string | The currency, by its ISO 4217 code. |
| `totals[].held` | integer (int64) | What holds set aside of those balances, in the minor unit of its currency. |
| `type` | string | The account's class in the chart, the same as its parent's. `asset`: what the organization owns or is owed; `liability`: what it owes; `equity`: the owners' stake; `income`: what it earns; `expense`: what it spends. |

**Errors**

Of its own: [`account-not-found`](../problems.md#account-not-found) (404), [`system-account-locked`](../problems.md#system-account-locked) (409), [`wallet-account-locked`](../problems.md#wallet-account-locked) (409); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Body, JSON, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X PATCH -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/accounts/019ae000-0000-7000-8000-000000000028" \
  -d '{"name":"Cleaning and coffee supplies, Laureles branch"}'
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000028",
  "code": "5000.10",
  "name": "Cleaning and coffee supplies, Laureles branch",
  "type": "expense",
  "normalSide": "debit",
  "kind": "posting",
  "currency": "COP",
  "parentId": "019ae000-0000-7000-8000-000000000023",
  "balanceConstraint": "none",
  "origin": "custom",
  "purpose": null,
  "status": "active",
  "createdAt": "2026-12-02T15:11:55Z",
  "closedAt": null,
  "balance": {
    "debits": 0,
    "credits": 0,
    "balance": 0,
    "held": 0,
    "available": 0
  },
  "totals": null
}
```

## `POST /api/v1/accounts/{accountId}/close`

**Closes an account**

Closes an account the organization created, so that it takes no new entries; the account is kept and can be reopened. A group closes only when every account inside it is closed, and a posting account only at a zero balance. Closing a closed account changes nothing.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `accounts.manage`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `accountId` | path | string (uuid), required | The account's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `balance` | object | The posting account's balance; null for a group, and when the caller lacks the `entries.view` permission. |
| `balance.available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `balance.balance` | integer (int64) | The ledger balance on the account's normal side, in the minor unit of its currency: debits minus credits on a debit-normal account, credits minus debits on a credit-normal one. |
| `balance.credits` | integer (int64) | The total of the account's credit lines, in the minor unit of its currency. |
| `balance.debits` | integer (int64) | The total of the account's debit lines, in the minor unit of its currency. |
| `balance.held` | integer (int64) | What holds set aside of the balance, in the minor unit of its currency; always zero on an account without the `non_negative` constraint. |
| `balanceConstraint` | string | What the ledger enforces on the balance. `none`: the balance may go below zero; `non_negative`: the balance, less what holds set aside, may not go below zero. Groups and system accounts have `none`, and wallets' accounts `non_negative`. |
| `closedAt` | string (date-time) | When the account was closed; null while it is active. |
| `code` | string | The account's code, unique in the organization: four digits for a system account; for any other, its parent's code, a dot and a segment, such as `2100.0000001` for a wallet's account. |
| `createdAt` | string (date-time) | When the account was created. |
| `currency` | string | The currency, by its ISO 4217 code; null for a group. |
| `id` | string (uuid) | The account's identifier. |
| `kind` | string | Whether the account gathers other accounts or receives entries. `group`: gathers other accounts and receives no entries; `posting`: receives entries, in one currency. |
| `name` | string | The account's name; a wallet's account has its holder's name. |
| `normalSide` | string | The side on which the balance grows, set by the type. `debit`: debits raise the balance, for assets and expenses; `credit`: credits raise it, for the other types. |
| `origin` | string | Who manages the account. `system`: part of the chart every organization starts with, never renamed, closed or reopened through the API; `custom`: created by the organization; `wallet`: a wallet's account, opened with the wallet and closed or reopened only through it. |
| `parentId` | string (uuid) | The identifier of the group the account sits under; null for the top group of each type. |
| `purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `status` | string | Whether the account takes entries. `active`: it takes new entries; `closed`: it takes no new entries until it is reopened. Accounts are never deleted. |
| `totals` | object[] | The totals of the posting accounts beneath the group, wallets' accounts included, one per currency, ordered by currency; empty when no posting account is beneath. Null for a posting account, and when the caller lacks the `entries.view` permission. |
| `totals[].available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `totals[].balance` | integer (int64) | The sum of the balances of the posting accounts beneath the group in this currency, in the minor unit of its currency. |
| `totals[].currency` | string | The currency, by its ISO 4217 code. |
| `totals[].held` | integer (int64) | What holds set aside of those balances, in the minor unit of its currency. |
| `type` | string | The account's class in the chart, the same as its parent's. `asset`: what the organization owns or is owed; `liability`: what it owes; `equity`: the owners' stake; `income`: what it earns; `expense`: what it spends. |

**Errors**

Of its own: [`account-not-found`](../problems.md#account-not-found) (404), [`system-account-locked`](../problems.md#system-account-locked) (409), [`wallet-account-locked`](../problems.md#wallet-account-locked) (409), [`account-has-active-children`](../problems.md#account-has-active-children) (409), [`account-has-balance`](../problems.md#account-has-balance) (409); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/accounts/019ae000-0000-7000-8000-000000000028/close"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000028",
  "code": "5000.10",
  "name": "Cleaning and coffee supplies, Laureles branch",
  "type": "expense",
  "normalSide": "debit",
  "kind": "posting",
  "currency": "COP",
  "parentId": "019ae000-0000-7000-8000-000000000023",
  "balanceConstraint": "none",
  "origin": "custom",
  "purpose": null,
  "status": "closed",
  "createdAt": "2026-12-02T15:11:55Z",
  "closedAt": "2026-12-02T15:12:10Z",
  "balance": {
    "debits": 0,
    "credits": 0,
    "balance": 0,
    "held": 0,
    "available": 0
  },
  "totals": null
}
```

## `POST /api/v1/accounts/{accountId}/reopen`

**Reopens a closed account**

Reopens a closed account the organization created, so that it takes entries again. The group it sits under must be active. Reopening an active account changes nothing.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `accounts.manage`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `accountId` | path | string (uuid), required | The account's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `balance` | object | The posting account's balance; null for a group, and when the caller lacks the `entries.view` permission. |
| `balance.available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `balance.balance` | integer (int64) | The ledger balance on the account's normal side, in the minor unit of its currency: debits minus credits on a debit-normal account, credits minus debits on a credit-normal one. |
| `balance.credits` | integer (int64) | The total of the account's credit lines, in the minor unit of its currency. |
| `balance.debits` | integer (int64) | The total of the account's debit lines, in the minor unit of its currency. |
| `balance.held` | integer (int64) | What holds set aside of the balance, in the minor unit of its currency; always zero on an account without the `non_negative` constraint. |
| `balanceConstraint` | string | What the ledger enforces on the balance. `none`: the balance may go below zero; `non_negative`: the balance, less what holds set aside, may not go below zero. Groups and system accounts have `none`, and wallets' accounts `non_negative`. |
| `closedAt` | string (date-time) | When the account was closed; null while it is active. |
| `code` | string | The account's code, unique in the organization: four digits for a system account; for any other, its parent's code, a dot and a segment, such as `2100.0000001` for a wallet's account. |
| `createdAt` | string (date-time) | When the account was created. |
| `currency` | string | The currency, by its ISO 4217 code; null for a group. |
| `id` | string (uuid) | The account's identifier. |
| `kind` | string | Whether the account gathers other accounts or receives entries. `group`: gathers other accounts and receives no entries; `posting`: receives entries, in one currency. |
| `name` | string | The account's name; a wallet's account has its holder's name. |
| `normalSide` | string | The side on which the balance grows, set by the type. `debit`: debits raise the balance, for assets and expenses; `credit`: credits raise it, for the other types. |
| `origin` | string | Who manages the account. `system`: part of the chart every organization starts with, never renamed, closed or reopened through the API; `custom`: created by the organization; `wallet`: a wallet's account, opened with the wallet and closed or reopened only through it. |
| `parentId` | string (uuid) | The identifier of the group the account sits under; null for the top group of each type. |
| `purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `status` | string | Whether the account takes entries. `active`: it takes new entries; `closed`: it takes no new entries until it is reopened. Accounts are never deleted. |
| `totals` | object[] | The totals of the posting accounts beneath the group, wallets' accounts included, one per currency, ordered by currency; empty when no posting account is beneath. Null for a posting account, and when the caller lacks the `entries.view` permission. |
| `totals[].available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `totals[].balance` | integer (int64) | The sum of the balances of the posting accounts beneath the group in this currency, in the minor unit of its currency. |
| `totals[].currency` | string | The currency, by its ISO 4217 code. |
| `totals[].held` | integer (int64) | What holds set aside of those balances, in the minor unit of its currency. |
| `type` | string | The account's class in the chart, the same as its parent's. `asset`: what the organization owns or is owed; `liability`: what it owes; `equity`: the owners' stake; `income`: what it earns; `expense`: what it spends. |

**Errors**

Of its own: [`account-not-found`](../problems.md#account-not-found) (404), [`system-account-locked`](../problems.md#system-account-locked) (409), [`wallet-account-locked`](../problems.md#wallet-account-locked) (409), [`parent-account-closed`](../problems.md#parent-account-closed) (409); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/accounts/019ae000-0000-7000-8000-000000000028/reopen"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000028",
  "code": "5000.10",
  "name": "Cleaning and coffee supplies, Laureles branch",
  "type": "expense",
  "normalSide": "debit",
  "kind": "posting",
  "currency": "COP",
  "parentId": "019ae000-0000-7000-8000-000000000023",
  "balanceConstraint": "none",
  "origin": "custom",
  "purpose": null,
  "status": "active",
  "createdAt": "2026-12-02T15:11:55Z",
  "closedAt": null,
  "balance": {
    "debits": 0,
    "credits": 0,
    "balance": 0,
    "held": 0,
    "available": 0
  },
  "totals": null
}
```

## `GET /api/v1/currencies`

**Lists the currencies accounts and wallets can hold**

Lists the currencies a posting account or a wallet can be opened in, ordered by code, each with the decimal places of its minor unit. The list is the same for every organization.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `accounts.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The items, ordered by code. |
| `items[].code` | string | The currency, by its ISO 4217 code. |
| `items[].minorUnits` | integer (int32) | The decimal places of the currency's minor unit, from 0 to 4: with 2, an amount of 12345 is 123.45. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/currencies"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "code": "COP",
      "minorUnits": 2
    },
    {
      "code": "USD",
      "minorUnits": 2
    }
  ]
}
```
