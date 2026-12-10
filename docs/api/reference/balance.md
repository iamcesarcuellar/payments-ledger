# Balance

[Español](../../es/api/reference/balance.md)

The organization's balance, by purpose of its chart and by currency.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/balance`](#get-apiv1balance) | Reads the organization's balance by purpose of its chart, per currency |

## `GET /api/v1/balance`

**Reads the organization's balance by purpose of its chart, per currency**

Reads the ledger's balances in one snapshot and answers, for each currency the organization's posting accounts are in, never added together: the position by purpose of the chart, the accounting equation with its numbers, and what is owed to customers against the money at the simulated instant-payment rail and the simulated bank. An equation that does not hold is shown as it is. It is a management view of the example chart, not a financial statement.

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
| `asOf` | string (date-time) | When the balances were read, all in one snapshot. |
| `currencies` | object[] | The balance in each currency the organization has posting accounts in, by currency code; currencies are never added together. |
| `currencies[].currency` | string | The currency, by its ISO 4217 code. |
| `currencies[].customerFunds` | object | What is owed to customers, against the money at the rail and at the bank: an indicator of this product, not a rule of any authority. |
| `currencies[].customerFunds.available` | integer (int64) | What there is to pay with: `railClearing` plus `payoutBank`, in the minor unit of its currency. |
| `currencies[].customerFunds.customerWallets` | integer (int64) | What customers' wallets hold, in the minor unit of its currency. |
| `currencies[].customerFunds.difference` | integer (int64) | `available` minus `owed`, in the minor unit of its currency; below 0 when the money at the rail and at the bank does not cover what is owed. |
| `currencies[].customerFunds.incomingPaymentsToReturn` | integer (int64) | Incoming payments for a wallet that no longer took them, owed back to the payer, in the minor unit of its currency. |
| `currencies[].customerFunds.merchantWallets` | integer (int64) | What merchants' wallets hold, in the minor unit of its currency. |
| `currencies[].customerFunds.owed` | integer (int64) | What is owed: `customerWallets`, `merchantWallets`, `payoutsInTransit`, `incomingPaymentsToReturn`, `payoutsToReturn` and `unidentifiedRailFunds` added up, in the minor unit of its currency. |
| `currencies[].customerFunds.payoutBank` | integer (int64) | The balance of the payout bank account, money at the simulated bank, in the minor unit of its currency. |
| `currencies[].customerFunds.payoutsInTransit` | integer (int64) | Payouts that left their wallet and that the simulated bank has not paid or rejected yet, in the minor unit of its currency. |
| `currencies[].customerFunds.payoutsToReturn` | integer (int64) | Payouts rejected or returned after their wallet was closed, owed back to its holder, in the minor unit of its currency. |
| `currencies[].customerFunds.railClearing` | integer (int64) | The balance of the rail clearing account, money at the simulated instant-payment rail, in the minor unit of its currency. |
| `currencies[].customerFunds.unidentifiedRailFunds` | integer (int64) | Money the rail's settlement file shows and the ledger has not identified, in the minor unit of its currency. |
| `currencies[].equation` | object | The accounting equation of the example chart: assets equal liabilities plus equity plus income minus expenses. |
| `currencies[].equation.assets` | integer (int64) | What the asset accounts add up to, each on its normal side, in the minor unit of its currency. |
| `currencies[].equation.equity` | integer (int64) | What the equity accounts add up to, each on its normal side, in the minor unit of its currency. |
| `currencies[].equation.expenses` | integer (int64) | What the expense accounts add up to, each on its normal side, in the minor unit of its currency. |
| `currencies[].equation.holds` | boolean | Whether both sides are equal. |
| `currencies[].equation.income` | integer (int64) | What the income accounts add up to, each on its normal side, in the minor unit of its currency. |
| `currencies[].equation.left` | integer (int64) | The left side, `assets`, in the minor unit of its currency. |
| `currencies[].equation.liabilities` | integer (int64) | What the liability accounts add up to, each on its normal side, in the minor unit of its currency. |
| `currencies[].equation.right` | integer (int64) | The right side, `liabilities` plus `equity` plus `income` minus `expenses`, in the minor unit of its currency. |
| `currencies[].position` | object[] | The position's lines, in the order of `purpose`; a line appears only when the chart has an account or a group of its purpose in this currency. |
| `currencies[].position[].accountIds` | string (uuid)[] | The identifiers of the posting accounts the line sums when no group has its purpose; empty when a group has it, named by `groupId`. |
| `currencies[].position[].accounts` | integer (int32) | How many posting accounts the line sums. |
| `currencies[].position[].available` | integer (int64) | The balance minus what is held, in the minor unit of its currency; only on the two wallet lines, null on the others. |
| `currencies[].position[].balance` | integer (int64) | The sum of the balances of the posting accounts of that purpose, or under a group of it, each on its normal side, in the minor unit of its currency. |
| `currencies[].position[].groupId` | string (uuid) | The identifier of the group that has the line's purpose; null when none has it. |
| `currencies[].position[].held` | integer (int64) | What holds set aside of that balance, in the minor unit of its currency; only on the two wallet lines, null on the others. |
| `currencies[].position[].purpose` | string | What the line sums: the purpose of its accounts, or of the group above them. Lines come in this order. `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the bank account payouts are paid from; `customer_wallets`: customers' wallet accounts; `merchant_wallets`: merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the simulated bank has not paid or rejected yet; `vat_payable`: VAT charged on fees, owed to the tax authority; `withholdings_payable`: amounts withheld, owed to the tax authority; `incoming_payments_to_return`: incoming payments for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts rejected or returned after their wallet was closed, owed back to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the class of the owners' stake; `income`: the class of what the organization earns; `expenses`: the class of what the organization spends. |
| `organizationId` | string (uuid) | The organization's identifier. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/balance"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "organizationId": "019ae000-0000-7000-8000-000000000029",
  "asOf": "2026-12-02T15:13:20Z",
  "currencies": [
    {
      "currency": "COP",
      "position": [
        {
          "purpose": "rail_clearing",
          "balance": 57030000,
          "held": null,
          "available": null,
          "accountIds": [
            "019ae000-0000-7000-8000-000000000006"
          ],
          "groupId": null,
          "accounts": 1
        },
        {
          "purpose": "payout_bank",
          "balance": 2803000000,
          "held": null,
          "available": null,
          "accountIds": [
            "019ae000-0000-7000-8000-000000000007"
          ],
          "groupId": null,
          "accounts": 1
        },
        {
          "purpose": "customer_wallets",
          "balance": 0,
          "held": 0,
          "available": 0,
          "accountIds": [],
          "groupId": "019ae000-0000-7000-8000-000000000010",
          "accounts": 1
        }
      ],
      "equation": {
        "assets": 2860030000,
        "liabilities": 359222940,
        "equity": 2500000000,
        "income": 807060,
        "expenses": 0,
        "left": 2860030000,
        "right": 2860030000,
        "holds": true
      },
      "customerFunds": {
        "customerWallets": 0,
        "merchantWallets": 345002148,
        "payoutsInTransit": 12000000,
        "incomingPaymentsToReturn": 0,
        "payoutsToReturn": 0,
        "unidentifiedRailFunds": 1200000,
        "owed": 358202148,
        "railClearing": 57030000,
        "payoutBank": 2803000000,
        "available": 2860030000,
        "difference": 2501827852
      }
    },
    {
      "currency": "USD",
      "position": [
        {
          "purpose": "payout_bank",
          "balance": 0,
          "held": null,
          "available": null,
          "accountIds": [
            "019ae000-0000-7000-8000-000000000008"
          ],
          "groupId": null,
          "accounts": 1
        },
        {
          "purpose": "customer_wallets",
          "balance": 0,
          "held": 0,
          "available": 0,
          "accountIds": [],
          "groupId": "019ae000-0000-7000-8000-000000000010",
          "accounts": 0
        },
        {
          "purpose": "merchant_wallets",
          "balance": 0,
          "held": 0,
          "available": 0,
          "accountIds": [],
          "groupId": "019ae000-0000-7000-8000-000000000011",
          "accounts": 0
        }
      ],
      "equation": {
        "assets": 0,
        "liabilities": 0,
        "equity": 0,
        "income": 0,
        "expenses": 0,
        "left": 0,
        "right": 0,
        "holds": true
      },
      "customerFunds": {
        "customerWallets": 0,
        "merchantWallets": 0,
        "payoutsInTransit": 0,
        "incomingPaymentsToReturn": 0,
        "payoutsToReturn": 0,
        "unidentifiedRailFunds": 0,
        "owed": 0,
        "railClearing": 0,
        "payoutBank": 0,
        "available": 0,
        "difference": 0
      }
    }
  ]
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/balance.json) has them whole.
