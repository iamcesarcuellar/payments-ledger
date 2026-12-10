# Reports

[Español](../../es/api/reference/reports.md)

The statement, the trial balance, a merchant's settlement and withholding summary.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/reports/merchant-settlement`](#get-apiv1reportsmerchant-settlement) | Reads a merchant's settlement for a period |
| [`GET /api/v1/reports/merchant-settlement.csv`](#get-apiv1reportsmerchant-settlementcsv) | Downloads a merchant's settlement as CSV |
| [`GET /api/v1/reports/statement`](#get-apiv1reportsstatement) | Reads a page of an account's statement |
| [`GET /api/v1/reports/statement.csv`](#get-apiv1reportsstatementcsv) | Downloads an account's statement as CSV |
| [`GET /api/v1/reports/trial-balance`](#get-apiv1reportstrial-balance) | Reads the trial balance of one currency |
| [`GET /api/v1/reports/trial-balance.csv`](#get-apiv1reportstrial-balancecsv) | Downloads the trial balance of one currency as CSV |
| [`GET /api/v1/reports/withholding-summary`](#get-apiv1reportswithholding-summary) | Reads a merchant's withholding summary for a year |

## `GET /api/v1/reports/merchant-settlement`

**Reads a merchant's settlement for a period**

Reads, in one snapshot of the ledger, every line of a merchant wallet's account in the period, each in its place: the payments credited with the fee, the VAT on the fee and the withholdings recorded for them, the returns and refunds, the payouts requested, cancelled, paid, rejected and returned, and anything else. The answer ties the opening balance, plus what was added, minus what was subtracted, to the closing balance in the ledger, shows what the release schedule still sets aside at the end, and lists every operation with its identifiers. It holds no payer's name and no document. It is a management report of this product, not a financial statement and not a certificate.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `reports.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `walletId` | query | string (uuid), required | The identifier of the merchant's wallet. |
| `from` | query | string (date-time), required | The start of the period, included. Required, as an instant; the period lasts at most 366 days unless configured otherwise. |
| `to` | query | string (date-time) | The end of the period, excluded; now when left out. It comes after `from`. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `added` | integer (int64) | Everything that raised the wallet's balance, in the minor unit of its currency: the payments' net, the payouts cancelled, rejected or returned back to the wallet, and the other credits. |
| `asOf` | string (date-time) | When the report's snapshot was taken. |
| `balanced` | boolean | Whether every equality holds. |
| `checks` | object[] | The report's equalities, in this order: `opening_plus_additions_minus_subtractions_equals_closing`, `closing_equals_ledger_balance` only when the period runs until now, and `payment_charges_as_recorded`. |
| `checks[].holds` | boolean | Whether both sides are equal. |
| `checks[].left` | integer (int64) | The left side, in the minor unit of the currency; for `payment_charges_as_recorded`, how many payments match. |
| `checks[].name` | string | The equality. `opening_plus_additions_minus_subtractions_equals_closing`: the opening balance, plus `added`, minus `subtracted`, gives the closing balance; `closing_equals_ledger_balance`, only when the period runs until now: the closing balance equals the wallet's ledger balance; `payment_charges_as_recorded`: what each payment left in the wallet is the net recorded for it, its amount minus its fee, VAT and withholdings. |
| `checks[].right` | integer (int64) | The right side, in the minor unit of the currency; for `payment_charges_as_recorded`, how many payments were counted. |
| `closingBalance` | integer (int64) | The wallet's balance at the end of the period, from the ledger's lines, in the minor unit of its currency. |
| `computedClosing` | integer (int64) | `openingBalance` plus `added` minus `subtracted`, in the minor unit of its currency. |
| `from` | string (date-time) | The start of the period, included. |
| `ledgerBalance` | integer (int64) | The wallet's ledger balance in the same snapshot, in the minor unit of its currency; only when the period runs until now, null otherwise. |
| `openingBalance` | integer (int64) | The wallet's balance at the start of the period, in the minor unit of its currency. |
| `operations` | object[] | The period's operations, by when they were recorded, then by entry identifier. |
| `operations[].creditedTo` | string | Where the money of a cancelled, rejected or returned payout went back to; null for the other types. `wallet`: the wallet; `payouts_to_return`: the account of payouts owed back to the holder of a closed wallet. |
| `operations[].entryId` | string (uuid) | The identifier of the operation's entry. |
| `operations[].entryKind` | string | The entry's kind. `manual`: recorded by hand through the API; `reversal`: undoes another entry; `hold_capture`: moves what a hold set aside; `incoming_payment`: credits a payment the simulated instant-payment rail settled; `payment_return`: gives a payment back through the rail, or what a returned payment was charged; `payout_request`: takes a payout out of its wallet; `payout_cancellation`: gives back a payout cancelled before any batch; `payout_settlement`: settles a payout the simulated bank paid; `payout_rejection`: gives back a payout the bank rejected; `payout_return`: gives back a payout the bank returned after paying it; `reconciliation_adjustment`: settles a difference that reconciliation found. |
| `operations[].fee` | integer (int64) | The fee charged on the payment, in the minor unit of its currency; null unless the operation is a payment. |
| `operations[].gross` | integer (int64) | The payment's amount before charges, or the return's or the refund's amount, in the minor unit of its currency; null for the other types. |
| `operations[].operationId` | string (uuid) | The identifier of the payment, the return, the refund or the payout; for `other`, of what its entry comes from, null for a manual entry or a reversal. |
| `operations[].paymentId` | string (uuid) | The payment's identifier, for a payment, a return or a refund; null otherwise. |
| `operations[].payoutAmount` | integer (int64) | The payout's amount, in the minor unit of its currency; null unless the operation is a payout. |
| `operations[].recordedAt` | string (date-time) | When the entry was recorded. |
| `operations[].type` | string | What the operation is. `payment`: a payment credited to the wallet; `return`: a payment returned through the rail; `refund`: a refund of a payment; `payout_requested`: a payout taken out of the wallet; `payout_cancelled`: a payout cancelled and given back; `payout_paid`: a payout the simulated bank paid; `payout_rejected`: a payout the bank rejected; `payout_returned`: a payout the bank returned after paying it; `other`: anything else that moved the wallet, such as a manual entry or a reversal. |
| `operations[].vat` | integer (int64) | The VAT on the payment's fee, in the minor unit of its currency; null unless the operation is a payment. |
| `operations[].walletEffect` | integer (int64) | What the operation did to the wallet's balance, in the minor unit of its currency: above 0 when it raised it, below 0 when it lowered it, 0 when it did not move it. |
| `operations[].withholdings` | integer (int64) | What was withheld from the payment, in the minor unit of its currency; null unless the operation is a payment. |
| `otherCredits` | object | Anything else that raised the wallet's balance, such as a manual entry or a reversal: how many lines, and how much. |
| `otherCredits.amount` | integer (int64) | What they add up to, in the minor unit of its currency. |
| `otherCredits.count` | integer (int64) | How many operations. |
| `otherDebits` | object | Anything else that lowered the wallet's balance: how many lines, and how much. |
| `otherDebits.amount` | integer (int64) | What they add up to, in the minor unit of its currency. |
| `otherDebits.count` | integer (int64) | How many operations. |
| `payments` | object | The payments credited to the wallet in the period, with what they were charged. |
| `payments.count` | integer (int64) | How many payments the wallet was credited in the period. |
| `payments.fee` | integer (int64) | The fees charged on them, in the minor unit of its currency. |
| `payments.gross` | integer (int64) | What those payments brought before charges, in the minor unit of its currency. |
| `payments.net` | integer (int64) | What they left in the wallet: what each payment's entry did to its balance, added up, in the minor unit of its currency. |
| `payments.vat` | integer (int64) | The VAT on those fees, in the minor unit of its currency. |
| `payments.withholdings` | integer (int64) | What was withheld from them, in the minor unit of its currency. |
| `payouts` | object | The wallet's payouts in the period, by step. |
| `payouts.cancelled` | object | Payouts cancelled before any batch whose money came back to the wallet: how many, and how much. |
| `payouts.cancelled.amount` | integer (int64) | What they add up to, in the minor unit of its currency. |
| `payouts.cancelled.count` | integer (int64) | How many operations. |
| `payouts.paid` | object | Payouts the simulated bank paid: how many, and how much. They do not move the wallet. |
| `payouts.paid.amount` | integer (int64) | What they add up to, in the minor unit of its currency. |
| `payouts.paid.count` | integer (int64) | How many operations. |
| `payouts.rejected` | object | Payouts the simulated bank rejected: how many, and how much, whether they came back to the wallet or, the wallet being closed, went to payouts to return. |
| `payouts.rejected.amount` | integer (int64) | What they add up to, in the minor unit of its currency. |
| `payouts.rejected.count` | integer (int64) | How many operations. |
| `payouts.rejectedToWallet` | object | The part of `rejected` that came back to the wallet. |
| `payouts.rejectedToWallet.amount` | integer (int64) | What they add up to, in the minor unit of its currency. |
| `payouts.rejectedToWallet.count` | integer (int64) | How many operations. |
| `payouts.requested` | object | Payouts requested: how many, and what they took out of the wallet. |
| `payouts.requested.amount` | integer (int64) | What they add up to, in the minor unit of its currency. |
| `payouts.requested.count` | integer (int64) | How many operations. |
| `payouts.returned` | object | Payouts the simulated bank returned after paying them: how many, and how much, whether they came back to the wallet or, the wallet being closed, went to payouts to return. |
| `payouts.returned.amount` | integer (int64) | What they add up to, in the minor unit of its currency. |
| `payouts.returned.count` | integer (int64) | How many operations. |
| `payouts.returnedToWallet` | object | The part of `returned` that came back to the wallet. |
| `payouts.returnedToWallet.amount` | integer (int64) | What they add up to, in the minor unit of its currency. |
| `payouts.returnedToWallet.count` | integer (int64) | How many operations. |
| `refunds` | object | Refunds of the wallet's payments: how many, and what they took out of the wallet. |
| `refunds.amount` | integer (int64) | What they add up to, in the minor unit of its currency. |
| `refunds.count` | integer (int64) | How many operations. |
| `releaseHeld` | integer (int64) | What the release schedule's holds still set aside at the end of the period, in the minor unit of its currency: part of the balance, but not available. |
| `releaseHolds` | integer (int32) | How many of the release schedule's holds are still active at the end. |
| `returns` | object | Returns of the wallet's payments: how many, and what they took out of the wallet. |
| `returns.amount` | integer (int64) | What they add up to, in the minor unit of its currency. |
| `returns.count` | integer (int64) | How many operations. |
| `subtracted` | integer (int64) | Everything that lowered the wallet's balance, in the minor unit of its currency: returns, refunds, payouts requested and the other debits. |
| `to` | string (date-time) | The end of the period, excluded; null when the period runs until `asOf`. |
| `wallet` | object | The merchant's wallet. |
| `wallet.accountCode` | string | The code of the wallet's account in the chart of accounts. |
| `wallet.accountId` | string (uuid) | The identifier of the wallet's account. |
| `wallet.currency` | string | The currency, by its ISO 4217 code. |
| `wallet.id` | string (uuid) | The wallet's identifier. |

**Errors**

Of its own: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`wallet-not-a-merchant`](../problems.md#wallet-not-a-merchant) (422), [`report-period-too-long`](../problems.md#report-period-too-long) (422), [`report-too-many-rows`](../problems.md#report-too-many-rows) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reports/merchant-settlement?walletId=019ae000-0000-7000-8000-000000000052&from=2026-12-02T15:00:00Z"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "wallet": {
    "id": "019ae000-0000-7000-8000-000000000052",
    "accountId": "019ae000-0000-7000-8000-000000000039",
    "accountCode": "2200.0000001",
    "currency": "COP"
  },
  "from": "2026-12-02T15:00:00Z",
  "to": null,
  "asOf": "2026-12-02T15:19:20Z",
  "openingBalance": 0,
  "payments": {
    "count": 6,
    "gross": 49220000,
    "fee": 770640,
    "vat": 146421,
    "withholdings": 738300,
    "net": 47564639
  },
  "returns": {
    "count": 2,
    "amount": 15159197
  },
  "refunds": {
    "count": 2,
    "amount": 3500000
  },
  "payouts": {
    "requested": {
      "count": 3,
      "amount": 77000000
    },
    "cancelled": {
      "count": 0,
      "amount": 0
    },
    "paid": {
      "count": 3,
      "amount": 77000000
    },
    "rejected": {
      "count": 0,
      "amount": 0
    },
    "rejectedToWallet": {
      "count": 0,
      "amount": 0
    },
    "returned": {
      "count": 1,
      "amount": 15000000
    },
    "returnedToWallet": {
      "count": 1,
      "amount": 15000000
    }
  },
  "otherCredits": {
    "count": 3,
    "amount": 475800000
  },
  "otherDebits": {
    "count": 1,
    "amount": 235000000
  },
  "added": 538364639,
  "subtracted": 330659197,
  "computedClosing": 207705442,
  "closingBalance": 207705442,
  "ledgerBalance": 207705442,
  "releaseHeld": 32405442,
  "releaseHolds": 4,
  "checks": [
    {
      "name": "opening_plus_additions_minus_subtractions_equals_closing",
      "left": 207705442,
      "right": 207705442,
      "holds": true
    },
    {
      "name": "closing_equals_ledger_balance",
      "left": 207705442,
      "right": 207705442,
      "holds": true
    },
    {
      "name": "payment_charges_as_recorded",
      "left": 6,
      "right": 6,
      "holds": true
    }
  ],
  "balanced": true,
  "operations": [
    {
      "type": "other",
      "operationId": null,
      "paymentId": null,
      "entryId": "019ae000-0000-7000-8000-000000000118",
      "entryKind": "manual",
      "recordedAt": "2026-12-02T15:05:00Z",
      "gross": null,
      "fee": null,
      "vat": null,
      "withholdings": null,
      "payoutAmount": null,
      "walletEffect": 235000000,
      "creditedTo": null
    },
    {
      "type": "payment",
      "operationId": "019ae000-0000-7000-8000-000000000119",
      "paymentId": "019ae000-0000-7000-8000-000000000119",
      "entryId": "019ae000-0000-7000-8000-000000000120",
      "entryKind": "incoming_payment",
      "recordedAt": "2026-12-02T15:05:00Z",
      "gross": 8500000,
      "fee": 132000,
      "vat": 25080,
      "withholdings": 127500,
      "payoutAmount": null,
      "walletEffect": 8215420,
      "creditedTo": null
    },
    {
      "type": "payment",
      "operationId": "019ae000-0000-7000-8000-000000000121",
      "paymentId": "019ae000-0000-7000-8000-000000000121",
      "entryId": "019ae000-0000-7000-8000-000000000122",
      "entryKind": "incoming_payment",
      "recordedAt": "2026-12-02T15:05:00Z",
      "gross": 14250000,
      "fee": 201000,
      "vat": 38190,
      "withholdings": 213750,
      "payoutAmount": null,
      "walletEffect": 13797060,
      "creditedTo": null
    }
  ]
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/reports.json) has them whole.

## `GET /api/v1/reports/merchant-settlement.csv`

**Downloads a merchant's settlement as CSV**

Writes the same settlement as a CSV file named `merchant-settlement-<account code>-<start day>-<end day, or now>.csv`. Its columns are record, name, count, amount, left, right, holds, operation_type, operation_id, payment_id, entry_id, entry_kind, recorded_at, gross, fee, vat, withholdings, payout_amount, wallet_effect and credited_to. The `record` column says what each row is: one `summary` (name, count and amount) per figure, in this order: opening_balance, payments_gross, payments_fee, payments_vat, payments_withholdings, payments_net, returns, refunds, payouts_requested, payouts_cancelled, payouts_paid, payouts_rejected, payouts_rejected_to_wallet, payouts_returned, payouts_returned_to_wallet, other_credits, other_debits, added, subtracted, computed_closing, closing_balance, ledger_balance (only when the period runs until now) and release_held (whose count is the holds); then one `check` (name, left, right and holds) per equality; then one `operation` per operation, in the columns from operation_type on. Amounts are in the minor unit of the currency, and a text that starts like a spreadsheet formula starts with an apostrophe.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `reports.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `walletId` | query | string (uuid), required | The identifier of the merchant's wallet. |
| `from` | query | string (date-time), required | The start of the period, included. Required, as an instant; the period lasts at most 366 days unless configured otherwise. |
| `to` | query | string (date-time) | The end of the period, excluded; now when left out. It comes after `from`. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `text/csv`)

No body.

**Errors**

Of its own: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`wallet-not-a-merchant`](../problems.md#wallet-not-a-merchant) (422), [`report-period-too-long`](../problems.md#report-period-too-long) (422), [`report-too-many-rows`](../problems.md#report-too-many-rows) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reports/merchant-settlement.csv?walletId=019ae000-0000-7000-8000-000000000052&from=2026-12-02T15:00:00Z"
```

```http
HTTP/1.1 200
Content-Type: text/csv

record,name,count,amount,left,right,holds,operation_type,operation_id,payment_id,entry_id,entry_kind,recorded_at,gross,fee,vat,withholdings,payout_amount,wallet_effect,credited_to
summary,opening_balance,,0,,,,,,,,,,,,,,,,
summary,payments_gross,6,49220000,,,,,,,,,,,,,,,,
summary,payments_fee,6,770640,,,,,,,,,,,,,,,,
summary,payments_vat,6,146421,,,,,,,,,,,,,,,,
summary,payments_withholdings,6,738300,,,,,,,,,,,,,,,,
summary,payments_net,6,47564639,,,,,,,,,,,,,,,,
summary,returns,2,15159197,,,,,,,,,,,,,,,,
summary,refunds,2,3500000,,,,,,,,,,,,,,,,
summary,payouts_requested,3,77000000,,,,,,,,,,,,,,,,
summary,payouts_cancelled,0,0,,,,,,,,,,,,,,,,
summary,payouts_paid,3,77000000,,,,,,,,,,,,,,,,
```

(the first 12 lines of 48)

## `GET /api/v1/reports/statement`

**Reads a page of an account's statement**

Reads the statement of one posting account, or of a wallet's account, for the period, from the movements projection in one snapshot. The answer holds the balance before the period, the period's debits and credits, the balance at its end on the account's normal side, the equality that ties them, how far the projection covers the period, and a page of movements, each with the balance after it. It is a management report of this product, not a financial statement.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `reports.view`; a session or an API token | not read | by cursor |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `accountId` | query | string (uuid) | The posting account of the statement; send it or `walletId`, not both. |
| `walletId` | query | string (uuid) | The wallet whose account the statement is of; send it or `accountId`, not both. |
| `from` | query | string (date-time), required | The start of the period, included. Required, as an instant; the period lasts at most 366 days unless configured otherwise. |
| `to` | query | string (date-time) | The end of the period, excluded; now when left out. It comes after `from`. |
| `cursor` | query | string | The `nextCursor` of the previous page; left out for the first page. |
| `limit` | query | integer (int32) | The page size, from 1 to 200; 100 when left out. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `accountCode` | string | The account's code in the chart of accounts. |
| `accountId` | string (uuid) | The account's identifier. |
| `accountName` | string | The account's name in the chart of accounts. |
| `check` | object | The period's equality, `opening_plus_movements_equals_closing`: the opening balance, plus what raised it, minus what lowered it, gives the closing balance. The closing balance is computed that way, so the equality always holds: it shows the arithmetic. The balances are checked against the ledger by the trial balance's `closing_balances_equal_ledger_balances`. |
| `check.holds` | boolean | Whether both sides are equal. |
| `check.left` | integer (int64) | The left side, in the minor unit of the currency; for `closing_balances_equal_ledger_balances`, how many posting accounts match. |
| `check.name` | string | The equality. `opening_plus_movements_equals_closing`, in a statement: the opening balance, plus what raised it, minus what lowered it, gives the closing balance. In a trial balance: `period_debits_equal_credits`: the period's debits equal its credits; `opening_debit_balances_equal_credit_balances`: at the start, the balances of debit-side accounts add up to those of credit-side accounts; `closing_debit_balances_equal_credit_balances`: the same at the end; `closing_balances_equal_ledger_balances`, only when the period runs until now: each posting account's closing balance equals its ledger balance. |
| `check.right` | integer (int64) | The right side, in the minor unit of the currency; for `closing_balances_equal_ledger_balances`, how many posting accounts there are. |
| `closingBalance` | integer (int64) | The balance at the end of the period, on the account's normal side, in the minor unit of its currency. |
| `coverage` | object | How far the movements projection covers the period. |
| `coverage.checkedAt` | string (date-time) | When the coverage was checked. |
| `coverage.complete` | boolean | Whether the statement is complete: the period ended at least a margin ago (5 seconds unless configured otherwise), and the projection holds every line of the account recorded before its end. |
| `coverage.projectionStatus` | string | The state of the movements projection. `ready`: no rebuild runs; `rebuilding`: it is being rebuilt from the start of its topic. |
| `coverage.reason` | string | Why the statement is not complete; null when it is. `period_not_ended`: the period ends later than now minus the margin; `projection_behind`: the projection still lacks a line of the account recorded before the end. |
| `coverage.upToDate` | string (date-time) | Until when the projection holds every line of the account: when the oldest line it lacks was recorded, or now minus the margin when it lacks none older. |
| `credits` | integer (int64) | What the account's credit lines of the period add up to, in the minor unit of its currency. |
| `currency` | string | The currency, by its ISO 4217 code. |
| `debits` | integer (int64) | What the account's debit lines of the period add up to, in the minor unit of its currency. |
| `from` | string (date-time) | The start of the period, included. |
| `items` | object[] | The page's movements, oldest first, each with the balance after it. |
| `items[].amount` | integer (int64) | The line's amount, in the minor unit of its currency. |
| `items[].balanceAfter` | integer (int64) | The account's balance after this line, on its normal side, in the minor unit of its currency. |
| `items[].entryId` | string (uuid) | The identifier of the entry the line belongs to. |
| `items[].entryKind` | string | The entry's kind. `manual`: recorded by hand through the API; `reversal`: undoes another entry; `hold_capture`: moves what a hold set aside; `incoming_payment`: credits a payment the simulated instant-payment rail settled; `payment_return`: gives a payment back through the rail, or what a returned payment was charged; `payout_request`: takes a payout out of its wallet; `payout_cancellation`: gives back a payout cancelled before any batch; `payout_settlement`: settles a payout the simulated bank paid; `payout_rejection`: gives back a payout the bank rejected; `payout_return`: gives back a payout the bank returned after paying it; `reconciliation_adjustment`: settles a difference that reconciliation found. |
| `items[].lineNumber` | integer (int32) | The line's number within its entry, from 1. |
| `items[].origin` | object | What the entry comes from: type `hold` for a capture, `incoming_payment`, `payment_return`, `payout` or `reconciliation_resolution`. Null for a manual entry and a reversal. |
| `items[].origin.id` | string (uuid) | The operation's identifier: the hold's, the payment's, the return's, the payout's or the adjustment's. |
| `items[].origin.type` | string | The type of operation, in lowercase words joined by underscores. The API writes these: `hold`: the hold whose capture the entry records; `incoming_payment`: an incoming payment; `payment_return`: the return of an incoming payment; `payout`: a payout by bank batch; `reconciliation_resolution`: the approved adjustment of a reconciliation difference. |
| `items[].recordedAt` | string (date-time) | When the entry was recorded. |
| `items[].reverses` | string (uuid) | The identifier of the entry this one reverses; null unless the entry is a reversal. |
| `items[].side` | string | The line's side. `debit`: it debits the account; `credit`: it credits the account. A line on the account's normal side raises its balance; one on the other side lowers it. |
| `movements` | integer (int64) | How many lines of the account the whole period holds, on every page together. |
| `nextCursor` | string | The cursor of the next page, passed back as `cursor`; null on the last page. |
| `normalSide` | string | The side that raises the account's balance. `debit`: for assets and expenses; `credit`: for liabilities, equity and income. |
| `openingBalance` | integer (int64) | The balance before the period, on the account's normal side, in the minor unit of its currency. |
| `to` | string (date-time) | The end of the period, excluded: the `to` asked for, or the instant of the request when it was left out. |
| `walletId` | string (uuid) | The wallet's identifier when the account is a wallet's; null otherwise. |

**Errors**

Of its own: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`account-not-found`](../problems.md#account-not-found) (404), [`statement-account-required`](../problems.md#statement-account-required) (400), [`report-period-too-long`](../problems.md#report-period-too-long) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reports/statement?walletId=019ae000-0000-7000-8000-000000000043&from=2026-12-02T15:00:00Z&limit=3"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "accountId": "019ae000-0000-7000-8000-000000000034",
  "accountCode": "2200.0000002",
  "accountName": "Café Demo Manila",
  "walletId": "019ae000-0000-7000-8000-000000000043",
  "currency": "COP",
  "normalSide": "credit",
  "from": "2026-12-02T15:00:00Z",
  "to": "2026-12-02T15:19:00Z",
  "openingBalance": 0,
  "debits": 172116234,
  "credits": 271300000,
  "closingBalance": 99183766,
  "movements": 33,
  "check": {
    "name": "opening_plus_movements_equals_closing",
    "left": 99183766,
    "right": 99183766,
    "holds": true
  },
  "coverage": {
    "complete": false,
    "reason": "period_not_ended",
    "upToDate": "2026-12-02T15:18:55Z",
    "checkedAt": "2026-12-02T15:19:00Z",
    "projectionStatus": "ready"
  },
  "items": [
    {
      "entryId": "019ae000-0000-7000-8000-000000000140",
      "lineNumber": 2,
      "entryKind": "manual",
      "origin": null,
      "reverses": null,
      "side": "credit",
      "amount": 118000000,
      "recordedAt": "2026-12-02T15:05:00Z",
      "balanceAfter": 118000000
    },
    {
      "entryId": "019ae000-0000-7000-8000-000000000141",
      "lineNumber": 2,
      "entryKind": "incoming_payment",
      "origin": {
        "type": "incoming_payment",
        "id": "019ae000-0000-7000-8000-000000000142"
      },
      "reverses": null,
      "side": "credit",
      "amount": 1250000,
      "recordedAt": "2026-12-02T15:05:00Z",
      "balanceAfter": 119250000
    },
    {
      "entryId": "019ae000-0000-7000-8000-000000000141",
      "lineNumber": 3,
      "entryKind": "incoming_payment",
      "origin": {
        "type": "incoming_payment",
        "id": "019ae000-0000-7000-8000-000000000142"
      },
      "reverses": null,
      "side": "debit",
      "amount": 11250,
      "recordedAt": "2026-12-02T15:05:00Z",
      "balanceAfter": 119238750
    }
  ],
  "nextCursor": "EXAMPLE-cursor-8"
}
```

## `GET /api/v1/reports/statement.csv`

**Downloads an account's statement as CSV**

Writes the whole statement of the period, from one snapshot of the movements projection, as a CSV file named `statement-<account code>-<start day>-<end day, or now>.csv`; a statement that would pass 100,000 rows, unless configured otherwise, is refused before anything is written. Its columns are account_id, account_code, currency, normal_side, record, instant, entry_id, line_number, entry_kind, origin_type, origin_id, reverses_entry_id, debit, credit and balance, and every row repeats the first four. The `record` column says what each row is: `opening` (instant: the start; balance: the balance before the period), one `movement` per line of the account, oldest first (with its entry, its debit or credit, and the balance after it), `totals` (the period's debits and credits), `closing` (instant: the end; balance: the closing balance), and last `complete` (instant: the end) or `incomplete` (instant: until when the projection is up to date, with the reason in entry_kind). Amounts are in the minor unit of the currency, and a text that starts like a spreadsheet formula starts with an apostrophe.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `reports.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `accountId` | query | string (uuid) | The posting account of the statement; send it or `walletId`, not both. |
| `walletId` | query | string (uuid) | The wallet whose account the statement is of; send it or `accountId`, not both. |
| `from` | query | string (date-time), required | The start of the period, included. Required, as an instant; the period lasts at most 366 days unless configured otherwise. |
| `to` | query | string (date-time) | The end of the period, excluded; now when left out. It comes after `from`. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `text/csv`)

No body.

**Errors**

Of its own: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`account-not-found`](../problems.md#account-not-found) (404), [`statement-account-required`](../problems.md#statement-account-required) (400), [`report-period-too-long`](../problems.md#report-period-too-long) (422), [`report-too-many-rows`](../problems.md#report-too-many-rows) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reports/statement.csv?walletId=019ae000-0000-7000-8000-000000000043&from=2026-12-02T15:00:00Z"
```

```http
HTTP/1.1 200
Content-Type: text/csv

account_id,account_code,currency,normal_side,record,instant,entry_id,line_number,entry_kind,origin_type,origin_id,reverses_entry_id,debit,credit,balance
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,opening,2026-12-02T15:00:00Z,,,,,,,,,0
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,movement,2026-12-02T15:05:00Z,019ae000-0000-7000-8000-000000000140,2,manual,,,,,118000000,118000000
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,movement,2026-12-02T15:05:00Z,019ae000-0000-7000-8000-000000000141,2,incoming_payment,incoming_payment,019ae000-0000-7000-8000-000000000142,,,1250000,119250000
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,movement,2026-12-02T15:05:00Z,019ae000-0000-7000-8000-000000000141,3,incoming_payment,incoming_payment,019ae000-0000-7000-8000-000000000142,,11250,,119238750
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,movement,2026-12-02T15:05:00Z,019ae000-0000-7000-8000-000000000141,5,incoming_payment,incoming_payment,019ae000-0000-7000-8000-000000000142,,2138,,119236612
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,movement,2026-12-02T15:05:00Z,019ae000-0000-7000-8000-000000000141,7,incoming_payment,incoming_payment,019ae000-0000-7000-8000-000000000142,,18750,,119217862
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,movement,2026-12-02T15:05:00Z,019ae000-0000-7000-8000-000000000143,2,incoming_payment,incoming_payment,019ae000-0000-7000-8000-000000000144,,,4800000,124017862
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,movement,2026-12-02T15:05:00Z,019ae000-0000-7000-8000-000000000143,3,incoming_payment,incoming_payment,019ae000-0000-7000-8000-000000000144,,43200,,123974662
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,movement,2026-12-02T15:05:00Z,019ae000-0000-7000-8000-000000000143,5,incoming_payment,incoming_payment,019ae000-0000-7000-8000-000000000144,,8208,,123966454
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,movement,2026-12-02T15:05:00Z,019ae000-0000-7000-8000-000000000143,7,incoming_payment,incoming_payment,019ae000-0000-7000-8000-000000000144,,72000,,123894454
019ae000-0000-7000-8000-000000000034,2200.0000002,COP,credit,movement,2026-12-02T15:05:00Z,019ae000-0000-7000-8000-000000000145,2,incoming_payment,incoming_payment,019ae000-0000-7000-8000-000000000146,,,980000,124874454
```

(the first 12 lines of 38)

## `GET /api/v1/reports/trial-balance`

**Reads the trial balance of one currency**

Reads the ledger's own lines in one snapshot, never the movements projection: for every posting account of the currency, its balance at the start of the period, its debits and credits in it and its balance at the end, each on the account's normal side, with a subtotal for every group up to the five classes. The answer adds the period's totals and the report's equalities, each with both of its sides. When the period runs until now, each posting account also carries its ledger balance, and one more equality compares the two. It is a management report of this product, made with its example chart, not a financial statement.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `reports.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `currency` | query | string, required | The currency, by its ISO 4217 code: three letters, in upper or lower case. Required. |
| `from` | query | string (date-time), required | The start of the period, included. Required, as an instant; the period lasts at most 366 days unless configured otherwise. |
| `to` | query | string (date-time) | The end of the period, excluded; now when left out. It comes after `from`. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `asOf` | string (date-time) | When the report's snapshot was taken. |
| `balanced` | boolean | Whether every equality holds. |
| `checks` | object[] | The report's equalities, in this order: `period_debits_equal_credits`, `opening_debit_balances_equal_credit_balances`, `closing_debit_balances_equal_credit_balances` and, when the period runs until now, `closing_balances_equal_ledger_balances`. |
| `checks[].holds` | boolean | Whether both sides are equal. |
| `checks[].left` | integer (int64) | The left side, in the minor unit of the currency; for `closing_balances_equal_ledger_balances`, how many posting accounts match. |
| `checks[].name` | string | The equality. `opening_plus_movements_equals_closing`, in a statement: the opening balance, plus what raised it, minus what lowered it, gives the closing balance. In a trial balance: `period_debits_equal_credits`: the period's debits equal its credits; `opening_debit_balances_equal_credit_balances`: at the start, the balances of debit-side accounts add up to those of credit-side accounts; `closing_debit_balances_equal_credit_balances`: the same at the end; `closing_balances_equal_ledger_balances`, only when the period runs until now: each posting account's closing balance equals its ledger balance. |
| `checks[].right` | integer (int64) | The right side, in the minor unit of the currency; for `closing_balances_equal_ledger_balances`, how many posting accounts there are. |
| `closingCreditBalances` | integer (int64) | The sum of the closing balances of the posting accounts whose normal side is credit (liabilities, equity and income), in the minor unit of its currency. |
| `closingDebitBalances` | integer (int64) | The sum of the closing balances of the posting accounts whose normal side is debit (assets and expenses), in the minor unit of its currency. |
| `currency` | string | The currency, by its ISO 4217 code. |
| `from` | string (date-time) | The start of the period, included. |
| `openingCreditBalances` | integer (int64) | The sum of the opening balances of the posting accounts whose normal side is credit (liabilities, equity and income), in the minor unit of its currency. |
| `openingDebitBalances` | integer (int64) | The sum of the opening balances of the posting accounts whose normal side is debit (assets and expenses), in the minor unit of its currency. |
| `rows` | object[] | The rows, by account code: every posting account of the currency, open or closed, and the subtotal of each group that has one of them under it. |
| `rows[].accountId` | string (uuid) | The account's identifier. |
| `rows[].closingBalance` | integer (int64) | The balance at the end of the period, on the account's normal side and negative on the other, in the minor unit of its currency. A group's is the sum of its posting accounts'. |
| `rows[].code` | string | The account's code in the chart of accounts. |
| `rows[].credits` | integer (int64) | The credits of the period, in the minor unit of its currency. A group's are the sum of its posting accounts'. |
| `rows[].debits` | integer (int64) | The debits of the period, in the minor unit of its currency. A group's are the sum of its posting accounts'. |
| `rows[].kind` | string | What the row is. `group`: the subtotal of the posting accounts under a group; `posting`: an account that receives entries. |
| `rows[].ledgerBalance` | integer (int64) | The account's ledger balance in the same snapshot, on its normal side, in the minor unit of its currency: its kept balance with the changes still pending. Only for a posting account when the period runs until now; null otherwise. |
| `rows[].level` | integer (int32) | How deep the account hangs in the chart: 0 for the five classes, 1 for the accounts right under them, and so on. |
| `rows[].name` | string | The account's name in the chart of accounts. |
| `rows[].normalSide` | string | The side that raises the account's balance. `debit`: for assets and expenses; `credit`: for liabilities, equity and income. |
| `rows[].openingBalance` | integer (int64) | The balance at the start of the period, on the account's normal side and negative on the other, in the minor unit of its currency. A group's is the sum of its posting accounts'. |
| `rows[].parentId` | string (uuid) | The identifier of the group the account hangs from; null for the five classes. |
| `rows[].purpose` | string | The role of a system account; null for any other account. `assets`: the assets group; `rail_clearing`: money in transit through the simulated instant-payment rail until it settles; `payout_bank`: the account at the simulated bank that payouts are paid from, one per currency; `liabilities`: the liabilities group; `customer_wallets`: the group of customers' wallet accounts; `merchant_wallets`: the group of merchants' wallet accounts; `payouts_in_transit`: payouts that left their wallet and that the bank has not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed; `withholdings_payable`: the taxes withheld, still owed; `incoming_payments_to_return`: incoming payments the rail settled for a wallet that no longer took them, owed back to the payer; `payouts_to_return`: payouts that came back when their wallet no longer took entries, owed to its holder; `unidentified_rail_funds`: money the rail's settlement file shows and the ledger has not identified, owed until it is; `equity`: the equity group; `capital`: the capital the owners contributed; `income`: the income group; `fee_income`: the fees merchants are charged on incoming payments; `expenses`: the expenses group; `rail_costs`: what the rail charges, which no operation posts to; `bank_costs`: what the bank charges for batches, which no operation posts to; `reconciliation_adjustments`: the adjusting entries that settle reconciliation differences. |
| `rows[].type` | string | The account's class. `asset`: what the organization owns or is owed; `liability`: what it owes; `equity`: the owners' stake; `income`: what it earns; `expense`: what it spends. |
| `rows[].walletId` | string (uuid) | The wallet's identifier when the account is a wallet's; null otherwise. |
| `to` | string (date-time) | The end of the period, excluded; null when the period runs until `asOf`. |
| `totalCredits` | integer (int64) | The period's credits of every posting account, in the minor unit of its currency. |
| `totalDebits` | integer (int64) | The period's debits of every posting account, in the minor unit of its currency. |

**Errors**

Of its own: [`report-period-too-long`](../problems.md#report-period-too-long) (422), [`report-too-many-rows`](../problems.md#report-too-many-rows) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reports/trial-balance?currency=COP&from=2026-12-02T15:00:00Z"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "currency": "COP",
  "from": "2026-12-02T15:00:00Z",
  "to": null,
  "asOf": "2026-12-02T15:19:10Z",
  "rows": [
    {
      "accountId": "019ae000-0000-7000-8000-000000000005",
      "code": "1000",
      "name": "Assets",
      "purpose": "assets",
      "type": "asset",
      "kind": "group",
      "level": 0,
      "parentId": null,
      "walletId": null,
      "normalSide": "debit",
      "openingBalance": 0,
      "debits": 3304900000,
      "credits": 492640000,
      "closingBalance": 2812260000,
      "ledgerBalance": null
    },
    {
      "accountId": "019ae000-0000-7000-8000-000000000006",
      "code": "1100",
      "name": "Instant-payment rail clearing",
      "purpose": "rail_clearing",
      "type": "asset",
      "kind": "posting",
      "level": 1,
      "parentId": "019ae000-0000-7000-8000-000000000005",
      "walletId": null,
      "normalSide": "debit",
      "openingBalance": 0,
      "debits": 418450000,
      "credits": 372190000,
      "closingBalance": 46260000,
      "ledgerBalance": 46260000
    },
    {
      "accountId": "019ae000-0000-7000-8000-000000000007",
      "code": "1200",
      "name": "Payout bank",
      "purpose": "payout_bank",
      "type": "asset",
      "kind": "posting",
      "level": 1,
      "parentId": "019ae000-0000-7000-8000-000000000005",
      "walletId": null,
      "normalSide": "debit",
      "openingBalance": 0,
      "debits": 2886450000,
      "credits": 120450000,
      "closingBalance": 2766000000,
      "ledgerBalance": 2766000000
    }
  ],
  "totalDebits": 3953311595,
  "totalCredits": 3953311595,
  "openingDebitBalances": 0,
  "openingCreditBalances": 0,
  "closingDebitBalances": 2812260000,
  "closingCreditBalances": 2812260000,
  "checks": [
    {
      "name": "period_debits_equal_credits",
      "left": 3953311595,
      "right": 3953311595,
      "holds": true
    },
    {
      "name": "opening_debit_balances_equal_credit_balances",
      "left": 0,
      "right": 0,
      "holds": true
    },
    {
      "name": "closing_debit_balances_equal_credit_balances",
      "left": 2812260000,
      "right": 2812260000,
      "holds": true
    }
  ],
  "balanced": true
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/reports.json) has them whole.

## `GET /api/v1/reports/trial-balance.csv`

**Downloads the trial balance of one currency as CSV**

Writes the same trial balance as a CSV file named `trial-balance-<currency>-<start day>-<end day, or now>.csv`. Its columns are record, currency, code, name, type, kind, level, normal_side, opening_balance, debits, credits, closing_balance, ledger_balance and holds. The `record` column says what each row is: one `account` per row of the report, then one `totals` with the period's debits and credits, then one `check` per equality, with its name in code, its left side in opening_balance, its right side in closing_balance, and whether it holds in holds. Amounts are in the minor unit of the currency, and a text that starts like a spreadsheet formula starts with an apostrophe.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `reports.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `currency` | query | string, required | The currency, by its ISO 4217 code: three letters, in upper or lower case. Required. |
| `from` | query | string (date-time), required | The start of the period, included. Required, as an instant; the period lasts at most 366 days unless configured otherwise. |
| `to` | query | string (date-time) | The end of the period, excluded; now when left out. It comes after `from`. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `text/csv`)

No body.

**Errors**

Of its own: [`report-period-too-long`](../problems.md#report-period-too-long) (422), [`report-too-many-rows`](../problems.md#report-too-many-rows) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reports/trial-balance.csv?currency=COP&from=2026-12-02T15:00:00Z"
```

```http
HTTP/1.1 200
Content-Type: text/csv

record,currency,code,name,type,kind,level,normal_side,opening_balance,debits,credits,closing_balance,ledger_balance,holds
account,COP,1000,Assets,asset,group,0,debit,0,3304900000,492640000,2812260000,,
account,COP,1100,Instant-payment rail clearing,asset,posting,1,debit,0,418450000,372190000,46260000,46260000,
account,COP,1200,Payout bank,asset,posting,1,debit,0,2886450000,120450000,2766000000,2766000000,
account,COP,2000,Liabilities,liability,group,0,credit,0,629713315,941340255,311626940,,
account,COP,2100,Customer wallets,liability,group,1,credit,0,0,0,0,,
account,COP,2100.0000003,Mariana Zapata,liability,posting,2,credit,0,0,0,0,0,
account,COP,2200,Merchant wallets,liability,group,1,credit,0,504430792,811320000,306889208,,
account,COP,2200.0000001,Flores Demo Santa Elena,liability,posting,2,credit,0,332314558,540020000,207705442,207705442,
account,COP,2200.0000002,Café Demo Manila,liability,posting,2,credit,0,172116234,271300000,99183766,99183766,
account,COP,2300,Payouts in transit,liability,posting,1,credit,0,125000000,125000000,0,0,
account,COP,2400,VAT payable,liability,posting,1,credit,0,47173,167455,120282,120282,
```

(the first 12 lines of 30)

## `GET /api/v1/reports/withholding-summary`

**Reads a merchant's withholding summary for a year**

Gathers, for one merchant's wallet and one year, the organization's details as withholding agent in force now, the merchant's details and, per withholding rule and rate, the base and what was withheld from the merchant's payments. A payment counts in the year it was credited, in the America/Bogota time zone, unless a return undid its charges. The merchant's document is masked unless the caller also holds `personal.data.view`. The summary carries no signature and is not a certificate.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `pricing.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `walletId` | query | string (uuid), required | The identifier of the merchant's wallet. |
| `year` | query | integer (int32), required | The year, from 2000 to 9999. It runs from January 1 to December 31 in the America/Bogota time zone. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `agent` | object | The organization's details as withholding agent, in their version in force now. |
| `agent.address` | string | The organization's address. |
| `agent.city` | string | The city of the address. |
| `agent.legalName` | string | The organization's legal name, from its details as withholding agent in force now. |
| `agent.nit` | string | The organization's NIT: the digits, a hyphen and the check digit. |
| `city` | string | The city of the withholding agent's address, the same as `agent.city`. |
| `currency` | string | The currency, by its ISO 4217 code: always COP. |
| `generatedAt` | string (date-time) | When the summary was made. |
| `lines` | object[] | One line per withholding rule, name and rate, oldest rule first, then by rate and name; empty when no payment of the year had a withholding. |
| `lines[].base` | integer (int64) | What those payments add up to, in the minor unit of its currency. |
| `lines[].concept` | string | The rule's name in the version that was applied. |
| `lines[].payments` | integer (int64) | How many of the year's payments the rule was applied to with this name and rate. |
| `lines[].rate` | integer (int32) | The rate that was applied, in thousandths of a percent (1200 is 1.2 %). |
| `lines[].ruleId` | string (uuid) | The identifier of the withholding rule. |
| `lines[].tax` | string | The tax the rule withholds on account of. `income`: income tax; `vat`: VAT; `ica`: ICA. |
| `lines[].withheld` | integer (int64) | What the rule withheld from those payments, in the minor unit of its currency. |
| `merchant` | object | The merchant: its wallet, its holder's name and its document. |
| `merchant.document` | object | The holder's identity document, as it is now. |
| `merchant.document.number` | string | The document's number: whole when the caller also holds `personal.data.view`; otherwise masked: four asterisks and its last characters (at most four, and never more than half). |
| `merchant.document.type` | string | The kind of document. `cc`: citizenship card; `ce`: foreigner's identity card; `nit`: tax identification number, with its check digit; `pp`: passport. |
| `merchant.name` | string | The name of the wallet's holder, as it is now. |
| `merchant.walletId` | string (uuid) | The identifier of the merchant's wallet. |
| `paymentConcept` | string | What the payments were, as a code: always `incoming_instant_payments`, incoming payments of the simulated instant-payment rail. |
| `payments` | integer (int64) | How many of the merchant's payments credited in the year, and not returned, had a withholding. |
| `totalBase` | integer (int64) | What those payments add up to, in the minor unit of its currency. |
| `totalWithheld` | integer (int64) | What was withheld from them, the sum of the lines' `withheld`, in the minor unit of its currency. |
| `year` | integer (int32) | The year the summary covers: the payments credited from January 1 to December 31 in the America/Bogota time zone. |

**Errors**

Of its own: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`wallet-not-a-merchant`](../problems.md#wallet-not-a-merchant) (422), [`merchant-document-required`](../problems.md#merchant-document-required) (422), [`withholding-agent-required`](../problems.md#withholding-agent-required) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reports/withholding-summary?walletId=019ae000-0000-7000-8000-000000000052&year=2026"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "year": 2026,
  "city": "Medellín",
  "agent": {
    "legalName": "Demo Marketplace SAS",
    "nit": "999000111-4",
    "address": "Calle 10 # 00-00, oficina 102 (synthetic address)",
    "city": "Medellín"
  },
  "merchant": {
    "walletId": "019ae000-0000-7000-8000-000000000052",
    "name": "Flores Demo Santa Elena",
    "document": {
      "type": "nit",
      "number": "999000222-3"
    }
  },
  "currency": "COP",
  "paymentConcept": "incoming_instant_payments",
  "payments": 4,
  "totalBase": 33530000,
  "totalWithheld": 502950,
  "lines": [
    {
      "ruleId": "019ae000-0000-7000-8000-000000000060",
      "tax": "income",
      "concept": "Income tax withholding (example rate)",
      "rate": 1500,
      "payments": 4,
      "base": 33530000,
      "withheld": 502950
    }
  ],
  "generatedAt": "2026-12-02T15:19:30Z"
}
```
