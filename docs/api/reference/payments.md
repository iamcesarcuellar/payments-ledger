# Payments

[Español](../../es/api/reference/payments.md)

Incoming payments through the simulated rail, their returns and their refunds.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/payments`](#get-apiv1payments) | Lists the organization's incoming payments |
| [`GET /api/v1/payments/{paymentId}`](#get-apiv1paymentspaymentid) | Gets an incoming payment |
| [`GET /api/v1/payments/{paymentId}/refunds`](#get-apiv1paymentspaymentidrefunds) | Lists the refunds of a payment |
| [`POST /api/v1/payments/{paymentId}/refunds`](#post-apiv1paymentspaymentidrefunds) | Refunds part or all of a payment to its payer |
| [`GET /api/v1/payments/{paymentId}/refunds/{refundId}`](#get-apiv1paymentspaymentidrefundsrefundid) | Gets one refund of a payment |
| [`POST /api/v1/payments/{paymentId}/return`](#post-apiv1paymentspaymentidreturn) | Returns an incoming payment to its payer, whole |

## `GET /api/v1/payments`

**Lists the organization's incoming payments**

Reads the incoming payments the simulated instant-payment rail delivered to the organization, rejected ones included, each with its wallet, its charges, its latest return and what its refunds add up to.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `payments.view`; a session or an API token | not read | by cursor |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `status` | query | string | Only the payments in this status. `received`: matches none, as a payment is decided as it arrives; `accepted`: waiting for the rail; `rejected`: refused by the ledger; `completed`: credited to the wallet; `unapplied`: settled into account 2600; `failed`: not settled by the rail; `returned`: given back to the payer. |
| `walletId` | query | string (uuid) | Only the payments to this wallet; a wallet the organization does not have matches none. |
| `from` | query | string (date-time) | The start of the period, included, on `receivedAt`: an ISO 8601 instant, as in 2026-03-01T05:00:00Z. |
| `to` | query | string (date-time) | The end of the period, excluded, on `receivedAt`: an ISO 8601 instant, after `from` when both are given. |
| `cursor` | query | string | The `nextCursor` of the previous page; left out for the first page. |
| `limit` | query | integer (int32) | The page size, from 1 to 200; 50 when left out. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The page's payments, newest first. |
| `items[].amount` | integer (int64) | The payment's amount, in the minor unit of its currency; null only for a rejected payment whose amount could not be read. |
| `items[].availableAt` | string (date-time) | When the payment's net became or becomes available in the wallet, once its release schedule lets it go; null when nothing reached a wallet. |
| `items[].charges` | object | What the payment was charged when it was credited to a wallet; null when its money reached no wallet, and for payments credited before charges existed. |
| `items[].charges.amount` | integer (int64) | The payment's amount, in the minor unit of its currency; it equals `net` plus `charged`. |
| `items[].charges.charged` | integer (int64) | What the organization charged, in the minor unit of its currency: the sum of the charges. |
| `items[].charges.creditedAt` | string (date-time) | When the payment was credited to the wallet; the prices in force then are the ones applied. |
| `items[].charges.currency` | string | The currency, by its ISO 4217 code. |
| `items[].charges.items` | object[] | The charges, the fee first, then its VAT, then the withholdings; a charge of 0 is listed too. Empty on a customer's wallet, and when no fee was in force and no withholding rule was on. |
| `items[].charges.items[].amount` | integer (int64) | What was charged, in the minor unit of its currency: `calculatedAmount`, or less when the charges did not fit in the payment (the withholdings are taken first, then the fee shrinks with its VAT). A charge of 0 leaves no line in the payment's entry. |
| `items[].charges.items[].base` | integer (int64) | What the rate applied to, in the minor unit of its currency: the payment's amount for the fee and the withholdings, the fee charged for the VAT. |
| `items[].charges.items[].calculatedAmount` | integer (int64) | What the rate gave, rounded half up, in the minor unit of its currency; for the fee, plus its fixed part and kept within its minimum and maximum. |
| `items[].charges.items[].concept` | string | What the charge is. `fee`: the fee, credited to fee income (4100); `vat`: the VAT on the fee, credited to VAT payable (2400); `withholding`: a withholding, credited to withholdings payable (2500). |
| `items[].charges.items[].fixedAmount` | integer (int64) | The fee's fixed part, added to what its rate gave, in the minor unit of its currency; null for the VAT and the withholdings. |
| `items[].charges.items[].maximumAmount` | integer (int64) | The fee's maximum, in the minor unit of its currency; null when the fee has none, and for the VAT and the withholdings. |
| `items[].charges.items[].minimumAmount` | integer (int64) | The fee's minimum, in the minor unit of its currency; null when the fee has none, and for the VAT and the withholdings. |
| `items[].charges.items[].name` | string | The name of the withholding rule, as it was when applied; null for the fee and its VAT. |
| `items[].charges.items[].number` | integer (int32) | The charge's place among the payment's charges, from 1: the fee, then its VAT, then the withholdings. |
| `items[].charges.items[].rate` | integer (int32) | The rate applied to `base`, in thousandths of a percent (1200 is 1.2 %). |
| `items[].charges.items[].ruleId` | string (uuid) | The withholding rule the charge came from; null for the fee and its VAT. |
| `items[].charges.items[].tax` | string | The tax a withholding is withheld on account of, as its rule labels it; null for the fee and its VAT. `income`: income tax; `vat`: VAT; `ica`: ICA. |
| `items[].charges.items[].versionId` | string (uuid) | The version of the price the charge came from: a version of the fee, of the VAT rate or of the withholding rule. |
| `items[].charges.net` | integer (int64) | What the wallet kept after the charges, in the minor unit of its currency. |
| `items[].charges.releaseDelaySeconds` | integer (int64) | How long the release schedule keeps the net apart after the payment is credited, in seconds: 0 (available at once) or from 60 to 2,592,000. Always 0 on a customer's wallet. |
| `items[].charges.undoneAt` | string (date-time) | When a completed return undid the charges; null until then. |
| `items[].charges.undoneBy` | string (uuid) | The identifier of the return that undid the charges; null until then. |
| `items[].currency` | string | The currency, by its ISO 4217 code: COP for every payment the ledger accepted; a rejected one keeps what the transfer said, which may be empty. |
| `items[].decidedAt` | string (date-time) | When the ledger accepted or rejected the payment. |
| `items[].endToEndId` | string | The end-to-end identifier the transfer carried; empty when it carried none. |
| `items[].entryId` | string (uuid) | The entry that recorded what the simulated rail settled, crediting the wallet or, for an unapplied payment, account 2600; null unless the payment is completed, unapplied or returned. |
| `items[].failedAt` | string (date-time) | When the payment failed; null unless it is failed. |
| `items[].id` | string (uuid) | The payment's identifier. |
| `items[].key` | object | The key the payer paid to, as the transfer named it. |
| `items[].key.type` | string | The kind of key the payer paid to, as the transfer named it, such as `mobile`; empty when it named none. |
| `items[].key.value` | string | The key's value, as the transfer named it; a `document` key's value is masked: four asterisks and its last characters. Empty when it named none. |
| `items[].latestReturn` | object | The payment's return: the pending or completed one, or else the last one rejected; null when it has none. |
| `items[].latestReturn.amount` | integer (int64) | The payment's whole amount, which goes back to the payer, in the minor unit of its currency. |
| `items[].latestReturn.chargesAmount` | integer (int64) | What the organization gives back of what it charged the payment, in the minor unit of its currency; 0 for an unapplied payment and when nothing was charged. |
| `items[].latestReturn.chargesEntryId` | string (uuid) | The entry that gave back what the organization charged, from the accounts the charges went to (4100, 2400, 2500) into 1100; null until the return is completed, and when `chargesAmount` is 0. |
| `items[].latestReturn.currency` | string | The currency, by its ISO 4217 code. |
| `items[].latestReturn.entryId` | string (uuid) | The entry that took the money back from where it waited: the capture of the hold into the rail's clearing account (1100), or for an unapplied payment the entry from 2600. Null until the return is completed, and when the net was zero. |
| `items[].latestReturn.holdId` | string (uuid) | The hold that keeps the wallet's net apart until the simulated rail answers; null for an unapplied payment, whose money waits in account 2600, and when the net was zero. |
| `items[].latestReturn.id` | string (uuid) | The return's identifier. |
| `items[].latestReturn.reason` | string | Why the payment goes back to its payer; it travels to the simulated rail with the return. `requested_by_holder`: the wallet's holder asked for it; `not_recognized`: the holder does not recognize the payment; `duplicate_payment`: the payer paid the same thing twice; `suspected_fraud`: the payment looks fraudulent; `wallet_closed`: the wallet was closed when the money arrived (an unapplied payment); `other`: another reason. |
| `items[].latestReturn.rejectionReason` | string | Why the simulated rail refused the return; null unless it is rejected. `AC03` and `AC04`: not used for returns; `AM02`: the amount is missing, not positive or more than the rail has left to give back of the payment; `AM03`: the currency is not COP; `AM05`: the return's message identifier was already used with other content; `AB05` and `AB06`: not used for returns; `MS03`: any other reason. |
| `items[].latestReturn.requestedAt` | string (date-time) | When the return was asked for. |
| `items[].latestReturn.requestedBy` | string (uuid) | Who asked for the return: a member's or an API token's identifier. |
| `items[].latestReturn.requestedByKind` | string | The kind of actor `requestedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `items[].latestReturn.resolvedAt` | string (date-time) | When the simulated rail's answer resolved the return; null while it is pending. |
| `items[].latestReturn.status` | string | Where the return stands. `pending`: waiting for the simulated rail's answer, with its money set apart; `completed`: the rail settled it and the money went back to the payer; `rejected`: the rail refused it, its hold, if it had one, was released, and the payment may be returned again. |
| `items[].orderedAt` | string (date-time) | When the simulated rail accepted the payer's order; null when the transfer did not carry that time, or carried one that could not be read. |
| `items[].payer` | object | Who paid, as the simulated rail delivered it. |
| `items[].payer.account` | string | The payer's account, masked: four asterisks and its last characters (at most four, and never more than half); null when the transfer carried none. |
| `items[].payer.name` | string | The payer's name, as the simulated rail delivered it; empty when the transfer carried none. |
| `items[].payer.participant` | string | The payer's participant at the simulated rail, as the transfer named it; empty when it named none. |
| `items[].railTransactionId` | string | The transaction's identifier at the simulated rail, unique among the organization's payments. |
| `items[].reason` | string | Why the payment was rejected or failed; null for any other status. `AC03`: the key or the account does not name a wallet of the receiving participant; `AC04`: the wallet is closed; `AM02`: the amount is missing, not positive or over the limit of an instant payment; `AM03`: the currency is not COP; `AM05`: an identifier already used with other content; `AB05`: the receiving participant did not answer in time; `AB06`: the rail did not finish in time; `MS03`: any other reason. |
| `items[].receivedAt` | string (date-time) | When the transfer reached the ledger. |
| `items[].reference` | string | The reference the transfer carried, such as a dynamic QR code's; null when it carried none. |
| `items[].refundPendingAmount` | integer (int64) | What the payment's refunds waiting for the simulated rail keep apart, in the minor unit of its currency. With `refundedAmount`, it never exceeds `amount`. |
| `items[].refundedAmount` | integer (int64) | What the payment's completed refunds gave back, in the minor unit of its currency. |
| `items[].releaseHoldId` | string (uuid) | The hold of the release schedule that keeps the net apart until `availableAt`; null when nothing was kept apart. |
| `items[].returnedAt` | string (date-time) | When a completed return gave the money back; null unless the payment is returned. |
| `items[].settledAt` | string (date-time) | When the ledger recorded what the simulated rail settled; null unless the payment is completed, unapplied or returned. |
| `items[].status` | string | Where the payment stands. `received`: never seen, as the ledger decides a payment in the transaction that records it; `accepted`: waiting for the simulated rail to settle it; `rejected`: the ledger refused it, `reason` says why, and no money moved; `completed`: settled and credited to the wallet; `unapplied`: settled, but the wallet was closed, so the money waits in account 2600 to go back; `failed`: the rail did not settle it, `reason` says why; `returned`: a completed return gave the money back to the payer. |
| `items[].wallet` | object | The wallet the key named; null when the key was not an active key of one of the organization's wallets. |
| `items[].wallet.accountCode` | string | The code of the wallet's account in the chart of accounts. |
| `items[].wallet.accountId` | string (uuid) | The identifier of the wallet's account in the ledger. |
| `items[].wallet.holderName` | string | The name of the wallet's holder. |
| `items[].wallet.id` | string (uuid) | The wallet's identifier. |
| `nextCursor` | string | The cursor of the next page, passed back as `cursor`; null on the last page. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payments?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000046",
      "status": "completed",
      "reason": null,
      "amount": 990000,
      "currency": "COP",
      "payer": {
        "name": "Jerónimo Arias (synthetic payer)",
        "account": "****0001",
        "participant": "900001"
      },
      "key": {
        "type": "mobile",
        "value": "3995550202"
      },
      "reference": null,
      "wallet": {
        "id": "019ae000-0000-7000-8000-000000000043",
        "holderName": "Café Demo Manila",
        "accountId": "019ae000-0000-7000-8000-000000000034",
        "accountCode": "2200.0000002"
      },
      "entryId": "019ae000-0000-7000-8000-000000000056",
      "railTransactionId": "019ae000-0000-7000-8000-000000000045",
      "endToEndId": "DEMOMKT0012",
      "orderedAt": "2026-12-02T15:05:00Z",
      "receivedAt": "2026-12-02T15:05:00Z",
      "decidedAt": "2026-12-02T15:05:00Z",
      "settledAt": "2026-12-02T15:05:00Z",
      "failedAt": null,
      "returnedAt": null,
      "charges": {
        "amount": 990000,
        "charged": 25453,
        "net": 964547,
        "currency": "COP",
        "creditedAt": "2026-12-02T15:05:00Z",
        "releaseDelaySeconds": 604800,
        "items": [
          {
            "number": 1,
            "concept": "fee",
            "tax": null,
            "name": null,
            "base": 990000,
            "rate": 900,
            "fixedAmount": 0,
            "minimumAmount": null,
            "maximumAmount": null,
            "calculatedAmount": 8910,
            "amount": 8910,
            "versionId": "019ae000-0000-7000-8000-000000000057",
            "ruleId": null
          },
          {
            "number": 2,
            "concept": "vat",
            "tax": null,
            "name": null,
            "base": 8910,
            "rate": 19000,
            "fixedAmount": null,
            "minimumAmount": null,
            "maximumAmount": null,
            "calculatedAmount": 1693,
            "amount": 1693,
            "versionId": "019ae000-0000-7000-8000-000000000058",
            "ruleId": null
          },
          {
            "number": 3,
            "concept": "withholding",
            "tax": "income",
            "name": "Income tax withholding (example rate)",
            "base": 990000,
            "rate": 1500,
            "fixedAmount": null,
            "minimumAmount": null,
            "maximumAmount": null,
            "calculatedAmount": 14850,
            "amount": 14850,
            "versionId": "019ae000-0000-7000-8000-000000000059",
            "ruleId": "019ae000-0000-7000-8000-000000000060"
          }
        ],
        "undoneAt": null,
        "undoneBy": null
      },
      "availableAt": "2026-12-09T15:05:00Z",
      "releaseHoldId": "019ae000-0000-7000-8000-000000000044",
      "latestReturn": null,
      "refundedAmount": 0,
      "refundPendingAmount": 0
    },
    {
      "id": "019ae000-0000-7000-8000-000000000035",
      "status": "completed",
      "reason": null,
      "amount": 4380000,
      "currency": "COP",
      "payer": {
        "name": "Natalia Bedoya (synthetic payer)",
        "account": "****0001",
        "participant": "900001"
      },
      "key": {
        "type": "mobile",
        "value": "3995550201"
      },
      "reference": null,
      "wallet": {
        "id": "019ae000-0000-7000-8000-000000000052",
        "holderName": "Flores Demo Santa Elena",
        "accountId": "019ae000-0000-7000-8000-000000000039",
        "accountCode": "2200.0000001"
      },
      "entryId": "019ae000-0000-7000-8000-000000000036",
      "railTransactionId": "019ae000-0000-7000-8000-000000000037",
      "endToEndId": "DEMOMKT0011",
      "orderedAt": "2026-12-02T15:05:00Z",
      "receivedAt": "2026-12-02T15:05:00Z",
      "decidedAt": "2026-12-02T15:05:00Z",
      "settledAt": "2026-12-02T15:05:00Z",
      "failedAt": null,
      "returnedAt": null,
      "charges": {
        "amount": 4380000,
        "charged": 163946,
        "net": 4216054,
        "currency": "COP",
        "creditedAt": "2026-12-02T15:05:00Z",
        "releaseDelaySeconds": 86400,
        "items": [
          {
            "number": 1,
            "concept": "fee",
            "tax": null,
            "name": null,
            "base": 4380000,
            "rate": 1200,
            "fixedAmount": 30000,
            "minimumAmount": null,
            "maximumAmount": null,
            "calculatedAmount": 82560,
            "amount": 82560,
            "versionId": "019ae000-0000-7000-8000-000000000061",
            "ruleId": null
          },
          {
            "number": 2,
            "concept": "vat",
            "tax": null,
            "name": null,
            "base": 82560,
            "rate": 19000,
            "fixedAmount": null,
            "minimumAmount": null,
            "maximumAmount": null,
            "calculatedAmount": 15686,
            "amount": 15686,
            "versionId": "019ae000-0000-7000-8000-000000000058",
            "ruleId": null
          },
          {
            "number": 3,
            "concept": "withholding",
            "tax": "income",
            "name": "Income tax withholding (example rate)",
            "base": 4380000,
            "rate": 1500,
            "fixedAmount": null,
            "minimumAmount": null,
            "maximumAmount": null,
            "calculatedAmount": 65700,
            "amount": 65700,
            "versionId": "019ae000-0000-7000-8000-000000000059",
            "ruleId": "019ae000-0000-7000-8000-000000000060"
          }
        ],
        "undoneAt": null,
        "undoneBy": null
      },
      "availableAt": "2026-12-03T15:00:02Z",
      "releaseHoldId": "019ae000-0000-7000-8000-000000000062",
      "latestReturn": null,
      "refundedAmount": 0,
      "refundPendingAmount": 0
    }
  ],
  "nextCursor": "EXAMPLE-cursor-4"
}
```

## `GET /api/v1/payments/{paymentId}`

**Gets an incoming payment**

Reads one incoming payment of the organization, with its wallet, its charges, its latest return and what its refunds add up to.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `payments.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `paymentId` | path | string (uuid), required | The payment's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `amount` | integer (int64) | The payment's amount, in the minor unit of its currency; null only for a rejected payment whose amount could not be read. |
| `availableAt` | string (date-time) | When the payment's net became or becomes available in the wallet, once its release schedule lets it go; null when nothing reached a wallet. |
| `charges` | object | What the payment was charged when it was credited to a wallet; null when its money reached no wallet, and for payments credited before charges existed. |
| `charges.amount` | integer (int64) | The payment's amount, in the minor unit of its currency; it equals `net` plus `charged`. |
| `charges.charged` | integer (int64) | What the organization charged, in the minor unit of its currency: the sum of the charges. |
| `charges.creditedAt` | string (date-time) | When the payment was credited to the wallet; the prices in force then are the ones applied. |
| `charges.currency` | string | The currency, by its ISO 4217 code. |
| `charges.items` | object[] | The charges, the fee first, then its VAT, then the withholdings; a charge of 0 is listed too. Empty on a customer's wallet, and when no fee was in force and no withholding rule was on. |
| `charges.items[].amount` | integer (int64) | What was charged, in the minor unit of its currency: `calculatedAmount`, or less when the charges did not fit in the payment (the withholdings are taken first, then the fee shrinks with its VAT). A charge of 0 leaves no line in the payment's entry. |
| `charges.items[].base` | integer (int64) | What the rate applied to, in the minor unit of its currency: the payment's amount for the fee and the withholdings, the fee charged for the VAT. |
| `charges.items[].calculatedAmount` | integer (int64) | What the rate gave, rounded half up, in the minor unit of its currency; for the fee, plus its fixed part and kept within its minimum and maximum. |
| `charges.items[].concept` | string | What the charge is. `fee`: the fee, credited to fee income (4100); `vat`: the VAT on the fee, credited to VAT payable (2400); `withholding`: a withholding, credited to withholdings payable (2500). |
| `charges.items[].fixedAmount` | integer (int64) | The fee's fixed part, added to what its rate gave, in the minor unit of its currency; null for the VAT and the withholdings. |
| `charges.items[].maximumAmount` | integer (int64) | The fee's maximum, in the minor unit of its currency; null when the fee has none, and for the VAT and the withholdings. |
| `charges.items[].minimumAmount` | integer (int64) | The fee's minimum, in the minor unit of its currency; null when the fee has none, and for the VAT and the withholdings. |
| `charges.items[].name` | string | The name of the withholding rule, as it was when applied; null for the fee and its VAT. |
| `charges.items[].number` | integer (int32) | The charge's place among the payment's charges, from 1: the fee, then its VAT, then the withholdings. |
| `charges.items[].rate` | integer (int32) | The rate applied to `base`, in thousandths of a percent (1200 is 1.2 %). |
| `charges.items[].ruleId` | string (uuid) | The withholding rule the charge came from; null for the fee and its VAT. |
| `charges.items[].tax` | string | The tax a withholding is withheld on account of, as its rule labels it; null for the fee and its VAT. `income`: income tax; `vat`: VAT; `ica`: ICA. |
| `charges.items[].versionId` | string (uuid) | The version of the price the charge came from: a version of the fee, of the VAT rate or of the withholding rule. |
| `charges.net` | integer (int64) | What the wallet kept after the charges, in the minor unit of its currency. |
| `charges.releaseDelaySeconds` | integer (int64) | How long the release schedule keeps the net apart after the payment is credited, in seconds: 0 (available at once) or from 60 to 2,592,000. Always 0 on a customer's wallet. |
| `charges.undoneAt` | string (date-time) | When a completed return undid the charges; null until then. |
| `charges.undoneBy` | string (uuid) | The identifier of the return that undid the charges; null until then. |
| `currency` | string | The currency, by its ISO 4217 code: COP for every payment the ledger accepted; a rejected one keeps what the transfer said, which may be empty. |
| `decidedAt` | string (date-time) | When the ledger accepted or rejected the payment. |
| `endToEndId` | string | The end-to-end identifier the transfer carried; empty when it carried none. |
| `entryId` | string (uuid) | The entry that recorded what the simulated rail settled, crediting the wallet or, for an unapplied payment, account 2600; null unless the payment is completed, unapplied or returned. |
| `failedAt` | string (date-time) | When the payment failed; null unless it is failed. |
| `id` | string (uuid) | The payment's identifier. |
| `key` | object | The key the payer paid to, as the transfer named it. |
| `key.type` | string | The kind of key the payer paid to, as the transfer named it, such as `mobile`; empty when it named none. |
| `key.value` | string | The key's value, as the transfer named it; a `document` key's value is masked: four asterisks and its last characters. Empty when it named none. |
| `latestReturn` | object | The payment's return: the pending or completed one, or else the last one rejected; null when it has none. |
| `latestReturn.amount` | integer (int64) | The payment's whole amount, which goes back to the payer, in the minor unit of its currency. |
| `latestReturn.chargesAmount` | integer (int64) | What the organization gives back of what it charged the payment, in the minor unit of its currency; 0 for an unapplied payment and when nothing was charged. |
| `latestReturn.chargesEntryId` | string (uuid) | The entry that gave back what the organization charged, from the accounts the charges went to (4100, 2400, 2500) into 1100; null until the return is completed, and when `chargesAmount` is 0. |
| `latestReturn.currency` | string | The currency, by its ISO 4217 code. |
| `latestReturn.entryId` | string (uuid) | The entry that took the money back from where it waited: the capture of the hold into the rail's clearing account (1100), or for an unapplied payment the entry from 2600. Null until the return is completed, and when the net was zero. |
| `latestReturn.holdId` | string (uuid) | The hold that keeps the wallet's net apart until the simulated rail answers; null for an unapplied payment, whose money waits in account 2600, and when the net was zero. |
| `latestReturn.id` | string (uuid) | The return's identifier. |
| `latestReturn.reason` | string | Why the payment goes back to its payer; it travels to the simulated rail with the return. `requested_by_holder`: the wallet's holder asked for it; `not_recognized`: the holder does not recognize the payment; `duplicate_payment`: the payer paid the same thing twice; `suspected_fraud`: the payment looks fraudulent; `wallet_closed`: the wallet was closed when the money arrived (an unapplied payment); `other`: another reason. |
| `latestReturn.rejectionReason` | string | Why the simulated rail refused the return; null unless it is rejected. `AC03` and `AC04`: not used for returns; `AM02`: the amount is missing, not positive or more than the rail has left to give back of the payment; `AM03`: the currency is not COP; `AM05`: the return's message identifier was already used with other content; `AB05` and `AB06`: not used for returns; `MS03`: any other reason. |
| `latestReturn.requestedAt` | string (date-time) | When the return was asked for. |
| `latestReturn.requestedBy` | string (uuid) | Who asked for the return: a member's or an API token's identifier. |
| `latestReturn.requestedByKind` | string | The kind of actor `requestedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `latestReturn.resolvedAt` | string (date-time) | When the simulated rail's answer resolved the return; null while it is pending. |
| `latestReturn.status` | string | Where the return stands. `pending`: waiting for the simulated rail's answer, with its money set apart; `completed`: the rail settled it and the money went back to the payer; `rejected`: the rail refused it, its hold, if it had one, was released, and the payment may be returned again. |
| `orderedAt` | string (date-time) | When the simulated rail accepted the payer's order; null when the transfer did not carry that time, or carried one that could not be read. |
| `payer` | object | Who paid, as the simulated rail delivered it. |
| `payer.account` | string | The payer's account, masked: four asterisks and its last characters (at most four, and never more than half); null when the transfer carried none. |
| `payer.name` | string | The payer's name, as the simulated rail delivered it; empty when the transfer carried none. |
| `payer.participant` | string | The payer's participant at the simulated rail, as the transfer named it; empty when it named none. |
| `railTransactionId` | string | The transaction's identifier at the simulated rail, unique among the organization's payments. |
| `reason` | string | Why the payment was rejected or failed; null for any other status. `AC03`: the key or the account does not name a wallet of the receiving participant; `AC04`: the wallet is closed; `AM02`: the amount is missing, not positive or over the limit of an instant payment; `AM03`: the currency is not COP; `AM05`: an identifier already used with other content; `AB05`: the receiving participant did not answer in time; `AB06`: the rail did not finish in time; `MS03`: any other reason. |
| `receivedAt` | string (date-time) | When the transfer reached the ledger. |
| `reference` | string | The reference the transfer carried, such as a dynamic QR code's; null when it carried none. |
| `refundPendingAmount` | integer (int64) | What the payment's refunds waiting for the simulated rail keep apart, in the minor unit of its currency. With `refundedAmount`, it never exceeds `amount`. |
| `refundedAmount` | integer (int64) | What the payment's completed refunds gave back, in the minor unit of its currency. |
| `releaseHoldId` | string (uuid) | The hold of the release schedule that keeps the net apart until `availableAt`; null when nothing was kept apart. |
| `returnedAt` | string (date-time) | When a completed return gave the money back; null unless the payment is returned. |
| `settledAt` | string (date-time) | When the ledger recorded what the simulated rail settled; null unless the payment is completed, unapplied or returned. |
| `status` | string | Where the payment stands. `received`: never seen, as the ledger decides a payment in the transaction that records it; `accepted`: waiting for the simulated rail to settle it; `rejected`: the ledger refused it, `reason` says why, and no money moved; `completed`: settled and credited to the wallet; `unapplied`: settled, but the wallet was closed, so the money waits in account 2600 to go back; `failed`: the rail did not settle it, `reason` says why; `returned`: a completed return gave the money back to the payer. |
| `wallet` | object | The wallet the key named; null when the key was not an active key of one of the organization's wallets. |
| `wallet.accountCode` | string | The code of the wallet's account in the chart of accounts. |
| `wallet.accountId` | string (uuid) | The identifier of the wallet's account in the ledger. |
| `wallet.holderName` | string | The name of the wallet's holder. |
| `wallet.id` | string (uuid) | The wallet's identifier. |

**Errors**

Of its own: [`payment-not-found`](../problems.md#payment-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payments/019ae000-0000-7000-8000-000000000035"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000035",
  "status": "completed",
  "reason": null,
  "amount": 4380000,
  "currency": "COP",
  "payer": {
    "name": "Natalia Bedoya (synthetic payer)",
    "account": "****0001",
    "participant": "900001"
  },
  "key": {
    "type": "mobile",
    "value": "3995550201"
  },
  "reference": null,
  "wallet": {
    "id": "019ae000-0000-7000-8000-000000000052",
    "holderName": "Flores Demo Santa Elena",
    "accountId": "019ae000-0000-7000-8000-000000000039",
    "accountCode": "2200.0000001"
  },
  "entryId": "019ae000-0000-7000-8000-000000000036",
  "railTransactionId": "019ae000-0000-7000-8000-000000000037",
  "endToEndId": "DEMOMKT0011",
  "orderedAt": "2026-12-02T15:05:00Z",
  "receivedAt": "2026-12-02T15:05:00Z",
  "decidedAt": "2026-12-02T15:05:00Z",
  "settledAt": "2026-12-02T15:05:00Z",
  "failedAt": null,
  "returnedAt": null,
  "charges": {
    "amount": 4380000,
    "charged": 163946,
    "net": 4216054,
    "currency": "COP",
    "creditedAt": "2026-12-02T15:05:00Z",
    "releaseDelaySeconds": 86400,
    "items": [
      {
        "number": 1,
        "concept": "fee",
        "tax": null,
        "name": null,
        "base": 4380000,
        "rate": 1200,
        "fixedAmount": 30000,
        "minimumAmount": null,
        "maximumAmount": null,
        "calculatedAmount": 82560,
        "amount": 82560,
        "versionId": "019ae000-0000-7000-8000-000000000061",
        "ruleId": null
      },
      {
        "number": 2,
        "concept": "vat",
        "tax": null,
        "name": null,
        "base": 82560,
        "rate": 19000,
        "fixedAmount": null,
        "minimumAmount": null,
        "maximumAmount": null,
        "calculatedAmount": 15686,
        "amount": 15686,
        "versionId": "019ae000-0000-7000-8000-000000000058",
        "ruleId": null
      },
      {
        "number": 3,
        "concept": "withholding",
        "tax": "income",
        "name": "Income tax withholding (example rate)",
        "base": 4380000,
        "rate": 1500,
        "fixedAmount": null,
        "minimumAmount": null,
        "maximumAmount": null,
        "calculatedAmount": 65700,
        "amount": 65700,
        "versionId": "019ae000-0000-7000-8000-000000000059",
        "ruleId": "019ae000-0000-7000-8000-000000000060"
      }
    ],
    "undoneAt": null,
    "undoneBy": null
  },
  "availableAt": "2026-12-03T15:00:02Z",
  "releaseHoldId": "019ae000-0000-7000-8000-000000000062",
  "latestReturn": null,
  "refundedAmount": 0,
  "refundPendingAmount": 0
}
```

## `GET /api/v1/payments/{paymentId}/refunds`

**Lists the refunds of a payment**

Reads every refund of one of the organization's incoming payments, whatever its status.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `payments.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `paymentId` | path | string (uuid), required | The payment's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The payment's refunds, oldest first. |
| `items[].amount` | integer (int64) | The amount that goes back to the payer, in the minor unit of its currency. |
| `items[].currency` | string | The currency, by its ISO 4217 code. |
| `items[].entryId` | string (uuid) | The entry that captured the hold into the rail's clearing account (1100); null unless the refund is completed. |
| `items[].holdId` | string (uuid) | The hold that keeps the refund's amount apart in the wallet until the simulated rail answers. |
| `items[].id` | string (uuid) | The refund's identifier. |
| `items[].paymentId` | string (uuid) | The identifier of the payment it refunds. |
| `items[].reason` | string | Why the organization refunds the payment; it travels to the simulated rail with the refund. `requested_by_payer`: the payer asked for it; `goods_returned`: the goods were returned; `order_cancelled`: the order was cancelled; `overpayment`: the payer paid too much; `other`: another reason. |
| `items[].rejectionReason` | string | Why the simulated rail refused the refund; null unless it is rejected. `AC03` and `AC04`: not used for refunds; `AM02`: the amount is missing, not positive or more than the rail has left to give back of the payment; `AM03`: the currency is not COP; `AM05`: the refund's message identifier was already used with other content; `AB05` and `AB06`: not used for refunds; `MS03`: any other reason. |
| `items[].requestedAt` | string (date-time) | When the refund was asked for. |
| `items[].requestedBy` | string (uuid) | Who asked for the refund: a member's or an API token's identifier. |
| `items[].requestedByKind` | string | The kind of actor `requestedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `items[].resolvedAt` | string (date-time) | When the simulated rail's answer resolved the refund; null while it is pending. |
| `items[].status` | string | Where the refund stands. `pending`: waiting for the simulated rail's answer, with its amount set apart in the wallet; `completed`: the rail settled it and the money went back to the payer; `rejected`: the rail refused it and its hold was released. |

**Errors**

Of its own: [`payment-not-found`](../problems.md#payment-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payments/019ae000-0000-7000-8000-000000000035/refunds"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000063",
      "paymentId": "019ae000-0000-7000-8000-000000000035",
      "status": "completed",
      "reason": "goods_returned",
      "amount": 1500000,
      "currency": "COP",
      "requestedAt": "2026-12-02T15:14:30Z",
      "requestedBy": "019ae000-0000-7000-8000-000000000003",
      "requestedByKind": "token",
      "resolvedAt": "2026-12-02T15:14:30Z",
      "rejectionReason": null,
      "holdId": "019ae000-0000-7000-8000-000000000064",
      "entryId": "019ae000-0000-7000-8000-000000000065"
    }
  ]
}
```

## `POST /api/v1/payments/{paymentId}/refunds`

**Refunds part or all of a payment to its payer**

Sends part or all of a completed payment back to its payer through the simulated instant-payment rail; a payment may have several refunds, and its charges stay as they were. The amount is first set apart in the wallet with a hold, from what is available: money the release schedule keeps apart does not count, and nothing is sent when the amount is not there. A payment returned whole, or with a return waiting for the rail, is not refunded, and its refunds pending and completed never add up to more than its amount. When the rail settles the refund, the hold is captured into the rail's clearing account (1100); when it rejects it, the hold is released; without an answer the refund stays pending until the ledger asks the rail again. Answers 201 with the refund as the rail left it.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `payments.refund`; a session or an API token | required | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `paymentId` | path | string (uuid), required | The payment's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string, required | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. Required: a request without it is answered 400 idempotency-key-required. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `amount` | integer (int64), required | The amount that goes back to the payer, in the minor unit of its currency: from 1 to what is left to refund, the payment's amount minus its pending and completed refunds. |
| `reason` | string, required | Why the organization refunds the payment; it travels to the simulated rail with the refund. `requested_by_payer`: the payer asked for it; `goods_returned`: the goods were returned; `order_cancelled`: the order was cancelled; `overpayment`: the payer paid too much; `other`: another reason. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `amount` | integer (int64) | The amount that goes back to the payer, in the minor unit of its currency. |
| `currency` | string | The currency, by its ISO 4217 code. |
| `entryId` | string (uuid) | The entry that captured the hold into the rail's clearing account (1100); null unless the refund is completed. |
| `holdId` | string (uuid) | The hold that keeps the refund's amount apart in the wallet until the simulated rail answers. |
| `id` | string (uuid) | The refund's identifier. |
| `paymentId` | string (uuid) | The identifier of the payment it refunds. |
| `reason` | string | Why the organization refunds the payment; it travels to the simulated rail with the refund. `requested_by_payer`: the payer asked for it; `goods_returned`: the goods were returned; `order_cancelled`: the order was cancelled; `overpayment`: the payer paid too much; `other`: another reason. |
| `rejectionReason` | string | Why the simulated rail refused the refund; null unless it is rejected. `AC03` and `AC04`: not used for refunds; `AM02`: the amount is missing, not positive or more than the rail has left to give back of the payment; `AM03`: the currency is not COP; `AM05`: the refund's message identifier was already used with other content; `AB05` and `AB06`: not used for refunds; `MS03`: any other reason. |
| `requestedAt` | string (date-time) | When the refund was asked for. |
| `requestedBy` | string (uuid) | Who asked for the refund: a member's or an API token's identifier. |
| `requestedByKind` | string | The kind of actor `requestedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `resolvedAt` | string (date-time) | When the simulated rail's answer resolved the refund; null while it is pending. |
| `status` | string | Where the refund stands. `pending`: waiting for the simulated rail's answer, with its amount set apart in the wallet; `completed`: the rail settled it and the money went back to the payer; `rejected`: the rail refused it and its hold was released. |

**Errors**

Of its own: [`payment-not-found`](../problems.md#payment-not-found) (404), [`payment-not-refundable`](../problems.md#payment-not-refundable) (409), [`refund-exceeds-payment`](../problems.md#refund-exceeds-payment) (409), [`account-takes-no-holds`](../problems.md#account-takes-no-holds) (422), [`insufficient-available-funds`](../problems.md#insufficient-available-funds) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Body, JSON, Credential, Write, Permission, Organization, Key required.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-refund-0001' -H 'Content-Type: application/json' "$API/payments/019ae000-0000-7000-8000-000000000035/refunds" \
  -d '{"amount":1500000,"reason":"goods_returned"}'
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000063",
  "paymentId": "019ae000-0000-7000-8000-000000000035",
  "status": "completed",
  "reason": "goods_returned",
  "amount": 1500000,
  "currency": "COP",
  "requestedAt": "2026-12-02T15:14:30Z",
  "requestedBy": "019ae000-0000-7000-8000-000000000003",
  "requestedByKind": "token",
  "resolvedAt": "2026-12-02T15:14:30Z",
  "rejectionReason": null,
  "holdId": "019ae000-0000-7000-8000-000000000064",
  "entryId": "019ae000-0000-7000-8000-000000000065"
}
```

## `GET /api/v1/payments/{paymentId}/refunds/{refundId}`

**Gets one refund of a payment**

Reads one refund of one of the organization's incoming payments.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `payments.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `paymentId` | path | string (uuid), required | The payment's identifier. |
| `refundId` | path | string (uuid), required | The refund's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `amount` | integer (int64) | The amount that goes back to the payer, in the minor unit of its currency. |
| `currency` | string | The currency, by its ISO 4217 code. |
| `entryId` | string (uuid) | The entry that captured the hold into the rail's clearing account (1100); null unless the refund is completed. |
| `holdId` | string (uuid) | The hold that keeps the refund's amount apart in the wallet until the simulated rail answers. |
| `id` | string (uuid) | The refund's identifier. |
| `paymentId` | string (uuid) | The identifier of the payment it refunds. |
| `reason` | string | Why the organization refunds the payment; it travels to the simulated rail with the refund. `requested_by_payer`: the payer asked for it; `goods_returned`: the goods were returned; `order_cancelled`: the order was cancelled; `overpayment`: the payer paid too much; `other`: another reason. |
| `rejectionReason` | string | Why the simulated rail refused the refund; null unless it is rejected. `AC03` and `AC04`: not used for refunds; `AM02`: the amount is missing, not positive or more than the rail has left to give back of the payment; `AM03`: the currency is not COP; `AM05`: the refund's message identifier was already used with other content; `AB05` and `AB06`: not used for refunds; `MS03`: any other reason. |
| `requestedAt` | string (date-time) | When the refund was asked for. |
| `requestedBy` | string (uuid) | Who asked for the refund: a member's or an API token's identifier. |
| `requestedByKind` | string | The kind of actor `requestedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `resolvedAt` | string (date-time) | When the simulated rail's answer resolved the refund; null while it is pending. |
| `status` | string | Where the refund stands. `pending`: waiting for the simulated rail's answer, with its amount set apart in the wallet; `completed`: the rail settled it and the money went back to the payer; `rejected`: the rail refused it and its hold was released. |

**Errors**

Of its own: [`payment-not-found`](../problems.md#payment-not-found) (404), [`refund-not-found`](../problems.md#refund-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payments/019ae000-0000-7000-8000-000000000035/refunds/019ae000-0000-7000-8000-000000000063"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000063",
  "paymentId": "019ae000-0000-7000-8000-000000000035",
  "status": "completed",
  "reason": "goods_returned",
  "amount": 1500000,
  "currency": "COP",
  "requestedAt": "2026-12-02T15:14:30Z",
  "requestedBy": "019ae000-0000-7000-8000-000000000003",
  "requestedByKind": "token",
  "resolvedAt": "2026-12-02T15:14:30Z",
  "rejectionReason": null,
  "holdId": "019ae000-0000-7000-8000-000000000064",
  "entryId": "019ae000-0000-7000-8000-000000000065"
}
```

## `POST /api/v1/payments/{paymentId}/return`

**Returns an incoming payment to its payer, whole**

Sends the whole payment back to its payer through the simulated instant-payment rail, once: only a completed or unapplied payment without refunds pending or completed is returned. A completed payment's net is first set apart in the wallet with a hold, in place of the release schedule's hold if one still keeps it apart, and nothing is sent when the net is not available. When the rail settles the return, the hold is captured into the rail's clearing account (1100), or an unapplied payment's money goes there from 2600, the charges are undone and given back from 4100, 2400 and 2500, and the payment becomes returned. When the rail rejects it, the hold is released, the charges stay and the payment may be returned again; without an answer the return stays pending, its money apart, until the ledger asks the rail again. Answers with the payment and its latest return, both as the rail left them.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `payments.return`; a session or an API token | required | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `paymentId` | path | string (uuid), required | The payment's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string, required | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. Required: a request without it is answered 400 idempotency-key-required. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `reason` | string, required | Why the payment goes back to its payer; it travels to the simulated rail with the return. `requested_by_holder`: the wallet's holder asked for it; `not_recognized`: the holder does not recognize the payment; `duplicate_payment`: the payer paid the same thing twice; `suspected_fraud`: the payment looks fraudulent; `wallet_closed`: the wallet was closed when the money arrived (an unapplied payment); `other`: another reason. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `amount` | integer (int64) | The payment's amount, in the minor unit of its currency; null only for a rejected payment whose amount could not be read. |
| `availableAt` | string (date-time) | When the payment's net became or becomes available in the wallet, once its release schedule lets it go; null when nothing reached a wallet. |
| `charges` | object | What the payment was charged when it was credited to a wallet; null when its money reached no wallet, and for payments credited before charges existed. |
| `charges.amount` | integer (int64) | The payment's amount, in the minor unit of its currency; it equals `net` plus `charged`. |
| `charges.charged` | integer (int64) | What the organization charged, in the minor unit of its currency: the sum of the charges. |
| `charges.creditedAt` | string (date-time) | When the payment was credited to the wallet; the prices in force then are the ones applied. |
| `charges.currency` | string | The currency, by its ISO 4217 code. |
| `charges.items` | object[] | The charges, the fee first, then its VAT, then the withholdings; a charge of 0 is listed too. Empty on a customer's wallet, and when no fee was in force and no withholding rule was on. |
| `charges.items[].amount` | integer (int64) | What was charged, in the minor unit of its currency: `calculatedAmount`, or less when the charges did not fit in the payment (the withholdings are taken first, then the fee shrinks with its VAT). A charge of 0 leaves no line in the payment's entry. |
| `charges.items[].base` | integer (int64) | What the rate applied to, in the minor unit of its currency: the payment's amount for the fee and the withholdings, the fee charged for the VAT. |
| `charges.items[].calculatedAmount` | integer (int64) | What the rate gave, rounded half up, in the minor unit of its currency; for the fee, plus its fixed part and kept within its minimum and maximum. |
| `charges.items[].concept` | string | What the charge is. `fee`: the fee, credited to fee income (4100); `vat`: the VAT on the fee, credited to VAT payable (2400); `withholding`: a withholding, credited to withholdings payable (2500). |
| `charges.items[].fixedAmount` | integer (int64) | The fee's fixed part, added to what its rate gave, in the minor unit of its currency; null for the VAT and the withholdings. |
| `charges.items[].maximumAmount` | integer (int64) | The fee's maximum, in the minor unit of its currency; null when the fee has none, and for the VAT and the withholdings. |
| `charges.items[].minimumAmount` | integer (int64) | The fee's minimum, in the minor unit of its currency; null when the fee has none, and for the VAT and the withholdings. |
| `charges.items[].name` | string | The name of the withholding rule, as it was when applied; null for the fee and its VAT. |
| `charges.items[].number` | integer (int32) | The charge's place among the payment's charges, from 1: the fee, then its VAT, then the withholdings. |
| `charges.items[].rate` | integer (int32) | The rate applied to `base`, in thousandths of a percent (1200 is 1.2 %). |
| `charges.items[].ruleId` | string (uuid) | The withholding rule the charge came from; null for the fee and its VAT. |
| `charges.items[].tax` | string | The tax a withholding is withheld on account of, as its rule labels it; null for the fee and its VAT. `income`: income tax; `vat`: VAT; `ica`: ICA. |
| `charges.items[].versionId` | string (uuid) | The version of the price the charge came from: a version of the fee, of the VAT rate or of the withholding rule. |
| `charges.net` | integer (int64) | What the wallet kept after the charges, in the minor unit of its currency. |
| `charges.releaseDelaySeconds` | integer (int64) | How long the release schedule keeps the net apart after the payment is credited, in seconds: 0 (available at once) or from 60 to 2,592,000. Always 0 on a customer's wallet. |
| `charges.undoneAt` | string (date-time) | When a completed return undid the charges; null until then. |
| `charges.undoneBy` | string (uuid) | The identifier of the return that undid the charges; null until then. |
| `currency` | string | The currency, by its ISO 4217 code: COP for every payment the ledger accepted; a rejected one keeps what the transfer said, which may be empty. |
| `decidedAt` | string (date-time) | When the ledger accepted or rejected the payment. |
| `endToEndId` | string | The end-to-end identifier the transfer carried; empty when it carried none. |
| `entryId` | string (uuid) | The entry that recorded what the simulated rail settled, crediting the wallet or, for an unapplied payment, account 2600; null unless the payment is completed, unapplied or returned. |
| `failedAt` | string (date-time) | When the payment failed; null unless it is failed. |
| `id` | string (uuid) | The payment's identifier. |
| `key` | object | The key the payer paid to, as the transfer named it. |
| `key.type` | string | The kind of key the payer paid to, as the transfer named it, such as `mobile`; empty when it named none. |
| `key.value` | string | The key's value, as the transfer named it; a `document` key's value is masked: four asterisks and its last characters. Empty when it named none. |
| `latestReturn` | object | The payment's return: the pending or completed one, or else the last one rejected; null when it has none. |
| `latestReturn.amount` | integer (int64) | The payment's whole amount, which goes back to the payer, in the minor unit of its currency. |
| `latestReturn.chargesAmount` | integer (int64) | What the organization gives back of what it charged the payment, in the minor unit of its currency; 0 for an unapplied payment and when nothing was charged. |
| `latestReturn.chargesEntryId` | string (uuid) | The entry that gave back what the organization charged, from the accounts the charges went to (4100, 2400, 2500) into 1100; null until the return is completed, and when `chargesAmount` is 0. |
| `latestReturn.currency` | string | The currency, by its ISO 4217 code. |
| `latestReturn.entryId` | string (uuid) | The entry that took the money back from where it waited: the capture of the hold into the rail's clearing account (1100), or for an unapplied payment the entry from 2600. Null until the return is completed, and when the net was zero. |
| `latestReturn.holdId` | string (uuid) | The hold that keeps the wallet's net apart until the simulated rail answers; null for an unapplied payment, whose money waits in account 2600, and when the net was zero. |
| `latestReturn.id` | string (uuid) | The return's identifier. |
| `latestReturn.reason` | string | Why the payment goes back to its payer; it travels to the simulated rail with the return. `requested_by_holder`: the wallet's holder asked for it; `not_recognized`: the holder does not recognize the payment; `duplicate_payment`: the payer paid the same thing twice; `suspected_fraud`: the payment looks fraudulent; `wallet_closed`: the wallet was closed when the money arrived (an unapplied payment); `other`: another reason. |
| `latestReturn.rejectionReason` | string | Why the simulated rail refused the return; null unless it is rejected. `AC03` and `AC04`: not used for returns; `AM02`: the amount is missing, not positive or more than the rail has left to give back of the payment; `AM03`: the currency is not COP; `AM05`: the return's message identifier was already used with other content; `AB05` and `AB06`: not used for returns; `MS03`: any other reason. |
| `latestReturn.requestedAt` | string (date-time) | When the return was asked for. |
| `latestReturn.requestedBy` | string (uuid) | Who asked for the return: a member's or an API token's identifier. |
| `latestReturn.requestedByKind` | string | The kind of actor `requestedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `latestReturn.resolvedAt` | string (date-time) | When the simulated rail's answer resolved the return; null while it is pending. |
| `latestReturn.status` | string | Where the return stands. `pending`: waiting for the simulated rail's answer, with its money set apart; `completed`: the rail settled it and the money went back to the payer; `rejected`: the rail refused it, its hold, if it had one, was released, and the payment may be returned again. |
| `orderedAt` | string (date-time) | When the simulated rail accepted the payer's order; null when the transfer did not carry that time, or carried one that could not be read. |
| `payer` | object | Who paid, as the simulated rail delivered it. |
| `payer.account` | string | The payer's account, masked: four asterisks and its last characters (at most four, and never more than half); null when the transfer carried none. |
| `payer.name` | string | The payer's name, as the simulated rail delivered it; empty when the transfer carried none. |
| `payer.participant` | string | The payer's participant at the simulated rail, as the transfer named it; empty when it named none. |
| `railTransactionId` | string | The transaction's identifier at the simulated rail, unique among the organization's payments. |
| `reason` | string | Why the payment was rejected or failed; null for any other status. `AC03`: the key or the account does not name a wallet of the receiving participant; `AC04`: the wallet is closed; `AM02`: the amount is missing, not positive or over the limit of an instant payment; `AM03`: the currency is not COP; `AM05`: an identifier already used with other content; `AB05`: the receiving participant did not answer in time; `AB06`: the rail did not finish in time; `MS03`: any other reason. |
| `receivedAt` | string (date-time) | When the transfer reached the ledger. |
| `reference` | string | The reference the transfer carried, such as a dynamic QR code's; null when it carried none. |
| `refundPendingAmount` | integer (int64) | What the payment's refunds waiting for the simulated rail keep apart, in the minor unit of its currency. With `refundedAmount`, it never exceeds `amount`. |
| `refundedAmount` | integer (int64) | What the payment's completed refunds gave back, in the minor unit of its currency. |
| `releaseHoldId` | string (uuid) | The hold of the release schedule that keeps the net apart until `availableAt`; null when nothing was kept apart. |
| `returnedAt` | string (date-time) | When a completed return gave the money back; null unless the payment is returned. |
| `settledAt` | string (date-time) | When the ledger recorded what the simulated rail settled; null unless the payment is completed, unapplied or returned. |
| `status` | string | Where the payment stands. `received`: never seen, as the ledger decides a payment in the transaction that records it; `accepted`: waiting for the simulated rail to settle it; `rejected`: the ledger refused it, `reason` says why, and no money moved; `completed`: settled and credited to the wallet; `unapplied`: settled, but the wallet was closed, so the money waits in account 2600 to go back; `failed`: the rail did not settle it, `reason` says why; `returned`: a completed return gave the money back to the payer. |
| `wallet` | object | The wallet the key named; null when the key was not an active key of one of the organization's wallets. |
| `wallet.accountCode` | string | The code of the wallet's account in the chart of accounts. |
| `wallet.accountId` | string (uuid) | The identifier of the wallet's account in the ledger. |
| `wallet.holderName` | string | The name of the wallet's holder. |
| `wallet.id` | string (uuid) | The wallet's identifier. |

**Errors**

Of its own: [`payment-not-found`](../problems.md#payment-not-found) (404), [`payment-already-returned`](../problems.md#payment-already-returned) (409), [`payment-return-in-progress`](../problems.md#payment-return-in-progress) (409), [`payment-not-returnable`](../problems.md#payment-not-returnable) (409), [`payment-has-refunds`](../problems.md#payment-has-refunds) (409), [`account-takes-no-holds`](../problems.md#account-takes-no-holds) (422), [`insufficient-available-funds`](../problems.md#insufficient-available-funds) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Body, JSON, Credential, Write, Permission, Organization, Key required.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-return-0001' -H 'Content-Type: application/json' "$API/payments/019ae000-0000-7000-8000-000000000066/return" \
  -d '{"reason":"requested_by_holder"}'
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000066",
  "status": "returned",
  "reason": null,
  "amount": 12000000,
  "currency": "COP",
  "payer": {
    "name": "Carolina Agudelo (synthetic payer)",
    "account": "****0001",
    "participant": "900001"
  },
  "key": {
    "type": "mobile",
    "value": "3995550201"
  },
  "reference": null,
  "wallet": {
    "id": "019ae000-0000-7000-8000-000000000052",
    "holderName": "Flores Demo Santa Elena",
    "accountId": "019ae000-0000-7000-8000-000000000039",
    "accountCode": "2200.0000001"
  },
  "entryId": "019ae000-0000-7000-8000-000000000067",
  "railTransactionId": "019ae000-0000-7000-8000-000000000032",
  "endToEndId": "DEMOMKT0009",
  "orderedAt": "2026-12-02T15:05:00Z",
  "receivedAt": "2026-12-02T15:05:00Z",
  "decidedAt": "2026-12-02T15:05:00Z",
  "settledAt": "2026-12-02T15:05:00Z",
  "failedAt": null,
  "returnedAt": "2026-12-02T15:14:45Z",
  "charges": {
    "amount": 12000000,
    "charged": 387060,
    "net": 11612940,
    "currency": "COP",
    "creditedAt": "2026-12-02T15:05:00Z",
    "releaseDelaySeconds": 86400,
    "items": [
      {
        "number": 1,
        "concept": "fee",
        "tax": null,
        "name": null,
        "base": 12000000,
        "rate": 1200,
        "fixedAmount": 30000,
        "minimumAmount": null,
        "maximumAmount": null,
        "calculatedAmount": 174000,
        "amount": 174000,
        "versionId": "019ae000-0000-7000-8000-000000000061",
        "ruleId": null
      },
      {
        "number": 2,
        "concept": "vat",
        "tax": null,
        "name": null,
        "base": 174000,
        "rate": 19000,
        "fixedAmount": null,
        "minimumAmount": null,
        "maximumAmount": null,
        "calculatedAmount": 33060,
        "amount": 33060,
        "versionId": "019ae000-0000-7000-8000-000000000058",
        "ruleId": null
      },
      {
        "number": 3,
        "concept": "withholding",
        "tax": "income",
        "name": "Income tax withholding (example rate)",
        "base": 12000000,
        "rate": 1500,
        "fixedAmount": null,
        "minimumAmount": null,
        "maximumAmount": null,
        "calculatedAmount": 180000,
        "amount": 180000,
        "versionId": "019ae000-0000-7000-8000-000000000059",
        "ruleId": "019ae000-0000-7000-8000-000000000060"
      }
    ],
    "undoneAt": "2026-12-02T15:14:45Z",
    "undoneBy": "019ae000-0000-7000-8000-000000000068"
  },
  "availableAt": "2026-12-03T15:00:01Z",
  "releaseHoldId": "019ae000-0000-7000-8000-000000000069",
  "latestReturn": {
    "id": "019ae000-0000-7000-8000-000000000068",
    "status": "completed",
    "reason": "requested_by_holder",
    "amount": 12000000,
    "currency": "COP",
    "requestedAt": "2026-12-02T15:14:45Z",
    "requestedBy": "019ae000-0000-7000-8000-000000000003",
    "requestedByKind": "token",
    "resolvedAt": "2026-12-02T15:14:45Z",
    "rejectionReason": null,
    "holdId": "019ae000-0000-7000-8000-000000000070",
    "entryId": "019ae000-0000-7000-8000-000000000071",
    "chargesAmount": 387060,
    "chargesEntryId": "019ae000-0000-7000-8000-000000000072"
  },
  "refundedAmount": 0,
  "refundPendingAmount": 0
}
```
