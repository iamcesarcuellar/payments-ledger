# Wallets

[Español](../../es/api/reference/wallets.md)

Customer and merchant wallets, their holders and documents.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/wallets`](#get-apiv1wallets) | Lists the organization's wallets |
| [`POST /api/v1/wallets`](#post-apiv1wallets) | Creates a wallet and its ledger account for a holder |
| [`GET /api/v1/wallets/{walletId}`](#get-apiv1walletswalletid) | Reads a wallet, with its holder and its account |
| [`POST /api/v1/wallets/{walletId}/close`](#post-apiv1walletswalletidclose) | Closes a wallet |
| [`PUT /api/v1/wallets/{walletId}/holder/document`](#put-apiv1walletswalletidholderdocument) | Gives a wallet's holder an identity document |
| [`POST /api/v1/wallets/{walletId}/reopen`](#post-apiv1walletswalletidreopen) | Reopens a closed wallet |

## `GET /api/v1/wallets`

**Lists the organization's wallets**

Lists the organization's wallets, newest first, each with its holder and its ledger account with its balance. The filters combine: a wallet must match every filter given.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `wallets.view`; a session or an API token | not read | by cursor |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `holderKind` | query | string | Only the wallets whose holder has this kind: `customer` or `merchant`. |
| `currency` | query | string | Only the wallets in this currency, by its ISO 4217 code: three letters, in upper or lower case. |
| `status` | query | string | Only the wallets whose account has this status: `active` or `closed`. |
| `q` | query | string | Only the wallets whose holder's name or external reference contains this text, whatever its case. At most 100 characters after surrounding spaces are dropped. |
| `cursor` | query | string | The `nextCursor` of the previous page; left out for the first page. |
| `limit` | query | integer (int32) | The page size, from 1 to 200; 50 when left out. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The page's wallets, newest first. |
| `items[].account` | object | The wallet's ledger account, with its balance; its `totals` is null. |
| `items[].account.balance` | object | The posting account's balance; null for a group, and when the caller lacks the `entries.view` permission. |
| `items[].account.balance.available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `items[].account.balance.balance` | integer (int64) | The ledger balance on the account's normal side, in the minor unit of its currency: debits minus credits on a debit-normal account, credits minus debits on a credit-normal one. |
| `items[].account.balance.credits` | integer (int64) | The total of the account's credit lines, in the minor unit of its currency. |
| `items[].account.balance.debits` | integer (int64) | The total of the account's debit lines, in the minor unit of its currency. |
| `items[].account.balance.held` | integer (int64) | What holds set aside of the balance, in the minor unit of its currency; always zero on an account without the `non_negative` constraint. |
| `items[].account.balanceConstraint` | string | What the ledger enforces on the balance. `none`: the balance may go below zero; `non_negative`: the balance, less what holds set aside, may not go below zero. Groups and system accounts have `none`, and wallets' accounts `non_negative`. |
| `items[].account.closedAt` | string (date-time) | When the account was closed; null while it is active. |
| `items[].account.code` | string | The account's code, unique in the organization: four digits for a system account; for any other, its parent's code, a dot and a segment, such as `2100.0000001` for a wallet's account. |
| `items[].account.createdAt` | string (date-time) | When the account was created. |
| `items[].account.currency` | string | The currency, by its ISO 4217 code; null for a group. |
| `items[].account.id` | string (uuid) | The account's identifier. |
| `items[].account.kind` | string | Whether the account gathers other accounts or receives entries. `group`: gathers other accounts and receives no entries; `posting`: receives entries, in one currency. |
| `items[].account.name` | string | The account's name; a wallet's account has its holder's name. |
| `items[].account.normalSide` | string | The side on which the balance grows, set by the type. `debit`: debits raise the balance, for assets and expenses; `credit`: credits raise it, for the other types. |
| `items[].account.origin` | string | Who manages the account. `system`: part of the chart every organization starts with, never renamed, closed or reopened through the API; `custom`: created by the organization; `wallet`: a wallet's account, opened with the wallet and closed or reopened only through it. |
| `items[].account.parentId` | string (uuid) | The identifier of the group the account sits under; null for the top group of each type. |
| `items[].account.purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `items[].account.status` | string | Whether the account takes entries. `active`: it takes new entries; `closed`: it takes no new entries until it is reopened. Accounts are never deleted. |
| `items[].account.totals` | object[] | The totals of the posting accounts beneath the group, wallets' accounts included, one per currency, ordered by currency; empty when no posting account is beneath. Null for a posting account, and when the caller lacks the `entries.view` permission. |
| `items[].account.totals[].available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `items[].account.totals[].balance` | integer (int64) | The sum of the balances of the posting accounts beneath the group in this currency, in the minor unit of its currency. |
| `items[].account.totals[].currency` | string | The currency, by its ISO 4217 code. |
| `items[].account.totals[].held` | integer (int64) | What holds set aside of those balances, in the minor unit of its currency. |
| `items[].account.type` | string | The account's class in the chart, the same as its parent's. `asset`: what the organization owns or is owed; `liability`: what it owes; `equity`: the owners' stake; `income`: what it earns; `expense`: what it spends. |
| `items[].closedAt` | string (date-time) | When the wallet's account was closed; null while it is active. |
| `items[].createdAt` | string (date-time) | When the wallet was created. |
| `items[].currency` | string | The currency, by its ISO 4217 code. |
| `items[].holder` | object | The wallet's holder. |
| `items[].holder.document` | object | The holder's identity document; null until one is given. |
| `items[].holder.document.number` | string | The document's number, masked: four asterisks and its last characters (at most four, and never more than half). |
| `items[].holder.document.type` | string | The kind of document. `cc`: citizenship card; `ce`: foreigner's identity card; `nit`: tax identification number, with its check digit; `pp`: passport. |
| `items[].holder.externalReference` | string | The organization's own reference for the holder. |
| `items[].holder.id` | string (uuid) | The holder's identifier. |
| `items[].holder.kind` | string | The holder's kind. `customer`: its wallets go under the customer wallets group; `merchant`: its wallets go under the merchant wallets group, and its incoming payments go through the organization's pricing. |
| `items[].holder.name` | string | The holder's name. |
| `items[].id` | string (uuid) | The wallet's identifier. |
| `items[].status` | string | The status of the wallet's account. `active`: it takes new entries; `closed`: it takes no new entries until it is reopened. |
| `nextCursor` | string | The cursor of the next page, passed back as `cursor`; null on the last page. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/wallets?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000043",
      "currency": "COP",
      "status": "active",
      "holder": {
        "id": "019ae000-0000-7000-8000-000000000163",
        "kind": "merchant",
        "name": "Café Demo Manila",
        "externalReference": "MER-0002",
        "document": {
          "type": "nit",
          "number": "****33-2"
        }
      },
      "account": {
        "id": "019ae000-0000-7000-8000-000000000034",
        "code": "2200.0000002",
        "name": "Café Demo Manila",
        "type": "liability",
        "normalSide": "credit",
        "kind": "posting",
        "currency": "COP",
        "parentId": "019ae000-0000-7000-8000-000000000011",
        "balanceConstraint": "non_negative",
        "origin": "wallet",
        "purpose": null,
        "status": "active",
        "createdAt": "2026-12-02T15:05:00Z",
        "closedAt": null,
        "balance": {
          "debits": 138316234,
          "credits": 268300000,
          "balance": 129983766,
          "held": 11983766,
          "available": 118000000
        },
        "totals": null
      },
      "createdAt": "2026-12-02T15:05:00Z",
      "closedAt": null
    },
    {
      "id": "019ae000-0000-7000-8000-000000000052",
      "currency": "COP",
      "status": "active",
      "holder": {
        "id": "019ae000-0000-7000-8000-000000000164",
        "kind": "merchant",
        "name": "Flores Demo Santa Elena",
        "externalReference": "MER-0001",
        "document": {
          "type": "nit",
          "number": "****22-3"
        }
      },
      "account": {
        "id": "019ae000-0000-7000-8000-000000000039",
        "code": "2200.0000001",
        "name": "Flores Demo Santa Elena",
        "type": "liability",
        "normalSide": "credit",
        "kind": "posting",
        "currency": "COP",
        "parentId": "019ae000-0000-7000-8000-000000000011",
        "balanceConstraint": "non_negative",
        "origin": "wallet",
        "purpose": null,
        "status": "active",
        "createdAt": "2026-12-02T15:05:00Z",
        "closedAt": null,
        "balance": {
          "debits": 319201618,
          "credits": 534220000,
          "balance": 215018382,
          "held": 44018382,
          "available": 171000000
        },
        "totals": null
      },
      "createdAt": "2026-12-02T15:05:00Z",
      "closedAt": null
    }
  ],
  "nextCursor": null
}
```

## `POST /api/v1/wallets`

**Creates a wallet and its ledger account for a holder**

Creates a wallet in one currency for a holder, with its ledger account: a posting liability under the customer wallets group or the merchant wallets group, by the holder's kind, named after the holder, whose balance may not go below zero. The holder with the given external reference gets the wallet and must be of the given kind; when no holder has the reference, a new one is created with the given name and document. A holder has at most one wallet per currency. Answers 201 with the created wallet.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `wallets.manage`; a session or an API token | optional | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `currency` | string, required | The currency, by its ISO 4217 code, in upper or lower case: one of the currencies the API lists. A holder has at most one wallet in each currency. |
| `holder` | object, required | The wallet's holder: the existing holder with this external reference, or a new one. |
| `holder.document` | object | The holder's identity document; may be left out and given later. Only a new holder takes it, and then no other holder of the organization may have it. For a holder that exists it changes nothing, but its number is still checked against its type. |
| `holder.document.number` | string, required | The document's number, at most 24 characters; dots and spaces are dropped and letters are uppercased. For `cc` and `ce`, 3 to 10 digits not starting with 0; for `nit`, 5 to 15 digits and then the check digit that matches them, with or without a hyphen before it; for `pp`, 5 to 20 letters or digits. |
| `holder.document.type` | string, required | The kind of document. `cc`: citizenship card; `ce`: foreigner's identity card; `nit`: tax identification number, with its check digit; `pp`: passport. |
| `holder.externalReference` | string, required | The organization's own reference for the holder, at most 64 characters; surrounding spaces are dropped. The holder with this reference gets the wallet; when no holder has it, a new holder is created. |
| `holder.kind` | string, required | The holder's kind; a holder that exists already must have this kind. `customer`: its wallets go under the customer wallets group; `merchant`: its wallets go under the merchant wallets group, and its incoming payments go through the organization's pricing. |
| `holder.name` | string, required | The holder's name, at most 120 characters; surrounding spaces are dropped. Only a new holder takes it, and the wallet's account is named after the holder. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `account` | object | The wallet's ledger account, with its balance; its `totals` is null. |
| `account.balance` | object | The posting account's balance; null for a group, and when the caller lacks the `entries.view` permission. |
| `account.balance.available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `account.balance.balance` | integer (int64) | The ledger balance on the account's normal side, in the minor unit of its currency: debits minus credits on a debit-normal account, credits minus debits on a credit-normal one. |
| `account.balance.credits` | integer (int64) | The total of the account's credit lines, in the minor unit of its currency. |
| `account.balance.debits` | integer (int64) | The total of the account's debit lines, in the minor unit of its currency. |
| `account.balance.held` | integer (int64) | What holds set aside of the balance, in the minor unit of its currency; always zero on an account without the `non_negative` constraint. |
| `account.balanceConstraint` | string | What the ledger enforces on the balance. `none`: the balance may go below zero; `non_negative`: the balance, less what holds set aside, may not go below zero. Groups and system accounts have `none`, and wallets' accounts `non_negative`. |
| `account.closedAt` | string (date-time) | When the account was closed; null while it is active. |
| `account.code` | string | The account's code, unique in the organization: four digits for a system account; for any other, its parent's code, a dot and a segment, such as `2100.0000001` for a wallet's account. |
| `account.createdAt` | string (date-time) | When the account was created. |
| `account.currency` | string | The currency, by its ISO 4217 code; null for a group. |
| `account.id` | string (uuid) | The account's identifier. |
| `account.kind` | string | Whether the account gathers other accounts or receives entries. `group`: gathers other accounts and receives no entries; `posting`: receives entries, in one currency. |
| `account.name` | string | The account's name; a wallet's account has its holder's name. |
| `account.normalSide` | string | The side on which the balance grows, set by the type. `debit`: debits raise the balance, for assets and expenses; `credit`: credits raise it, for the other types. |
| `account.origin` | string | Who manages the account. `system`: part of the chart every organization starts with, never renamed, closed or reopened through the API; `custom`: created by the organization; `wallet`: a wallet's account, opened with the wallet and closed or reopened only through it. |
| `account.parentId` | string (uuid) | The identifier of the group the account sits under; null for the top group of each type. |
| `account.purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `account.status` | string | Whether the account takes entries. `active`: it takes new entries; `closed`: it takes no new entries until it is reopened. Accounts are never deleted. |
| `account.totals` | object[] | The totals of the posting accounts beneath the group, wallets' accounts included, one per currency, ordered by currency; empty when no posting account is beneath. Null for a posting account, and when the caller lacks the `entries.view` permission. |
| `account.totals[].available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `account.totals[].balance` | integer (int64) | The sum of the balances of the posting accounts beneath the group in this currency, in the minor unit of its currency. |
| `account.totals[].currency` | string | The currency, by its ISO 4217 code. |
| `account.totals[].held` | integer (int64) | What holds set aside of those balances, in the minor unit of its currency. |
| `account.type` | string | The account's class in the chart, the same as its parent's. `asset`: what the organization owns or is owed; `liability`: what it owes; `equity`: the owners' stake; `income`: what it earns; `expense`: what it spends. |
| `closedAt` | string (date-time) | When the wallet's account was closed; null while it is active. |
| `createdAt` | string (date-time) | When the wallet was created. |
| `currency` | string | The currency, by its ISO 4217 code. |
| `holder` | object | The wallet's holder. |
| `holder.document` | object | The holder's identity document; null until one is given. |
| `holder.document.number` | string | The document's number, masked: four asterisks and its last characters (at most four, and never more than half). |
| `holder.document.type` | string | The kind of document. `cc`: citizenship card; `ce`: foreigner's identity card; `nit`: tax identification number, with its check digit; `pp`: passport. |
| `holder.externalReference` | string | The organization's own reference for the holder. |
| `holder.id` | string (uuid) | The holder's identifier. |
| `holder.kind` | string | The holder's kind. `customer`: its wallets go under the customer wallets group; `merchant`: its wallets go under the merchant wallets group, and its incoming payments go through the organization's pricing. |
| `holder.name` | string | The holder's name. |
| `id` | string (uuid) | The wallet's identifier. |
| `status` | string | The status of the wallet's account. `active`: it takes new entries; `closed`: it takes no new entries until it is reopened. |

**Errors**

Of its own: [`holder-document-taken`](../problems.md#holder-document-taken) (409), [`holder-kind-mismatch`](../problems.md#holder-kind-mismatch) (409), [`wallet-already-exists`](../problems.md#wallet-already-exists) (409), [`document-invalid`](../problems.md#document-invalid) (422), [`currency-not-supported`](../problems.md#currency-not-supported) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Body, JSON, Credential, Write, Permission, Organization, Key optional.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/wallets" \
  --data-binary @- <<'JSON'
{
  "currency": "COP",
  "holder": {
    "kind": "customer",
    "externalReference": "CUS-0101",
    "name": "Mariana Zapata"
  }
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000157",
  "currency": "COP",
  "status": "active",
  "holder": {
    "id": "019ae000-0000-7000-8000-000000000165",
    "kind": "customer",
    "name": "Mariana Zapata",
    "externalReference": "CUS-0101",
    "document": null
  },
  "account": {
    "id": "019ae000-0000-7000-8000-000000000156",
    "code": "2100.0000003",
    "name": "Mariana Zapata",
    "type": "liability",
    "normalSide": "credit",
    "kind": "posting",
    "currency": "COP",
    "parentId": "019ae000-0000-7000-8000-000000000010",
    "balanceConstraint": "non_negative",
    "origin": "wallet",
    "purpose": null,
    "status": "active",
    "createdAt": "2026-12-02T15:12:30Z",
    "closedAt": null,
    "balance": {
      "debits": 0,
      "credits": 0,
      "balance": 0,
      "held": 0,
      "available": 0
    },
    "totals": null
  },
  "createdAt": "2026-12-02T15:12:30Z",
  "closedAt": null
}
```

## `GET /api/v1/wallets/{walletId}`

**Reads a wallet, with its holder and its account**

Reads one wallet of the organization, with its holder and its ledger account with its balance. The holder's document number comes masked.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `wallets.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `walletId` | path | string (uuid), required | The wallet's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `account` | object | The wallet's ledger account, with its balance; its `totals` is null. |
| `account.balance` | object | The posting account's balance; null for a group, and when the caller lacks the `entries.view` permission. |
| `account.balance.available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `account.balance.balance` | integer (int64) | The ledger balance on the account's normal side, in the minor unit of its currency: debits minus credits on a debit-normal account, credits minus debits on a credit-normal one. |
| `account.balance.credits` | integer (int64) | The total of the account's credit lines, in the minor unit of its currency. |
| `account.balance.debits` | integer (int64) | The total of the account's debit lines, in the minor unit of its currency. |
| `account.balance.held` | integer (int64) | What holds set aside of the balance, in the minor unit of its currency; always zero on an account without the `non_negative` constraint. |
| `account.balanceConstraint` | string | What the ledger enforces on the balance. `none`: the balance may go below zero; `non_negative`: the balance, less what holds set aside, may not go below zero. Groups and system accounts have `none`, and wallets' accounts `non_negative`. |
| `account.closedAt` | string (date-time) | When the account was closed; null while it is active. |
| `account.code` | string | The account's code, unique in the organization: four digits for a system account; for any other, its parent's code, a dot and a segment, such as `2100.0000001` for a wallet's account. |
| `account.createdAt` | string (date-time) | When the account was created. |
| `account.currency` | string | The currency, by its ISO 4217 code; null for a group. |
| `account.id` | string (uuid) | The account's identifier. |
| `account.kind` | string | Whether the account gathers other accounts or receives entries. `group`: gathers other accounts and receives no entries; `posting`: receives entries, in one currency. |
| `account.name` | string | The account's name; a wallet's account has its holder's name. |
| `account.normalSide` | string | The side on which the balance grows, set by the type. `debit`: debits raise the balance, for assets and expenses; `credit`: credits raise it, for the other types. |
| `account.origin` | string | Who manages the account. `system`: part of the chart every organization starts with, never renamed, closed or reopened through the API; `custom`: created by the organization; `wallet`: a wallet's account, opened with the wallet and closed or reopened only through it. |
| `account.parentId` | string (uuid) | The identifier of the group the account sits under; null for the top group of each type. |
| `account.purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `account.status` | string | Whether the account takes entries. `active`: it takes new entries; `closed`: it takes no new entries until it is reopened. Accounts are never deleted. |
| `account.totals` | object[] | The totals of the posting accounts beneath the group, wallets' accounts included, one per currency, ordered by currency; empty when no posting account is beneath. Null for a posting account, and when the caller lacks the `entries.view` permission. |
| `account.totals[].available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `account.totals[].balance` | integer (int64) | The sum of the balances of the posting accounts beneath the group in this currency, in the minor unit of its currency. |
| `account.totals[].currency` | string | The currency, by its ISO 4217 code. |
| `account.totals[].held` | integer (int64) | What holds set aside of those balances, in the minor unit of its currency. |
| `account.type` | string | The account's class in the chart, the same as its parent's. `asset`: what the organization owns or is owed; `liability`: what it owes; `equity`: the owners' stake; `income`: what it earns; `expense`: what it spends. |
| `closedAt` | string (date-time) | When the wallet's account was closed; null while it is active. |
| `createdAt` | string (date-time) | When the wallet was created. |
| `currency` | string | The currency, by its ISO 4217 code. |
| `holder` | object | The wallet's holder. |
| `holder.document` | object | The holder's identity document; null until one is given. |
| `holder.document.number` | string | The document's number, masked: four asterisks and its last characters (at most four, and never more than half). |
| `holder.document.type` | string | The kind of document. `cc`: citizenship card; `ce`: foreigner's identity card; `nit`: tax identification number, with its check digit; `pp`: passport. |
| `holder.externalReference` | string | The organization's own reference for the holder. |
| `holder.id` | string (uuid) | The holder's identifier. |
| `holder.kind` | string | The holder's kind. `customer`: its wallets go under the customer wallets group; `merchant`: its wallets go under the merchant wallets group, and its incoming payments go through the organization's pricing. |
| `holder.name` | string | The holder's name. |
| `id` | string (uuid) | The wallet's identifier. |
| `status` | string | The status of the wallet's account. `active`: it takes new entries; `closed`: it takes no new entries until it is reopened. |

**Errors**

Of its own: [`wallet-not-found`](../problems.md#wallet-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/wallets/019ae000-0000-7000-8000-000000000157"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000157",
  "currency": "COP",
  "status": "active",
  "holder": {
    "id": "019ae000-0000-7000-8000-000000000165",
    "kind": "customer",
    "name": "Mariana Zapata",
    "externalReference": "CUS-0101",
    "document": null
  },
  "account": {
    "id": "019ae000-0000-7000-8000-000000000156",
    "code": "2100.0000003",
    "name": "Mariana Zapata",
    "type": "liability",
    "normalSide": "credit",
    "kind": "posting",
    "currency": "COP",
    "parentId": "019ae000-0000-7000-8000-000000000010",
    "balanceConstraint": "non_negative",
    "origin": "wallet",
    "purpose": null,
    "status": "active",
    "createdAt": "2026-12-02T15:12:30Z",
    "closedAt": null,
    "balance": {
      "debits": 0,
      "credits": 0,
      "balance": 0,
      "held": 0,
      "available": 0
    },
    "totals": null
  },
  "createdAt": "2026-12-02T15:12:30Z",
  "closedAt": null
}
```

## `POST /api/v1/wallets/{walletId}/close`

**Closes a wallet**

Closes the wallet's ledger account, only at a zero balance, so that it takes no new entries; the wallet is kept and can be reopened, and its payment keys are left as they are. Closing a closed wallet changes nothing.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `wallets.manage`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `walletId` | path | string (uuid), required | The wallet's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `account` | object | The wallet's ledger account, with its balance; its `totals` is null. |
| `account.balance` | object | The posting account's balance; null for a group, and when the caller lacks the `entries.view` permission. |
| `account.balance.available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `account.balance.balance` | integer (int64) | The ledger balance on the account's normal side, in the minor unit of its currency: debits minus credits on a debit-normal account, credits minus debits on a credit-normal one. |
| `account.balance.credits` | integer (int64) | The total of the account's credit lines, in the minor unit of its currency. |
| `account.balance.debits` | integer (int64) | The total of the account's debit lines, in the minor unit of its currency. |
| `account.balance.held` | integer (int64) | What holds set aside of the balance, in the minor unit of its currency; always zero on an account without the `non_negative` constraint. |
| `account.balanceConstraint` | string | What the ledger enforces on the balance. `none`: the balance may go below zero; `non_negative`: the balance, less what holds set aside, may not go below zero. Groups and system accounts have `none`, and wallets' accounts `non_negative`. |
| `account.closedAt` | string (date-time) | When the account was closed; null while it is active. |
| `account.code` | string | The account's code, unique in the organization: four digits for a system account; for any other, its parent's code, a dot and a segment, such as `2100.0000001` for a wallet's account. |
| `account.createdAt` | string (date-time) | When the account was created. |
| `account.currency` | string | The currency, by its ISO 4217 code; null for a group. |
| `account.id` | string (uuid) | The account's identifier. |
| `account.kind` | string | Whether the account gathers other accounts or receives entries. `group`: gathers other accounts and receives no entries; `posting`: receives entries, in one currency. |
| `account.name` | string | The account's name; a wallet's account has its holder's name. |
| `account.normalSide` | string | The side on which the balance grows, set by the type. `debit`: debits raise the balance, for assets and expenses; `credit`: credits raise it, for the other types. |
| `account.origin` | string | Who manages the account. `system`: part of the chart every organization starts with, never renamed, closed or reopened through the API; `custom`: created by the organization; `wallet`: a wallet's account, opened with the wallet and closed or reopened only through it. |
| `account.parentId` | string (uuid) | The identifier of the group the account sits under; null for the top group of each type. |
| `account.purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `account.status` | string | Whether the account takes entries. `active`: it takes new entries; `closed`: it takes no new entries until it is reopened. Accounts are never deleted. |
| `account.totals` | object[] | The totals of the posting accounts beneath the group, wallets' accounts included, one per currency, ordered by currency; empty when no posting account is beneath. Null for a posting account, and when the caller lacks the `entries.view` permission. |
| `account.totals[].available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `account.totals[].balance` | integer (int64) | The sum of the balances of the posting accounts beneath the group in this currency, in the minor unit of its currency. |
| `account.totals[].currency` | string | The currency, by its ISO 4217 code. |
| `account.totals[].held` | integer (int64) | What holds set aside of those balances, in the minor unit of its currency. |
| `account.type` | string | The account's class in the chart, the same as its parent's. `asset`: what the organization owns or is owed; `liability`: what it owes; `equity`: the owners' stake; `income`: what it earns; `expense`: what it spends. |
| `closedAt` | string (date-time) | When the wallet's account was closed; null while it is active. |
| `createdAt` | string (date-time) | When the wallet was created. |
| `currency` | string | The currency, by its ISO 4217 code. |
| `holder` | object | The wallet's holder. |
| `holder.document` | object | The holder's identity document; null until one is given. |
| `holder.document.number` | string | The document's number, masked: four asterisks and its last characters (at most four, and never more than half). |
| `holder.document.type` | string | The kind of document. `cc`: citizenship card; `ce`: foreigner's identity card; `nit`: tax identification number, with its check digit; `pp`: passport. |
| `holder.externalReference` | string | The organization's own reference for the holder. |
| `holder.id` | string (uuid) | The holder's identifier. |
| `holder.kind` | string | The holder's kind. `customer`: its wallets go under the customer wallets group; `merchant`: its wallets go under the merchant wallets group, and its incoming payments go through the organization's pricing. |
| `holder.name` | string | The holder's name. |
| `id` | string (uuid) | The wallet's identifier. |
| `status` | string | The status of the wallet's account. `active`: it takes new entries; `closed`: it takes no new entries until it is reopened. |

**Errors**

Of its own: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`account-has-balance`](../problems.md#account-has-balance) (409); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/wallets/019ae000-0000-7000-8000-000000000157/close"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000157",
  "currency": "COP",
  "status": "closed",
  "holder": {
    "id": "019ae000-0000-7000-8000-000000000165",
    "kind": "customer",
    "name": "Mariana Zapata",
    "externalReference": "CUS-0101",
    "document": {
      "type": "cc",
      "number": "****0101"
    }
  },
  "account": {
    "id": "019ae000-0000-7000-8000-000000000156",
    "code": "2100.0000003",
    "name": "Mariana Zapata",
    "type": "liability",
    "normalSide": "credit",
    "kind": "posting",
    "currency": "COP",
    "parentId": "019ae000-0000-7000-8000-000000000010",
    "balanceConstraint": "non_negative",
    "origin": "wallet",
    "purpose": null,
    "status": "closed",
    "createdAt": "2026-12-02T15:12:30Z",
    "closedAt": "2026-12-02T15:12:45Z",
    "balance": {
      "debits": 0,
      "credits": 0,
      "balance": 0,
      "held": 0,
      "available": 0
    },
    "totals": null
  },
  "createdAt": "2026-12-02T15:12:30Z",
  "closedAt": "2026-12-02T15:12:45Z"
}
```

## `PUT /api/v1/wallets/{walletId}/holder/document`

**Gives a wallet's holder an identity document**

Gives the wallet's holder its identity document, once; the document belongs to the holder, so every wallet of the holder shows it. Giving the same document again changes nothing; a different one is refused, and so is a document another holder of the organization has. Answers the wallet, with the document's number masked.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `wallets.manage`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `walletId` | path | string (uuid), required | The wallet's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `number` | string, required | The document's number, at most 24 characters; dots and spaces are dropped and letters are uppercased. For `cc` and `ce`, 3 to 10 digits not starting with 0; for `nit`, 5 to 15 digits and then the check digit that matches them, with or without a hyphen before it; for `pp`, 5 to 20 letters or digits. |
| `type` | string, required | The kind of document. `cc`: citizenship card; `ce`: foreigner's identity card; `nit`: tax identification number, with its check digit; `pp`: passport. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `account` | object | The wallet's ledger account, with its balance; its `totals` is null. |
| `account.balance` | object | The posting account's balance; null for a group, and when the caller lacks the `entries.view` permission. |
| `account.balance.available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `account.balance.balance` | integer (int64) | The ledger balance on the account's normal side, in the minor unit of its currency: debits minus credits on a debit-normal account, credits minus debits on a credit-normal one. |
| `account.balance.credits` | integer (int64) | The total of the account's credit lines, in the minor unit of its currency. |
| `account.balance.debits` | integer (int64) | The total of the account's debit lines, in the minor unit of its currency. |
| `account.balance.held` | integer (int64) | What holds set aside of the balance, in the minor unit of its currency; always zero on an account without the `non_negative` constraint. |
| `account.balanceConstraint` | string | What the ledger enforces on the balance. `none`: the balance may go below zero; `non_negative`: the balance, less what holds set aside, may not go below zero. Groups and system accounts have `none`, and wallets' accounts `non_negative`. |
| `account.closedAt` | string (date-time) | When the account was closed; null while it is active. |
| `account.code` | string | The account's code, unique in the organization: four digits for a system account; for any other, its parent's code, a dot and a segment, such as `2100.0000001` for a wallet's account. |
| `account.createdAt` | string (date-time) | When the account was created. |
| `account.currency` | string | The currency, by its ISO 4217 code; null for a group. |
| `account.id` | string (uuid) | The account's identifier. |
| `account.kind` | string | Whether the account gathers other accounts or receives entries. `group`: gathers other accounts and receives no entries; `posting`: receives entries, in one currency. |
| `account.name` | string | The account's name; a wallet's account has its holder's name. |
| `account.normalSide` | string | The side on which the balance grows, set by the type. `debit`: debits raise the balance, for assets and expenses; `credit`: credits raise it, for the other types. |
| `account.origin` | string | Who manages the account. `system`: part of the chart every organization starts with, never renamed, closed or reopened through the API; `custom`: created by the organization; `wallet`: a wallet's account, opened with the wallet and closed or reopened only through it. |
| `account.parentId` | string (uuid) | The identifier of the group the account sits under; null for the top group of each type. |
| `account.purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `account.status` | string | Whether the account takes entries. `active`: it takes new entries; `closed`: it takes no new entries until it is reopened. Accounts are never deleted. |
| `account.totals` | object[] | The totals of the posting accounts beneath the group, wallets' accounts included, one per currency, ordered by currency; empty when no posting account is beneath. Null for a posting account, and when the caller lacks the `entries.view` permission. |
| `account.totals[].available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `account.totals[].balance` | integer (int64) | The sum of the balances of the posting accounts beneath the group in this currency, in the minor unit of its currency. |
| `account.totals[].currency` | string | The currency, by its ISO 4217 code. |
| `account.totals[].held` | integer (int64) | What holds set aside of those balances, in the minor unit of its currency. |
| `account.type` | string | The account's class in the chart, the same as its parent's. `asset`: what the organization owns or is owed; `liability`: what it owes; `equity`: the owners' stake; `income`: what it earns; `expense`: what it spends. |
| `closedAt` | string (date-time) | When the wallet's account was closed; null while it is active. |
| `createdAt` | string (date-time) | When the wallet was created. |
| `currency` | string | The currency, by its ISO 4217 code. |
| `holder` | object | The wallet's holder. |
| `holder.document` | object | The holder's identity document; null until one is given. |
| `holder.document.number` | string | The document's number, masked: four asterisks and its last characters (at most four, and never more than half). |
| `holder.document.type` | string | The kind of document. `cc`: citizenship card; `ce`: foreigner's identity card; `nit`: tax identification number, with its check digit; `pp`: passport. |
| `holder.externalReference` | string | The organization's own reference for the holder. |
| `holder.id` | string (uuid) | The holder's identifier. |
| `holder.kind` | string | The holder's kind. `customer`: its wallets go under the customer wallets group; `merchant`: its wallets go under the merchant wallets group, and its incoming payments go through the organization's pricing. |
| `holder.name` | string | The holder's name. |
| `id` | string (uuid) | The wallet's identifier. |
| `status` | string | The status of the wallet's account. `active`: it takes new entries; `closed`: it takes no new entries until it is reopened. |

**Errors**

Of its own: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`holder-document-already-set`](../problems.md#holder-document-already-set) (409), [`holder-document-taken`](../problems.md#holder-document-taken) (409), [`document-invalid`](../problems.md#document-invalid) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Body, JSON, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X PUT -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/wallets/019ae000-0000-7000-8000-000000000157/holder/document" \
  -d '{"type":"cc","number":"9990000101"}'
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000157",
  "currency": "COP",
  "status": "active",
  "holder": {
    "id": "019ae000-0000-7000-8000-000000000165",
    "kind": "customer",
    "name": "Mariana Zapata",
    "externalReference": "CUS-0101",
    "document": {
      "type": "cc",
      "number": "****0101"
    }
  },
  "account": {
    "id": "019ae000-0000-7000-8000-000000000156",
    "code": "2100.0000003",
    "name": "Mariana Zapata",
    "type": "liability",
    "normalSide": "credit",
    "kind": "posting",
    "currency": "COP",
    "parentId": "019ae000-0000-7000-8000-000000000010",
    "balanceConstraint": "non_negative",
    "origin": "wallet",
    "purpose": null,
    "status": "active",
    "createdAt": "2026-12-02T15:12:30Z",
    "closedAt": null,
    "balance": {
      "debits": 0,
      "credits": 0,
      "balance": 0,
      "held": 0,
      "available": 0
    },
    "totals": null
  },
  "createdAt": "2026-12-02T15:12:30Z",
  "closedAt": null
}
```

## `POST /api/v1/wallets/{walletId}/reopen`

**Reopens a closed wallet**

Reopens the wallet's ledger account, so that it takes entries again. Reopening an active wallet changes nothing.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `wallets.manage`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `walletId` | path | string (uuid), required | The wallet's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `account` | object | The wallet's ledger account, with its balance; its `totals` is null. |
| `account.balance` | object | The posting account's balance; null for a group, and when the caller lacks the `entries.view` permission. |
| `account.balance.available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `account.balance.balance` | integer (int64) | The ledger balance on the account's normal side, in the minor unit of its currency: debits minus credits on a debit-normal account, credits minus debits on a credit-normal one. |
| `account.balance.credits` | integer (int64) | The total of the account's credit lines, in the minor unit of its currency. |
| `account.balance.debits` | integer (int64) | The total of the account's debit lines, in the minor unit of its currency. |
| `account.balance.held` | integer (int64) | What holds set aside of the balance, in the minor unit of its currency; always zero on an account without the `non_negative` constraint. |
| `account.balanceConstraint` | string | What the ledger enforces on the balance. `none`: the balance may go below zero; `non_negative`: the balance, less what holds set aside, may not go below zero. Groups and system accounts have `none`, and wallets' accounts `non_negative`. |
| `account.closedAt` | string (date-time) | When the account was closed; null while it is active. |
| `account.code` | string | The account's code, unique in the organization: four digits for a system account; for any other, its parent's code, a dot and a segment, such as `2100.0000001` for a wallet's account. |
| `account.createdAt` | string (date-time) | When the account was created. |
| `account.currency` | string | The currency, by its ISO 4217 code; null for a group. |
| `account.id` | string (uuid) | The account's identifier. |
| `account.kind` | string | Whether the account gathers other accounts or receives entries. `group`: gathers other accounts and receives no entries; `posting`: receives entries, in one currency. |
| `account.name` | string | The account's name; a wallet's account has its holder's name. |
| `account.normalSide` | string | The side on which the balance grows, set by the type. `debit`: debits raise the balance, for assets and expenses; `credit`: credits raise it, for the other types. |
| `account.origin` | string | Who manages the account. `system`: part of the chart every organization starts with, never renamed, closed or reopened through the API; `custom`: created by the organization; `wallet`: a wallet's account, opened with the wallet and closed or reopened only through it. |
| `account.parentId` | string (uuid) | The identifier of the group the account sits under; null for the top group of each type. |
| `account.purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `account.status` | string | Whether the account takes entries. `active`: it takes new entries; `closed`: it takes no new entries until it is reopened. Accounts are never deleted. |
| `account.totals` | object[] | The totals of the posting accounts beneath the group, wallets' accounts included, one per currency, ordered by currency; empty when no posting account is beneath. Null for a posting account, and when the caller lacks the `entries.view` permission. |
| `account.totals[].available` | integer (int64) | The balance minus what is held, in the minor unit of its currency. |
| `account.totals[].balance` | integer (int64) | The sum of the balances of the posting accounts beneath the group in this currency, in the minor unit of its currency. |
| `account.totals[].currency` | string | The currency, by its ISO 4217 code. |
| `account.totals[].held` | integer (int64) | What holds set aside of those balances, in the minor unit of its currency. |
| `account.type` | string | The account's class in the chart, the same as its parent's. `asset`: what the organization owns or is owed; `liability`: what it owes; `equity`: the owners' stake; `income`: what it earns; `expense`: what it spends. |
| `closedAt` | string (date-time) | When the wallet's account was closed; null while it is active. |
| `createdAt` | string (date-time) | When the wallet was created. |
| `currency` | string | The currency, by its ISO 4217 code. |
| `holder` | object | The wallet's holder. |
| `holder.document` | object | The holder's identity document; null until one is given. |
| `holder.document.number` | string | The document's number, masked: four asterisks and its last characters (at most four, and never more than half). |
| `holder.document.type` | string | The kind of document. `cc`: citizenship card; `ce`: foreigner's identity card; `nit`: tax identification number, with its check digit; `pp`: passport. |
| `holder.externalReference` | string | The organization's own reference for the holder. |
| `holder.id` | string (uuid) | The holder's identifier. |
| `holder.kind` | string | The holder's kind. `customer`: its wallets go under the customer wallets group; `merchant`: its wallets go under the merchant wallets group, and its incoming payments go through the organization's pricing. |
| `holder.name` | string | The holder's name. |
| `id` | string (uuid) | The wallet's identifier. |
| `status` | string | The status of the wallet's account. `active`: it takes new entries; `closed`: it takes no new entries until it is reopened. |

**Errors**

Of its own: [`wallet-not-found`](../problems.md#wallet-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/wallets/019ae000-0000-7000-8000-000000000157/reopen"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000157",
  "currency": "COP",
  "status": "active",
  "holder": {
    "id": "019ae000-0000-7000-8000-000000000165",
    "kind": "customer",
    "name": "Mariana Zapata",
    "externalReference": "CUS-0101",
    "document": {
      "type": "cc",
      "number": "****0101"
    }
  },
  "account": {
    "id": "019ae000-0000-7000-8000-000000000156",
    "code": "2100.0000003",
    "name": "Mariana Zapata",
    "type": "liability",
    "normalSide": "credit",
    "kind": "posting",
    "currency": "COP",
    "parentId": "019ae000-0000-7000-8000-000000000010",
    "balanceConstraint": "non_negative",
    "origin": "wallet",
    "purpose": null,
    "status": "active",
    "createdAt": "2026-12-02T15:12:30Z",
    "closedAt": null,
    "balance": {
      "debits": 0,
      "credits": 0,
      "balance": 0,
      "held": 0,
      "available": 0
    },
    "totals": null
  },
  "createdAt": "2026-12-02T15:12:30Z",
  "closedAt": null
}
```
