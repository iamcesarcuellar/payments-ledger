# Payouts

[Español](../../es/api/reference/payouts.md)

Payouts to bank accounts, their destinations and the batches they travel in.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/payouts`](#get-apiv1payouts) | Lists the organization's payouts |
| [`POST /api/v1/payouts`](#post-apiv1payouts) | Requests a payout from a wallet to a bank account |
| [`GET /api/v1/payouts/banks`](#get-apiv1payoutsbanks) | Lists the banks the simulated bank pays to |
| [`GET /api/v1/payouts/batches`](#get-apiv1payoutsbatches) | Lists the organization's payout batches |
| [`POST /api/v1/payouts/batches`](#post-apiv1payoutsbatches) | Cuts the requested payouts into batches now, before the scheduled cutoff |
| [`GET /api/v1/payouts/batches/{batchId}`](#get-apiv1payoutsbatchesbatchid) | Reads a payout batch with its payouts |
| [`GET /api/v1/payouts/batches/{batchId}/file`](#get-apiv1payoutsbatchesbatchidfile) | Downloads a payout batch's file |
| [`GET /api/v1/payouts/{payoutId}`](#get-apiv1payoutspayoutid) | Reads a payout with its timeline |
| [`POST /api/v1/payouts/{payoutId}/cancel`](#post-apiv1payoutspayoutidcancel) | Cancels a payout before a batch takes it |
| [`GET /api/v1/wallets/{walletId}/payout-destinations`](#get-apiv1walletswalletidpayout-destinations) | Lists a wallet's payout destinations |
| [`POST /api/v1/wallets/{walletId}/payout-destinations`](#post-apiv1walletswalletidpayout-destinations) | Adds a payout destination to a wallet |
| [`POST /api/v1/wallets/{walletId}/payout-destinations/{destinationId}/deactivate`](#post-apiv1walletswalletidpayout-destinationsdestinationiddeactivate) | Deactivates a payout destination |

## `GET /api/v1/payouts`

**Lists the organization's payouts**

Reads the organization's payouts, each with its wallet, its destination, its batch and its steps. A payout in a list carries no answers of the simulated bank: read it on its own for `bankAnswers` and `waitingReturn`.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `payouts.view`; a session or an API token | not read | by cursor |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `status` | query | string | Only the payouts in this status. `requested`: waiting for a batch; `cancelled`: cancelled before any batch; `batched`: in a batch whose file the simulated bank has not acknowledged; `sent`: in a batch whose file the simulated bank acknowledged; `paid`: paid by the simulated bank; `rejected`: rejected by the simulated bank; `returned`: returned by the simulated bank after it paid it. |
| `walletId` | query | string (uuid) | Only the payouts from this wallet; a wallet the organization does not have matches none. |
| `batchId` | query | string (uuid) | Only the payouts in this batch; a batch the organization does not have matches none. |
| `from` | query | string (date-time) | The start of the period, included, on `requestedAt`: an ISO 8601 instant, as in 2026-03-01T05:00:00Z. |
| `to` | query | string (date-time) | The end of the period, excluded, on `requestedAt`: an ISO 8601 instant, after `from` when both are given. |
| `cursor` | query | string | The `nextCursor` of the previous page; left out for the first page. |
| `limit` | query | integer (int32) | The page size, from 1 to 200; 50 when left out. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The page's payouts, newest first. |
| `items[].amount` | integer (int64) | The payout's amount, in the minor unit of its currency. |
| `items[].bankAnswers` | object[] | What the simulated bank's files said of the payout, oldest first. Only a payout read on its own, by `GET /api/v1/payouts/{payoutId}` or its cancellation, carries them; elsewhere the list is empty. |
| `items[].bankAnswers[].answer` | string | What the simulated bank said. `paid`: it paid the payout; `rejected`: it rejected it; `returned`: it returned it after paying it. |
| `items[].bankAnswers[].outcome` | string | What the answer did. `applied`: it moved the payout a step; `repeated`: the payout had that answer already, and nothing changed; `contradictory`: it contradicts how the payout ended, and nothing changed; `waiting`: a return of a payout the ledger has not seen paid yet; the ledger applies it once the payment is recorded, and this answer keeps reading `waiting`. |
| `items[].bankAnswers[].reason` | string | The simulated bank's reason for a rejection or a return; null for `paid`. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank identifier; `MS03`: reason not specified, which the ledger also keeps for any other code or none. |
| `items[].bankAnswers[].recordedAt` | string (date-time) | When the ledger recorded the answer. |
| `items[].batchId` | string (uuid) | The identifier of the payout's batch; null until a cut takes the payout, and on a cancelled one. |
| `items[].batchNumber` | integer (int32) | The number of the payout's batch in the organization; null until a cut takes the payout, and on a cancelled one. |
| `items[].batchPosition` | integer (int32) | The payout's place in its batch's file, from 1; null until a cut takes the payout, and on a cancelled one. |
| `items[].creditedTo` | string | Where the amount went back, on a cancelled, rejected or returned payout; null otherwise. `wallet`: to the payout's wallet; `payouts_to_return`: to payouts to return (2700), because the wallet was closed. |
| `items[].currency` | string | The currency, by its ISO 4217 code: always COP. |
| `items[].destination` | object | The bank account the payout goes to, as it is now. |
| `items[].destination.accountNumber` | string | The account's number, masked: four asterisks and its last characters (at most four, and never more than half). Only the batch's file carries it whole. |
| `items[].destination.accountType` | string | The kind of bank account. `savings`: a savings account; `checking`: a checking account. |
| `items[].destination.bankCode` | string | The code of the destination's bank: four digits. |
| `items[].destination.bankName` | string | The bank's name, as the simulated bank's directory gave it when the destination was added; null when the directory did not list `bankCode`, and the simulated bank then rejects payouts to it with `RC01`. |
| `items[].destination.createdAt` | string (date-time) | When the destination was created. |
| `items[].destination.createdBy` | string (uuid) | Who added the destination: a member's identifier or an API token's. |
| `items[].destination.createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `items[].destination.deactivatedAt` | string (date-time) | When the destination was deactivated; null while it is active. |
| `items[].destination.deactivatedBy` | string (uuid) | Who deactivated the destination: a member's identifier or an API token's; null while it is active. |
| `items[].destination.deactivatedByKind` | string | The kind of actor `deactivatedBy` is; null while the destination is active. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `items[].destination.holder` | object | The account's holder: the wallet's holder when the destination was added. |
| `items[].destination.holder.documentNumber` | string | The document's number, masked: four asterisks and its last characters (at most four, and never more than half). |
| `items[].destination.holder.documentType` | string | The kind of document. `cc`: citizenship card; `ce`: foreigner's identity card; `nit`: tax identification number, with its check digit; `pp`: passport. |
| `items[].destination.holder.name` | string | The holder's name, as the wallet had it when the destination was added. |
| `items[].destination.id` | string (uuid) | The destination's identifier. |
| `items[].destination.status` | string | Where the destination stands. `active`: it takes payouts; `inactive`: deactivated, it takes no new payouts. |
| `items[].destination.walletId` | string (uuid) | The identifier of the destination's wallet. |
| `items[].id` | string (uuid) | The payout's identifier. |
| `items[].reason` | string | The simulated bank's reason, on a rejected or returned payout; null otherwise. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank identifier; `MS03`: reason not specified, which the ledger also keeps for any other code or none. |
| `items[].requestedAt` | string (date-time) | When the payout was requested. |
| `items[].requestedBy` | string (uuid) | Who requested the payout: a member's identifier or an API token's. |
| `items[].requestedByKind` | string | The kind of actor `requestedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `items[].status` | string | Where the payout stands. `requested`: waiting for a batch, its amount already out of the wallet; `cancelled`: cancelled before any batch, its amount given back; `batched`: in a batch whose file the simulated bank has not acknowledged yet; `sent`: in a batch the simulated bank acknowledged, waiting for its answer; `paid`: paid by the simulated bank; `rejected`: rejected by the simulated bank, its amount given back; `returned`: returned by the simulated bank after it paid it, its amount given back. |
| `items[].steps` | object[] | The payout's steps, oldest first: `requested`, then `cancelled`, or `batched` and `sent`, then `paid` or `rejected`, and `returned` after `paid`. |
| `items[].steps[].at` | string (date-time) | When the step happened. |
| `items[].steps[].batchId` | string (uuid) | The identifier of the payout's batch, on `batched` and `sent`; null otherwise. |
| `items[].steps[].batchNumber` | integer (int32) | The number of the payout's batch in the organization, on `batched` and `sent`; null otherwise. |
| `items[].steps[].by` | string (uuid) | Who took the step: on `requested` and `cancelled`, whoever requested or cancelled the payout; on `paid`, `rejected` and `returned`, the nil UUID for the system; null on `batched` and `sent`. |
| `items[].steps[].byKind` | string | The kind of actor `by` is; null when `by` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself, for what the simulated bank answered. |
| `items[].steps[].creditedTo` | string | Where the amount went back, on `cancelled`, `rejected` and `returned`; null on the other steps. `wallet`: to the payout's wallet; `payouts_to_return`: to payouts to return (2700), because the wallet was closed. |
| `items[].steps[].entryId` | string (uuid) | The identifier of the entry the step recorded; null on `batched` and `sent`, which move no money. |
| `items[].steps[].reason` | string | The simulated bank's reason, on `rejected` and `returned`; null on the other steps. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank identifier; `MS03`: reason not specified, which the ledger also keeps for any other code or none. |
| `items[].steps[].step` | string | The step. `requested`: the payout was requested and its amount left the wallet; `cancelled`: it was cancelled before any batch, and its amount went back; `batched`: a cut put it in a batch; `sent`: the simulated bank acknowledged the batch's file; `paid`: the simulated bank paid it; `rejected`: the simulated bank rejected it, and its amount went back; `returned`: the simulated bank returned it after paying it, and its amount went back. |
| `items[].waitingReturn` | object | A return of the simulated bank that waits for the payout's payment to be recorded, because the bank's report of the payment has not arrived; null when none waits. Only a payout read on its own carries it. |
| `items[].waitingReturn.reason` | string | The simulated bank's reason for the return. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank identifier; `MS03`: reason not specified, which the ledger also keeps for any other code or none. |
| `items[].waitingReturn.receivedAt` | string (date-time) | When the ledger set the return aside to wait for the payment. |
| `items[].wallet` | object | The wallet the payout's amount left, as it is now. |
| `items[].wallet.accountCode` | string | The code of the wallet's account in the chart of accounts. |
| `items[].wallet.accountId` | string (uuid) | The identifier of the wallet's account in the ledger. |
| `items[].wallet.holderName` | string | The name of the wallet's holder. |
| `items[].wallet.id` | string (uuid) | The wallet's identifier. |
| `nextCursor` | string | The cursor of the next page, passed back as `cursor`; null on the last page. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payouts?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000073",
      "status": "cancelled",
      "amount": 3000000,
      "currency": "COP",
      "wallet": {
        "id": "019ae000-0000-7000-8000-000000000043",
        "holderName": "Café Demo Manila",
        "accountId": "019ae000-0000-7000-8000-000000000034",
        "accountCode": "2200.0000002"
      },
      "destination": {
        "id": "019ae000-0000-7000-8000-000000000074",
        "walletId": "019ae000-0000-7000-8000-000000000043",
        "bankCode": "9001",
        "bankName": "Banco Simulado Uno",
        "accountType": "savings",
        "accountNumber": "****4242",
        "holder": {
          "name": "Café Demo Manila",
          "documentType": "nit",
          "documentNumber": "****33-2"
        },
        "status": "active",
        "createdAt": "2026-12-02T15:15:50Z",
        "createdBy": "019ae000-0000-7000-8000-000000000003",
        "createdByKind": "token",
        "deactivatedAt": null,
        "deactivatedBy": null,
        "deactivatedByKind": null
      },
      "reason": null,
      "creditedTo": "wallet",
      "requestedAt": "2026-12-02T15:15:55Z",
      "requestedBy": "019ae000-0000-7000-8000-000000000003",
      "requestedByKind": "token",
      "batchId": null,
      "batchNumber": null,
      "batchPosition": null,
      "steps": [
        {
          "step": "requested",
          "at": "2026-12-02T15:15:55Z",
          "entryId": "019ae000-0000-7000-8000-000000000075",
          "reason": null,
          "creditedTo": null,
          "by": "019ae000-0000-7000-8000-000000000003",
          "byKind": "token",
          "batchId": null,
          "batchNumber": null
        },
        {
          "step": "cancelled",
          "at": "2026-12-02T15:16:00Z",
          "entryId": "019ae000-0000-7000-8000-000000000076",
          "reason": null,
          "creditedTo": "wallet",
          "by": "019ae000-0000-7000-8000-000000000003",
          "byKind": "token",
          "batchId": null,
          "batchNumber": null
        }
      ],
      "bankAnswers": [],
      "waitingReturn": null
    },
    {
      "id": "019ae000-0000-7000-8000-000000000077",
      "status": "paid",
      "amount": 25000000,
      "currency": "COP",
      "wallet": {
        "id": "019ae000-0000-7000-8000-000000000043",
        "holderName": "Café Demo Manila",
        "accountId": "019ae000-0000-7000-8000-000000000034",
        "accountCode": "2200.0000002"
      },
      "destination": {
        "id": "019ae000-0000-7000-8000-000000000074",
        "walletId": "019ae000-0000-7000-8000-000000000043",
        "bankCode": "9001",
        "bankName": "Banco Simulado Uno",
        "accountType": "savings",
        "accountNumber": "****4242",
        "holder": {
          "name": "Café Demo Manila",
          "documentType": "nit",
          "documentNumber": "****33-2"
        },
        "status": "active",
        "createdAt": "2026-12-02T15:15:50Z",
        "createdBy": "019ae000-0000-7000-8000-000000000003",
        "createdByKind": "token",
        "deactivatedAt": null,
        "deactivatedBy": null,
        "deactivatedByKind": null
      },
      "reason": null,
      "creditedTo": null,
      "requestedAt": "2026-12-02T15:15:55Z",
      "requestedBy": "019ae000-0000-7000-8000-000000000003",
      "requestedByKind": "token",
      "batchId": "019ae000-0000-7000-8000-000000000078",
      "batchNumber": 2,
      "batchPosition": 2,
      "steps": [
        {
          "step": "requested",
          "at": "2026-12-02T15:15:55Z",
          "entryId": "019ae000-0000-7000-8000-000000000079",
          "reason": null,
          "creditedTo": null,
          "by": "019ae000-0000-7000-8000-000000000003",
          "byKind": "token",
          "batchId": null,
          "batchNumber": null
        },
        {
          "step": "batched",
          "at": "2026-12-02T15:16:10Z",
          "entryId": null,
          "reason": null,
          "creditedTo": null,
          "by": null,
          "byKind": null,
          "batchId": "019ae000-0000-7000-8000-000000000078",
          "batchNumber": 2
        },
        {
          "step": "sent",
          "at": "2026-12-02T15:16:10Z",
          "entryId": null,
          "reason": null,
          "creditedTo": null,
          "by": null,
          "byKind": null,
          "batchId": "019ae000-0000-7000-8000-000000000078",
          "batchNumber": 2
        }
      ],
      "bankAnswers": [],
      "waitingReturn": null
    }
  ],
  "nextCursor": "EXAMPLE-cursor-5"
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/payouts.json) has them whole.

## `POST /api/v1/payouts`

**Requests a payout from a wallet to a bank account**

Takes the amount out of an active wallet in COP at once, to pay it to one of the wallet's active destinations. One entry of kind `payout_request` moves it from the wallet to payouts in transit (2300), so the wallet must have it available: what a hold sets apart, the release schedule's included, does not count. The payout then waits for a batch and for the simulated bank's answer; no fee is charged. Answers 201 with the requested payout.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `payouts.request`; a session or an API token | required | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string, required | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. Required: a request without it is answered 400 idempotency-key-required. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `amount` | integer (int64), required | The amount to pay out, in the minor unit of its currency: from 100,000 to 5,000,000,000 (COP 1,000 to COP 50,000,000) unless configured otherwise. |
| `destinationId` | string (uuid), required | The identifier of the destination to pay to: an active destination of the same wallet. |
| `walletId` | string (uuid), required | The identifier of the wallet the payout takes its amount from: an active wallet in COP. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `amount` | integer (int64) | The payout's amount, in the minor unit of its currency. |
| `bankAnswers` | object[] | What the simulated bank's files said of the payout, oldest first. Only a payout read on its own, by `GET /api/v1/payouts/{payoutId}` or its cancellation, carries them; elsewhere the list is empty. |
| `bankAnswers[].answer` | string | What the simulated bank said. `paid`: it paid the payout; `rejected`: it rejected it; `returned`: it returned it after paying it. |
| `bankAnswers[].outcome` | string | What the answer did. `applied`: it moved the payout a step; `repeated`: the payout had that answer already, and nothing changed; `contradictory`: it contradicts how the payout ended, and nothing changed; `waiting`: a return of a payout the ledger has not seen paid yet; the ledger applies it once the payment is recorded, and this answer keeps reading `waiting`. |
| `bankAnswers[].reason` | string | The simulated bank's reason for a rejection or a return; null for `paid`. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank identifier; `MS03`: reason not specified, which the ledger also keeps for any other code or none. |
| `bankAnswers[].recordedAt` | string (date-time) | When the ledger recorded the answer. |
| `batchId` | string (uuid) | The identifier of the payout's batch; null until a cut takes the payout, and on a cancelled one. |
| `batchNumber` | integer (int32) | The number of the payout's batch in the organization; null until a cut takes the payout, and on a cancelled one. |
| `batchPosition` | integer (int32) | The payout's place in its batch's file, from 1; null until a cut takes the payout, and on a cancelled one. |
| `creditedTo` | string | Where the amount went back, on a cancelled, rejected or returned payout; null otherwise. `wallet`: to the payout's wallet; `payouts_to_return`: to payouts to return (2700), because the wallet was closed. |
| `currency` | string | The currency, by its ISO 4217 code: always COP. |
| `destination` | object | The bank account the payout goes to, as it is now. |
| `destination.accountNumber` | string | The account's number, masked: four asterisks and its last characters (at most four, and never more than half). Only the batch's file carries it whole. |
| `destination.accountType` | string | The kind of bank account. `savings`: a savings account; `checking`: a checking account. |
| `destination.bankCode` | string | The code of the destination's bank: four digits. |
| `destination.bankName` | string | The bank's name, as the simulated bank's directory gave it when the destination was added; null when the directory did not list `bankCode`, and the simulated bank then rejects payouts to it with `RC01`. |
| `destination.createdAt` | string (date-time) | When the destination was created. |
| `destination.createdBy` | string (uuid) | Who added the destination: a member's identifier or an API token's. |
| `destination.createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `destination.deactivatedAt` | string (date-time) | When the destination was deactivated; null while it is active. |
| `destination.deactivatedBy` | string (uuid) | Who deactivated the destination: a member's identifier or an API token's; null while it is active. |
| `destination.deactivatedByKind` | string | The kind of actor `deactivatedBy` is; null while the destination is active. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `destination.holder` | object | The account's holder: the wallet's holder when the destination was added. |
| `destination.holder.documentNumber` | string | The document's number, masked: four asterisks and its last characters (at most four, and never more than half). |
| `destination.holder.documentType` | string | The kind of document. `cc`: citizenship card; `ce`: foreigner's identity card; `nit`: tax identification number, with its check digit; `pp`: passport. |
| `destination.holder.name` | string | The holder's name, as the wallet had it when the destination was added. |
| `destination.id` | string (uuid) | The destination's identifier. |
| `destination.status` | string | Where the destination stands. `active`: it takes payouts; `inactive`: deactivated, it takes no new payouts. |
| `destination.walletId` | string (uuid) | The identifier of the destination's wallet. |
| `id` | string (uuid) | The payout's identifier. |
| `reason` | string | The simulated bank's reason, on a rejected or returned payout; null otherwise. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank identifier; `MS03`: reason not specified, which the ledger also keeps for any other code or none. |
| `requestedAt` | string (date-time) | When the payout was requested. |
| `requestedBy` | string (uuid) | Who requested the payout: a member's identifier or an API token's. |
| `requestedByKind` | string | The kind of actor `requestedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `status` | string | Where the payout stands. `requested`: waiting for a batch, its amount already out of the wallet; `cancelled`: cancelled before any batch, its amount given back; `batched`: in a batch whose file the simulated bank has not acknowledged yet; `sent`: in a batch the simulated bank acknowledged, waiting for its answer; `paid`: paid by the simulated bank; `rejected`: rejected by the simulated bank, its amount given back; `returned`: returned by the simulated bank after it paid it, its amount given back. |
| `steps` | object[] | The payout's steps, oldest first: `requested`, then `cancelled`, or `batched` and `sent`, then `paid` or `rejected`, and `returned` after `paid`. |
| `steps[].at` | string (date-time) | When the step happened. |
| `steps[].batchId` | string (uuid) | The identifier of the payout's batch, on `batched` and `sent`; null otherwise. |
| `steps[].batchNumber` | integer (int32) | The number of the payout's batch in the organization, on `batched` and `sent`; null otherwise. |
| `steps[].by` | string (uuid) | Who took the step: on `requested` and `cancelled`, whoever requested or cancelled the payout; on `paid`, `rejected` and `returned`, the nil UUID for the system; null on `batched` and `sent`. |
| `steps[].byKind` | string | The kind of actor `by` is; null when `by` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself, for what the simulated bank answered. |
| `steps[].creditedTo` | string | Where the amount went back, on `cancelled`, `rejected` and `returned`; null on the other steps. `wallet`: to the payout's wallet; `payouts_to_return`: to payouts to return (2700), because the wallet was closed. |
| `steps[].entryId` | string (uuid) | The identifier of the entry the step recorded; null on `batched` and `sent`, which move no money. |
| `steps[].reason` | string | The simulated bank's reason, on `rejected` and `returned`; null on the other steps. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank identifier; `MS03`: reason not specified, which the ledger also keeps for any other code or none. |
| `steps[].step` | string | The step. `requested`: the payout was requested and its amount left the wallet; `cancelled`: it was cancelled before any batch, and its amount went back; `batched`: a cut put it in a batch; `sent`: the simulated bank acknowledged the batch's file; `paid`: the simulated bank paid it; `rejected`: the simulated bank rejected it, and its amount went back; `returned`: the simulated bank returned it after paying it, and its amount went back. |
| `waitingReturn` | object | A return of the simulated bank that waits for the payout's payment to be recorded, because the bank's report of the payment has not arrived; null when none waits. Only a payout read on its own carries it. |
| `waitingReturn.reason` | string | The simulated bank's reason for the return. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank identifier; `MS03`: reason not specified, which the ledger also keeps for any other code or none. |
| `waitingReturn.receivedAt` | string (date-time) | When the ledger set the return aside to wait for the payment. |
| `wallet` | object | The wallet the payout's amount left, as it is now. |
| `wallet.accountCode` | string | The code of the wallet's account in the chart of accounts. |
| `wallet.accountId` | string (uuid) | The identifier of the wallet's account in the ledger. |
| `wallet.holderName` | string | The name of the wallet's holder. |
| `wallet.id` | string (uuid) | The wallet's identifier. |

**Errors**

Of its own: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`payout-destination-not-found`](../problems.md#payout-destination-not-found) (404), [`payout-amount-out-of-range`](../problems.md#payout-amount-out-of-range) (422), [`wallet-takes-no-payouts`](../problems.md#wallet-takes-no-payouts) (422), [`payout-destination-inactive`](../problems.md#payout-destination-inactive) (422), [`account-closed`](../problems.md#account-closed) (422), [`insufficient-funds`](../problems.md#insufficient-funds) (422), [`amount-out-of-range`](../problems.md#amount-out-of-range) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Body, JSON, Credential, Write, Permission, Organization, Key required.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-payout-0001' -H 'Content-Type: application/json' "$API/payouts" \
  --data-binary @- <<'JSON'
{
  "walletId": "019ae000-0000-7000-8000-000000000043",
  "destinationId": "019ae000-0000-7000-8000-000000000074",
  "amount": 25000000
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000077",
  "status": "requested",
  "amount": 25000000,
  "currency": "COP",
  "wallet": {
    "id": "019ae000-0000-7000-8000-000000000043",
    "holderName": "Café Demo Manila",
    "accountId": "019ae000-0000-7000-8000-000000000034",
    "accountCode": "2200.0000002"
  },
  "destination": {
    "id": "019ae000-0000-7000-8000-000000000074",
    "walletId": "019ae000-0000-7000-8000-000000000043",
    "bankCode": "9001",
    "bankName": "Banco Simulado Uno",
    "accountType": "savings",
    "accountNumber": "****4242",
    "holder": {
      "name": "Café Demo Manila",
      "documentType": "nit",
      "documentNumber": "****33-2"
    },
    "status": "active",
    "createdAt": "2026-12-02T15:15:50Z",
    "createdBy": "019ae000-0000-7000-8000-000000000003",
    "createdByKind": "token",
    "deactivatedAt": null,
    "deactivatedBy": null,
    "deactivatedByKind": null
  },
  "reason": null,
  "creditedTo": null,
  "requestedAt": "2026-12-02T15:15:55Z",
  "requestedBy": "019ae000-0000-7000-8000-000000000003",
  "requestedByKind": "token",
  "batchId": null,
  "batchNumber": null,
  "batchPosition": null,
  "steps": [
    {
      "step": "requested",
      "at": "2026-12-02T15:15:55Z",
      "entryId": "019ae000-0000-7000-8000-000000000079",
      "reason": null,
      "creditedTo": null,
      "by": "019ae000-0000-7000-8000-000000000003",
      "byKind": "token",
      "batchId": null,
      "batchNumber": null
    }
  ],
  "bankAnswers": [],
  "waitingReturn": null
}
```

## `GET /api/v1/payouts/banks`

**Lists the banks the simulated bank pays to**

Reads the simulated bank's directory of banks: the codes a destination's bank may have, each with its name. An organization that is not yet a participant of the simulated instant-payment rail is enrolled first: the simulated bank knows an organization by its participant.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `payouts.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The banks the simulated bank pays to, by code. |
| `items[].code` | string | The bank's code: four digits. |
| `items[].name` | string | The bank's name in the simulated bank's directory. |

**Errors**

Of its own: [`rail-unavailable`](../problems.md#rail-unavailable) (503), [`bank-unavailable`](../problems.md#bank-unavailable) (503); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payouts/banks"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "code": "9001",
      "name": "Banco Simulado Uno"
    },
    {
      "code": "9002",
      "name": "Banco Simulado Dos"
    },
    {
      "code": "9003",
      "name": "Cooperativa Simulada Tres"
    }
  ]
}
```

## `GET /api/v1/payouts/batches`

**Lists the organization's payout batches**

Reads the organization's payout batches, each with its count, its control sum, its file's details and how its sending to the simulated bank stands.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `payouts.view`; a session or an API token | not read | by cursor |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `status` | query | string | Only the batches in this status. `closed`: cut, its file not yet acknowledged by the simulated bank; `sent`: the simulated bank acknowledged its file; `answered`: every payout in it has the simulated bank's answer. |
| `cursor` | query | string | The `nextCursor` of the previous page; left out for the first page. |
| `limit` | query | integer (int32) | The page size, from 1 to 200; 50 when left out. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The page's batches, newest first. |
| `items[].answeredAt` | string (date-time) | When every payout of the batch had the simulated bank's answer; null until then. |
| `items[].bankFileId` | string | The identifier the simulated bank gave the file when it acknowledged it; null while the batch is `closed`. |
| `items[].closedAt` | string (date-time) | When the batch was cut. |
| `items[].closedBy` | string (uuid) | Who cut the batch: for a manual cut, a member's identifier or an API token's; for a scheduled one, the nil UUID for the system. |
| `items[].closedByKind` | string | The kind of actor `closedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself, at the scheduled cutoff. |
| `items[].controlSum` | integer (int64) | What the batch's payouts add up to, in the minor unit of its currency. |
| `items[].currency` | string | The currency, by its ISO 4217 code: always COP. |
| `items[].cutoff` | string | How the batch was cut. `scheduled`: by the ledger at the scheduled cutoff, Monday to Friday at 15:00 in the America/Bogota time zone unless configured otherwise; `manual`: through `POST /api/v1/payouts/batches`. |
| `items[].file` | object | The batch's file, built once when the batch was cut; it never changes. |
| `items[].file.messageId` | string | The message's identifier in the file: the batch's identifier without hyphens. |
| `items[].file.name` | string | The file's name: `payouts-`, the batch's number padded with zeros to six digits, a hyphen, the day of the cut in the America/Bogota time zone as YYYYMMDD, and `.xml`. |
| `items[].file.sha256` | string | The file's SHA-256, in lowercase hexadecimal. |
| `items[].file.size` | integer (int32) | The file's size, in bytes. |
| `items[].file.type` | string | The file's message type: always `pain.001.001.09`. |
| `items[].id` | string (uuid) | The batch's identifier. |
| `items[].lastAttemptAt` | string (date-time) | When the ledger last tried to send the file; null before the first attempt. |
| `items[].lastError` | string | Why the latest attempt to send the file failed; null unless it did. It starts with `refused` (the simulated bank refused the file), `no_answer` (no usable answer came) or `failed` (the ledger could not send it), then a colon and a detail; at most 300 characters. |
| `items[].number` | integer (int32) | The batch's number in the organization: 1 for its first batch, and one more for each batch after it. |
| `items[].payoutCount` | integer (int32) | How many payouts the batch holds: from 1 to the batch size, 500 unless configured otherwise. |
| `items[].sendAttempts` | integer (int32) | How many times the ledger has tried to send the file, the attempt the simulated bank acknowledged included. |
| `items[].sentAt` | string (date-time) | When the simulated bank acknowledged the batch's file; null while it is `closed`. |
| `items[].status` | string | Where the batch stands. `closed`: cut, its file built and not yet acknowledged by the simulated bank; `sent`: the simulated bank acknowledged its file; `answered`: every payout in it has the simulated bank's answer. |
| `items[].statusQueries` | integer (int32) | How many times the ledger has asked the simulated bank how the batch stands. It asks about a `sent` batch from 1 minute after sending it, and no more often than once every 30 seconds, unless configured otherwise. |
| `nextCursor` | string | The cursor of the next page, passed back as `cursor`; null on the last page. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payouts/batches?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000078",
      "number": 2,
      "status": "answered",
      "cutoff": "manual",
      "closedAt": "2026-12-02T15:16:10Z",
      "closedBy": "019ae000-0000-7000-8000-000000000003",
      "closedByKind": "token",
      "payoutCount": 2,
      "controlSum": 37000000,
      "currency": "COP",
      "file": {
        "name": "payouts-000002-20261209.xml",
        "type": "pain.001.001.09",
        "messageId": "0001dddddddddddddddddddddddddddd",
        "sha256": "0001eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
        "size": 2017
      },
      "sentAt": "2026-12-02T15:16:10Z",
      "bankFileId": "019ae000-0000-7000-8000-000000000081",
      "sendAttempts": 1,
      "lastAttemptAt": "2026-12-02T15:16:10Z",
      "lastError": null,
      "statusQueries": 0,
      "answeredAt": "2026-12-02T15:16:10Z"
    },
    {
      "id": "019ae000-0000-7000-8000-000000000082",
      "number": 1,
      "status": "answered",
      "cutoff": "manual",
      "closedAt": "2026-12-02T15:05:00Z",
      "closedBy": "019ac7a0-0000-7000-8000-000000000101",
      "closedByKind": "person",
      "payoutCount": 3,
      "controlSum": 85000000,
      "currency": "COP",
      "file": {
        "name": "payouts-000001-20261209.xml",
        "type": "pain.001.001.09",
        "messageId": "0002dddddddddddddddddddddddddddd",
        "sha256": "0002eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
        "size": 2573
      },
      "sentAt": "2026-12-02T15:05:00Z",
      "bankFileId": "019ae000-0000-7000-8000-000000000083",
      "sendAttempts": 1,
      "lastAttemptAt": "2026-12-02T15:05:00Z",
      "lastError": null,
      "statusQueries": 0,
      "answeredAt": "2026-12-02T15:05:00Z"
    }
  ],
  "nextCursor": null
}
```

## `POST /api/v1/payouts/batches`

**Cuts the requested payouts into batches now, before the scheduled cutoff**

Puts the organization's requested payouts, as the cut finds them, in order of arrival, into one batch, or into several of at most 500 payouts each unless configured otherwise. Each batch takes the organization's next number and a file built once, a pain.001.001.09 message that the ledger sends to the simulated bank afterwards; a payout requested after the cut reads them waits for the next cut. An organization that is not yet a participant of the simulated instant-payment rail is enrolled first, even when no payout waits. Answers 201 with the batches made, or 200 with an empty list when it made none: no payout waited, or each one was cancelled or taken by another cut meanwhile.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `payout.batches.close`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200` or `201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The batches the cut made, by number; empty when no payout waited, or each one was cancelled or taken by another cut meanwhile. |
| `items[].answeredAt` | string (date-time) | When every payout of the batch had the simulated bank's answer; null until then. |
| `items[].bankFileId` | string | The identifier the simulated bank gave the file when it acknowledged it; null while the batch is `closed`. |
| `items[].closedAt` | string (date-time) | When the batch was cut. |
| `items[].closedBy` | string (uuid) | Who cut the batch: for a manual cut, a member's identifier or an API token's; for a scheduled one, the nil UUID for the system. |
| `items[].closedByKind` | string | The kind of actor `closedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself, at the scheduled cutoff. |
| `items[].controlSum` | integer (int64) | What the batch's payouts add up to, in the minor unit of its currency. |
| `items[].currency` | string | The currency, by its ISO 4217 code: always COP. |
| `items[].cutoff` | string | How the batch was cut. `scheduled`: by the ledger at the scheduled cutoff, Monday to Friday at 15:00 in the America/Bogota time zone unless configured otherwise; `manual`: through `POST /api/v1/payouts/batches`. |
| `items[].file` | object | The batch's file, built once when the batch was cut; it never changes. |
| `items[].file.messageId` | string | The message's identifier in the file: the batch's identifier without hyphens. |
| `items[].file.name` | string | The file's name: `payouts-`, the batch's number padded with zeros to six digits, a hyphen, the day of the cut in the America/Bogota time zone as YYYYMMDD, and `.xml`. |
| `items[].file.sha256` | string | The file's SHA-256, in lowercase hexadecimal. |
| `items[].file.size` | integer (int32) | The file's size, in bytes. |
| `items[].file.type` | string | The file's message type: always `pain.001.001.09`. |
| `items[].id` | string (uuid) | The batch's identifier. |
| `items[].lastAttemptAt` | string (date-time) | When the ledger last tried to send the file; null before the first attempt. |
| `items[].lastError` | string | Why the latest attempt to send the file failed; null unless it did. It starts with `refused` (the simulated bank refused the file), `no_answer` (no usable answer came) or `failed` (the ledger could not send it), then a colon and a detail; at most 300 characters. |
| `items[].number` | integer (int32) | The batch's number in the organization: 1 for its first batch, and one more for each batch after it. |
| `items[].payoutCount` | integer (int32) | How many payouts the batch holds: from 1 to the batch size, 500 unless configured otherwise. |
| `items[].sendAttempts` | integer (int32) | How many times the ledger has tried to send the file, the attempt the simulated bank acknowledged included. |
| `items[].sentAt` | string (date-time) | When the simulated bank acknowledged the batch's file; null while it is `closed`. |
| `items[].status` | string | Where the batch stands. `closed`: cut, its file built and not yet acknowledged by the simulated bank; `sent`: the simulated bank acknowledged its file; `answered`: every payout in it has the simulated bank's answer. |
| `items[].statusQueries` | integer (int32) | How many times the ledger has asked the simulated bank how the batch stands. It asks about a `sent` batch from 1 minute after sending it, and no more often than once every 30 seconds, unless configured otherwise. |

**Errors**

Of its own: [`rail-unavailable`](../problems.md#rail-unavailable) (503); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/payouts/batches"
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000078",
      "number": 2,
      "status": "closed",
      "cutoff": "manual",
      "closedAt": "2026-12-02T15:16:10Z",
      "closedBy": "019ae000-0000-7000-8000-000000000003",
      "closedByKind": "token",
      "payoutCount": 2,
      "controlSum": 37000000,
      "currency": "COP",
      "file": {
        "name": "payouts-000002-20261209.xml",
        "type": "pain.001.001.09",
        "messageId": "0001dddddddddddddddddddddddddddd",
        "sha256": "0001eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
        "size": 2017
      },
      "sentAt": null,
      "bankFileId": null,
      "sendAttempts": 0,
      "lastAttemptAt": null,
      "lastError": null,
      "statusQueries": 0,
      "answeredAt": null
    }
  ]
}
```

## `GET /api/v1/payouts/batches/{batchId}`

**Reads a payout batch with its payouts**

Reads one payout batch of the organization with its payouts, in the order of its file, and the files of the simulated bank that answered them. The payouts carry no answers of the simulated bank: read a payout on its own for them.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `payouts.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `batchId` | path | string (uuid), required | The batch's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `bankFiles` | object[] | The simulated bank's files that answered the batch's payouts, in the order the simulated bank published them; empty until the first answer is recorded. |
| `bankFiles[].appliedAt` | string (date-time) | When the ledger finished with the file; null while it is `received`. |
| `bankFiles[].bankFileId` | string | The identifier the simulated bank gave the file. |
| `bankFiles[].id` | string (uuid) | The file's identifier in the ledger. |
| `bankFiles[].messageId` | string | The message's identifier, as the simulated bank wrote it; two files with the same one are copies of one message. |
| `bankFiles[].receivedAt` | string (date-time) | When the ledger took the file from the simulated bank's outbox. |
| `bankFiles[].sequence` | integer (int64) | The file's place in the organization's outbox at the simulated bank, from 1. |
| `bankFiles[].sha256` | string | The file's SHA-256, in lowercase hexadecimal. |
| `bankFiles[].status` | string | What the ledger did with the file. `received`: kept, with some of its transactions not recorded yet; `applied`: every transaction of it recorded; `repeated`: a copy of a message the ledger had applied already, with no effect. |
| `bankFiles[].type` | string | The file's message type. `pain.002.001.10`: a status report, which pays or rejects a batch's payouts; `camt.054.001.08`: a notice of payouts returned after they were paid. |
| `batch` | object | The batch. |
| `batch.answeredAt` | string (date-time) | When every payout of the batch had the simulated bank's answer; null until then. |
| `batch.bankFileId` | string | The identifier the simulated bank gave the file when it acknowledged it; null while the batch is `closed`. |
| `batch.closedAt` | string (date-time) | When the batch was cut. |
| `batch.closedBy` | string (uuid) | Who cut the batch: for a manual cut, a member's identifier or an API token's; for a scheduled one, the nil UUID for the system. |
| `batch.closedByKind` | string | The kind of actor `closedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself, at the scheduled cutoff. |
| `batch.controlSum` | integer (int64) | What the batch's payouts add up to, in the minor unit of its currency. |
| `batch.currency` | string | The currency, by its ISO 4217 code: always COP. |
| `batch.cutoff` | string | How the batch was cut. `scheduled`: by the ledger at the scheduled cutoff, Monday to Friday at 15:00 in the America/Bogota time zone unless configured otherwise; `manual`: through `POST /api/v1/payouts/batches`. |
| `batch.file` | object | The batch's file, built once when the batch was cut; it never changes. |
| `batch.file.messageId` | string | The message's identifier in the file: the batch's identifier without hyphens. |
| `batch.file.name` | string | The file's name: `payouts-`, the batch's number padded with zeros to six digits, a hyphen, the day of the cut in the America/Bogota time zone as YYYYMMDD, and `.xml`. |
| `batch.file.sha256` | string | The file's SHA-256, in lowercase hexadecimal. |
| `batch.file.size` | integer (int32) | The file's size, in bytes. |
| `batch.file.type` | string | The file's message type: always `pain.001.001.09`. |
| `batch.id` | string (uuid) | The batch's identifier. |
| `batch.lastAttemptAt` | string (date-time) | When the ledger last tried to send the file; null before the first attempt. |
| `batch.lastError` | string | Why the latest attempt to send the file failed; null unless it did. It starts with `refused` (the simulated bank refused the file), `no_answer` (no usable answer came) or `failed` (the ledger could not send it), then a colon and a detail; at most 300 characters. |
| `batch.number` | integer (int32) | The batch's number in the organization: 1 for its first batch, and one more for each batch after it. |
| `batch.payoutCount` | integer (int32) | How many payouts the batch holds: from 1 to the batch size, 500 unless configured otherwise. |
| `batch.sendAttempts` | integer (int32) | How many times the ledger has tried to send the file, the attempt the simulated bank acknowledged included. |
| `batch.sentAt` | string (date-time) | When the simulated bank acknowledged the batch's file; null while it is `closed`. |
| `batch.status` | string | Where the batch stands. `closed`: cut, its file built and not yet acknowledged by the simulated bank; `sent`: the simulated bank acknowledged its file; `answered`: every payout in it has the simulated bank's answer. |
| `batch.statusQueries` | integer (int32) | How many times the ledger has asked the simulated bank how the batch stands. It asks about a `sent` batch from 1 minute after sending it, and no more often than once every 30 seconds, unless configured otherwise. |
| `payouts` | object[] | The batch's payouts, in the order of its file. They carry no answers of the simulated bank: read a payout on its own for them. |
| `payouts[].amount` | integer (int64) | The payout's amount, in the minor unit of its currency. |
| `payouts[].bankAnswers` | object[] | What the simulated bank's files said of the payout, oldest first. Only a payout read on its own, by `GET /api/v1/payouts/{payoutId}` or its cancellation, carries them; elsewhere the list is empty. |
| `payouts[].bankAnswers[].answer` | string | What the simulated bank said. `paid`: it paid the payout; `rejected`: it rejected it; `returned`: it returned it after paying it. |
| `payouts[].bankAnswers[].outcome` | string | What the answer did. `applied`: it moved the payout a step; `repeated`: the payout had that answer already, and nothing changed; `contradictory`: it contradicts how the payout ended, and nothing changed; `waiting`: a return of a payout the ledger has not seen paid yet; the ledger applies it once the payment is recorded, and this answer keeps reading `waiting`. |
| `payouts[].bankAnswers[].reason` | string | The simulated bank's reason for a rejection or a return; null for `paid`. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank identifier; `MS03`: reason not specified, which the ledger also keeps for any other code or none. |
| `payouts[].bankAnswers[].recordedAt` | string (date-time) | When the ledger recorded the answer. |
| `payouts[].batchId` | string (uuid) | The identifier of the payout's batch; null until a cut takes the payout, and on a cancelled one. |
| `payouts[].batchNumber` | integer (int32) | The number of the payout's batch in the organization; null until a cut takes the payout, and on a cancelled one. |
| `payouts[].batchPosition` | integer (int32) | The payout's place in its batch's file, from 1; null until a cut takes the payout, and on a cancelled one. |
| `payouts[].creditedTo` | string | Where the amount went back, on a cancelled, rejected or returned payout; null otherwise. `wallet`: to the payout's wallet; `payouts_to_return`: to payouts to return (2700), because the wallet was closed. |
| `payouts[].currency` | string | The currency, by its ISO 4217 code: always COP. |
| `payouts[].destination` | object | The bank account the payout goes to, as it is now. |
| `payouts[].destination.accountNumber` | string | The account's number, masked: four asterisks and its last characters (at most four, and never more than half). Only the batch's file carries it whole. |
| `payouts[].destination.accountType` | string | The kind of bank account. `savings`: a savings account; `checking`: a checking account. |
| `payouts[].destination.bankCode` | string | The code of the destination's bank: four digits. |
| `payouts[].destination.bankName` | string | The bank's name, as the simulated bank's directory gave it when the destination was added; null when the directory did not list `bankCode`, and the simulated bank then rejects payouts to it with `RC01`. |
| `payouts[].destination.createdAt` | string (date-time) | When the destination was created. |
| `payouts[].destination.createdBy` | string (uuid) | Who added the destination: a member's identifier or an API token's. |
| `payouts[].destination.createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `payouts[].destination.deactivatedAt` | string (date-time) | When the destination was deactivated; null while it is active. |
| `payouts[].destination.deactivatedBy` | string (uuid) | Who deactivated the destination: a member's identifier or an API token's; null while it is active. |
| `payouts[].destination.deactivatedByKind` | string | The kind of actor `deactivatedBy` is; null while the destination is active. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `payouts[].destination.holder` | object | The account's holder: the wallet's holder when the destination was added. |
| `payouts[].destination.holder.documentNumber` | string | The document's number, masked: four asterisks and its last characters (at most four, and never more than half). |
| `payouts[].destination.holder.documentType` | string | The kind of document. `cc`: citizenship card; `ce`: foreigner's identity card; `nit`: tax identification number, with its check digit; `pp`: passport. |
| `payouts[].destination.holder.name` | string | The holder's name, as the wallet had it when the destination was added. |
| `payouts[].destination.id` | string (uuid) | The destination's identifier. |
| `payouts[].destination.status` | string | Where the destination stands. `active`: it takes payouts; `inactive`: deactivated, it takes no new payouts. |
| `payouts[].destination.walletId` | string (uuid) | The identifier of the destination's wallet. |
| `payouts[].id` | string (uuid) | The payout's identifier. |
| `payouts[].reason` | string | The simulated bank's reason, on a rejected or returned payout; null otherwise. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank identifier; `MS03`: reason not specified, which the ledger also keeps for any other code or none. |
| `payouts[].requestedAt` | string (date-time) | When the payout was requested. |
| `payouts[].requestedBy` | string (uuid) | Who requested the payout: a member's identifier or an API token's. |
| `payouts[].requestedByKind` | string | The kind of actor `requestedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `payouts[].status` | string | Where the payout stands. `requested`: waiting for a batch, its amount already out of the wallet; `cancelled`: cancelled before any batch, its amount given back; `batched`: in a batch whose file the simulated bank has not acknowledged yet; `sent`: in a batch the simulated bank acknowledged, waiting for its answer; `paid`: paid by the simulated bank; `rejected`: rejected by the simulated bank, its amount given back; `returned`: returned by the simulated bank after it paid it, its amount given back. |
| `payouts[].steps` | object[] | The payout's steps, oldest first: `requested`, then `cancelled`, or `batched` and `sent`, then `paid` or `rejected`, and `returned` after `paid`. |
| `payouts[].steps[].at` | string (date-time) | When the step happened. |
| `payouts[].steps[].batchId` | string (uuid) | The identifier of the payout's batch, on `batched` and `sent`; null otherwise. |
| `payouts[].steps[].batchNumber` | integer (int32) | The number of the payout's batch in the organization, on `batched` and `sent`; null otherwise. |
| `payouts[].steps[].by` | string (uuid) | Who took the step: on `requested` and `cancelled`, whoever requested or cancelled the payout; on `paid`, `rejected` and `returned`, the nil UUID for the system; null on `batched` and `sent`. |
| `payouts[].steps[].byKind` | string | The kind of actor `by` is; null when `by` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself, for what the simulated bank answered. |
| `payouts[].steps[].creditedTo` | string | Where the amount went back, on `cancelled`, `rejected` and `returned`; null on the other steps. `wallet`: to the payout's wallet; `payouts_to_return`: to payouts to return (2700), because the wallet was closed. |
| `payouts[].steps[].entryId` | string (uuid) | The identifier of the entry the step recorded; null on `batched` and `sent`, which move no money. |
| `payouts[].steps[].reason` | string | The simulated bank's reason, on `rejected` and `returned`; null on the other steps. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank identifier; `MS03`: reason not specified, which the ledger also keeps for any other code or none. |
| `payouts[].steps[].step` | string | The step. `requested`: the payout was requested and its amount left the wallet; `cancelled`: it was cancelled before any batch, and its amount went back; `batched`: a cut put it in a batch; `sent`: the simulated bank acknowledged the batch's file; `paid`: the simulated bank paid it; `rejected`: the simulated bank rejected it, and its amount went back; `returned`: the simulated bank returned it after paying it, and its amount went back. |
| `payouts[].waitingReturn` | object | A return of the simulated bank that waits for the payout's payment to be recorded, because the bank's report of the payment has not arrived; null when none waits. Only a payout read on its own carries it. |
| `payouts[].waitingReturn.reason` | string | The simulated bank's reason for the return. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank identifier; `MS03`: reason not specified, which the ledger also keeps for any other code or none. |
| `payouts[].waitingReturn.receivedAt` | string (date-time) | When the ledger set the return aside to wait for the payment. |
| `payouts[].wallet` | object | The wallet the payout's amount left, as it is now. |
| `payouts[].wallet.accountCode` | string | The code of the wallet's account in the chart of accounts. |
| `payouts[].wallet.accountId` | string (uuid) | The identifier of the wallet's account in the ledger. |
| `payouts[].wallet.holderName` | string | The name of the wallet's holder. |
| `payouts[].wallet.id` | string (uuid) | The wallet's identifier. |

**Errors**

Of its own: [`payout-batch-not-found`](../problems.md#payout-batch-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payouts/batches/019ae000-0000-7000-8000-000000000078"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "batch": {
    "id": "019ae000-0000-7000-8000-000000000078",
    "number": 2,
    "status": "answered",
    "cutoff": "manual",
    "closedAt": "2026-12-02T15:16:10Z",
    "closedBy": "019ae000-0000-7000-8000-000000000003",
    "closedByKind": "token",
    "payoutCount": 2,
    "controlSum": 37000000,
    "currency": "COP",
    "file": {
      "name": "payouts-000002-20261209.xml",
      "type": "pain.001.001.09",
      "messageId": "0001dddddddddddddddddddddddddddd",
      "sha256": "0001eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "size": 2017
    },
    "sentAt": "2026-12-02T15:16:10Z",
    "bankFileId": "019ae000-0000-7000-8000-000000000081",
    "sendAttempts": 1,
    "lastAttemptAt": "2026-12-02T15:16:10Z",
    "lastError": null,
    "statusQueries": 0,
    "answeredAt": "2026-12-02T15:16:10Z"
  },
  "payouts": [
    {
      "id": "019ae000-0000-7000-8000-000000000084",
      "status": "paid",
      "amount": 12000000,
      "currency": "COP",
      "wallet": {
        "id": "019ae000-0000-7000-8000-000000000052",
        "holderName": "Flores Demo Santa Elena",
        "accountId": "019ae000-0000-7000-8000-000000000039",
        "accountCode": "2200.0000001"
      },
      "destination": {
        "id": "019ae000-0000-7000-8000-000000000085",
        "walletId": "019ae000-0000-7000-8000-000000000052",
        "bankCode": "9001",
        "bankName": "Banco Simulado Uno",
        "accountType": "savings",
        "accountNumber": "****0201",
        "holder": {
          "name": "Flores Demo Santa Elena",
          "documentType": "nit",
          "documentNumber": "****22-3"
        },
        "status": "active",
        "createdAt": "2026-12-02T15:05:00Z",
        "createdBy": "019ac7a0-0000-7000-8000-000000000101",
        "createdByKind": "person",
        "deactivatedAt": null,
        "deactivatedBy": null,
        "deactivatedByKind": null
      },
      "reason": null,
      "creditedTo": null,
      "requestedAt": "2026-12-02T15:05:00Z",
      "requestedBy": "019ac7a0-0000-7000-8000-000000000101",
      "requestedByKind": "person",
      "batchId": "019ae000-0000-7000-8000-000000000078",
      "batchNumber": 2,
      "batchPosition": 1,
      "steps": [
        {
          "step": "requested",
          "at": "2026-12-02T15:05:00Z",
          "entryId": "019ae000-0000-7000-8000-000000000086",
          "reason": null,
          "creditedTo": null,
          "by": "019ac7a0-0000-7000-8000-000000000101",
          "byKind": "person",
          "batchId": null,
          "batchNumber": null
        },
        {
          "step": "batched",
          "at": "2026-12-02T15:16:10Z",
          "entryId": null,
          "reason": null,
          "creditedTo": null,
          "by": null,
          "byKind": null,
          "batchId": "019ae000-0000-7000-8000-000000000078",
          "batchNumber": 2
        },
        {
          "step": "sent",
          "at": "2026-12-02T15:16:10Z",
          "entryId": null,
          "reason": null,
          "creditedTo": null,
          "by": null,
          "byKind": null,
          "batchId": "019ae000-0000-7000-8000-000000000078",
          "batchNumber": 2
        }
      ],
      "bankAnswers": [],
      "waitingReturn": null
    },
    {
      "id": "019ae000-0000-7000-8000-000000000077",
      "status": "paid",
      "amount": 25000000,
      "currency": "COP",
      "wallet": {
        "id": "019ae000-0000-7000-8000-000000000043",
        "holderName": "Café Demo Manila",
        "accountId": "019ae000-0000-7000-8000-000000000034",
        "accountCode": "2200.0000002"
      },
      "destination": {
        "id": "019ae000-0000-7000-8000-000000000074",
        "walletId": "019ae000-0000-7000-8000-000000000043",
        "bankCode": "9001",
        "bankName": "Banco Simulado Uno",
        "accountType": "savings",
        "accountNumber": "****4242",
        "holder": {
          "name": "Café Demo Manila",
          "documentType": "nit",
          "documentNumber": "****33-2"
        },
        "status": "active",
        "createdAt": "2026-12-02T15:15:50Z",
        "createdBy": "019ae000-0000-7000-8000-000000000003",
        "createdByKind": "token",
        "deactivatedAt": null,
        "deactivatedBy": null,
        "deactivatedByKind": null
      },
      "reason": null,
      "creditedTo": null,
      "requestedAt": "2026-12-02T15:15:55Z",
      "requestedBy": "019ae000-0000-7000-8000-000000000003",
      "requestedByKind": "token",
      "batchId": "019ae000-0000-7000-8000-000000000078",
      "batchNumber": 2,
      "batchPosition": 2,
      "steps": [
        {
          "step": "requested",
          "at": "2026-12-02T15:15:55Z",
          "entryId": "019ae000-0000-7000-8000-000000000079",
          "reason": null,
          "creditedTo": null,
          "by": "019ae000-0000-7000-8000-000000000003",
          "byKind": "token",
          "batchId": null,
          "batchNumber": null
        },
        {
          "step": "batched",
          "at": "2026-12-02T15:16:10Z",
          "entryId": null,
          "reason": null,
          "creditedTo": null,
          "by": null,
          "byKind": null,
          "batchId": "019ae000-0000-7000-8000-000000000078",
          "batchNumber": 2
        },
        {
          "step": "sent",
          "at": "2026-12-02T15:16:10Z",
          "entryId": null,
          "reason": null,
          "creditedTo": null,
          "by": null,
          "byKind": null,
          "batchId": "019ae000-0000-7000-8000-000000000078",
          "batchNumber": 2
        }
      ],
      "bankAnswers": [],
      "waitingReturn": null
    }
  ],
  "bankFiles": [
    {
      "id": "019ae000-0000-7000-8000-000000000088",
      "bankFileId": "019ae000-0000-7000-8000-000000000089",
      "sequence": 3,
      "type": "pain.002.001.10",
      "messageId": "0003dddddddddddddddddddddddddddd",
      "sha256": "0003eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "status": "applied",
      "receivedAt": "2026-12-02T15:16:10Z",
      "appliedAt": "2026-12-02T15:16:10Z"
    }
  ]
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/payouts.json) has them whole.

## `GET /api/v1/payouts/batches/{batchId}/file`

**Downloads a payout batch's file**

Answers the batch's file itself (application/xml), not JSON: the pain.001.001.09 message for the simulated bank, the same bytes every time, as an attachment saved under the file's `name`. The `Repr-Digest` header carries its SHA-256 in Base64. The file names each payout by its identifier without hyphens and carries its amount, the destination's bank code, account type and account number, and the holder's name and document, the numbers whole.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `payout.batches.close`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `batchId` | path | string (uuid), required | The batch's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/xml`)

No body.

**Errors**

Of its own: [`payout-batch-not-found`](../problems.md#payout-batch-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payouts/batches/019ae000-0000-7000-8000-000000000078/file"
```

```http
HTTP/1.1 200
Content-Type: application/xml

<?xml version="1.0" encoding="UTF-8"?><Document xmlns="urn:iso:std:iso:20022:tech:xsd:pain.001.001.09"><CstmrCdtTrfInitn><GrpHdr><MsgId>0001dddddddddddddddddddddddddddd</MsgId><CreDtTm>2026-12-02T15:16:10Z</CreDtTm><NbOfTxs>2</NbOfTxs><CtrlSum>370000.00</CtrlSum><InitgPty><Id><OrgId><Othr><Id>100002</Id><SchmeNm><Prtry>SIMULATED-BANK-CLIENT</Prtry></SchmeNm></Othr></OrgId></Id></InitgPty></GrpHdr><PmtInf><PmtInfId>BATCH-000002</PmtInfId><PmtMtd>TRF</PmtMtd><NbOfTxs>2</NbOfTxs><CtrlSum>370000.00</CtrlSum><ReqdExctnDt><Dt>2026-12-02</Dt></ReqdExctnDt><Dbtr><Id><OrgId><Othr><Id>100002</Id><SchmeNm><Prtry>SIMULATED-BANK-CLIENT</Prtry></SchmeNm></Othr></OrgId></Id></Dbtr><DbtrAcct><Id><Othr><Id>100002</Id><SchmeNm><Prtry>SIMULATED-BANK-CLIENT</Prtry></SchmeNm></Othr></Id></DbtrAcct><DbtrAgt><FinInstnId><Othr><Id>SIMULATED-BANK</Id></Othr></FinInstnId></DbtrAgt><CdtTrfTxInf><PmtId><InstrId>2-1</InstrId><EndToEndId>0004dddddddddddddddddddddddddddd</EndToEndId></PmtId><Amt><InstdAmt Ccy="COP">120000.00</InstdAmt></Amt><CdtrAgt><FinInstnId><ClrSysMmbId><MmbId>9001</MmbId></ClrSysMmbId></FinInstnId></CdtrAgt><Cdtr><Nm>Flores Demo Santa Elena</Nm><Id><OrgId><Othr><Id>999000222-3</Id><SchmeNm><Prtry>NIT</Prtry></SchmeNm></Othr></OrgId></Id></Cdtr><CdtrAcct><Id><Othr><Id>4005550201</Id></Othr></Id><Tp><Cd>SVGS</Cd></Tp></CdtrAcct><RmtInf><Ustrd>Payout 0004dddddddddddddddddddddddddddd</Ustrd></RmtInf></CdtTrfTxInf><CdtTrfTxInf><PmtId><InstrId>2-2</InstrId><EndToEndId>0005dddddddddddddddddddddddddddd</EndToEndId></PmtId><Amt><InstdAmt Ccy="COP">250000.00</InstdAmt></Amt><CdtrAgt><FinInstnId><ClrSysMmbId><MmbId>9001</MmbId></ClrSysMmbId></FinInstnId></CdtrAgt><Cdtr><Nm>Café Demo Manila</Nm><Id><OrgId><Othr><Id>999000333-2</Id><SchmeNm><Prtry>NIT</Prtry></SchmeNm></Othr></OrgId></Id></Cdtr><CdtrAcct><Id><Othr><Id>9990004242</Id></Othr></Id><Tp><Cd>SVGS</Cd></Tp></CdtrAcct><RmtInf><Ustrd>Payout 0005dddddddddddddddddddddddddddd</Ustrd></RmtInf></CdtTrfTxInf></PmtInf></CstmrCdtTrfInitn></Document>
```

## `GET /api/v1/payouts/{payoutId}`

**Reads a payout with its timeline**

Reads one payout of the organization with its wallet, its destination and its steps, every answer the simulated bank's files gave about it, and the return that waits for its payment, if one does.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `payouts.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `payoutId` | path | string (uuid), required | The payout's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `amount` | integer (int64) | The payout's amount, in the minor unit of its currency. |
| `bankAnswers` | object[] | What the simulated bank's files said of the payout, oldest first. Only a payout read on its own, by `GET /api/v1/payouts/{payoutId}` or its cancellation, carries them; elsewhere the list is empty. |
| `bankAnswers[].answer` | string | What the simulated bank said. `paid`: it paid the payout; `rejected`: it rejected it; `returned`: it returned it after paying it. |
| `bankAnswers[].outcome` | string | What the answer did. `applied`: it moved the payout a step; `repeated`: the payout had that answer already, and nothing changed; `contradictory`: it contradicts how the payout ended, and nothing changed; `waiting`: a return of a payout the ledger has not seen paid yet; the ledger applies it once the payment is recorded, and this answer keeps reading `waiting`. |
| `bankAnswers[].reason` | string | The simulated bank's reason for a rejection or a return; null for `paid`. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank identifier; `MS03`: reason not specified, which the ledger also keeps for any other code or none. |
| `bankAnswers[].recordedAt` | string (date-time) | When the ledger recorded the answer. |
| `batchId` | string (uuid) | The identifier of the payout's batch; null until a cut takes the payout, and on a cancelled one. |
| `batchNumber` | integer (int32) | The number of the payout's batch in the organization; null until a cut takes the payout, and on a cancelled one. |
| `batchPosition` | integer (int32) | The payout's place in its batch's file, from 1; null until a cut takes the payout, and on a cancelled one. |
| `creditedTo` | string | Where the amount went back, on a cancelled, rejected or returned payout; null otherwise. `wallet`: to the payout's wallet; `payouts_to_return`: to payouts to return (2700), because the wallet was closed. |
| `currency` | string | The currency, by its ISO 4217 code: always COP. |
| `destination` | object | The bank account the payout goes to, as it is now. |
| `destination.accountNumber` | string | The account's number, masked: four asterisks and its last characters (at most four, and never more than half). Only the batch's file carries it whole. |
| `destination.accountType` | string | The kind of bank account. `savings`: a savings account; `checking`: a checking account. |
| `destination.bankCode` | string | The code of the destination's bank: four digits. |
| `destination.bankName` | string | The bank's name, as the simulated bank's directory gave it when the destination was added; null when the directory did not list `bankCode`, and the simulated bank then rejects payouts to it with `RC01`. |
| `destination.createdAt` | string (date-time) | When the destination was created. |
| `destination.createdBy` | string (uuid) | Who added the destination: a member's identifier or an API token's. |
| `destination.createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `destination.deactivatedAt` | string (date-time) | When the destination was deactivated; null while it is active. |
| `destination.deactivatedBy` | string (uuid) | Who deactivated the destination: a member's identifier or an API token's; null while it is active. |
| `destination.deactivatedByKind` | string | The kind of actor `deactivatedBy` is; null while the destination is active. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `destination.holder` | object | The account's holder: the wallet's holder when the destination was added. |
| `destination.holder.documentNumber` | string | The document's number, masked: four asterisks and its last characters (at most four, and never more than half). |
| `destination.holder.documentType` | string | The kind of document. `cc`: citizenship card; `ce`: foreigner's identity card; `nit`: tax identification number, with its check digit; `pp`: passport. |
| `destination.holder.name` | string | The holder's name, as the wallet had it when the destination was added. |
| `destination.id` | string (uuid) | The destination's identifier. |
| `destination.status` | string | Where the destination stands. `active`: it takes payouts; `inactive`: deactivated, it takes no new payouts. |
| `destination.walletId` | string (uuid) | The identifier of the destination's wallet. |
| `id` | string (uuid) | The payout's identifier. |
| `reason` | string | The simulated bank's reason, on a rejected or returned payout; null otherwise. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank identifier; `MS03`: reason not specified, which the ledger also keeps for any other code or none. |
| `requestedAt` | string (date-time) | When the payout was requested. |
| `requestedBy` | string (uuid) | Who requested the payout: a member's identifier or an API token's. |
| `requestedByKind` | string | The kind of actor `requestedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `status` | string | Where the payout stands. `requested`: waiting for a batch, its amount already out of the wallet; `cancelled`: cancelled before any batch, its amount given back; `batched`: in a batch whose file the simulated bank has not acknowledged yet; `sent`: in a batch the simulated bank acknowledged, waiting for its answer; `paid`: paid by the simulated bank; `rejected`: rejected by the simulated bank, its amount given back; `returned`: returned by the simulated bank after it paid it, its amount given back. |
| `steps` | object[] | The payout's steps, oldest first: `requested`, then `cancelled`, or `batched` and `sent`, then `paid` or `rejected`, and `returned` after `paid`. |
| `steps[].at` | string (date-time) | When the step happened. |
| `steps[].batchId` | string (uuid) | The identifier of the payout's batch, on `batched` and `sent`; null otherwise. |
| `steps[].batchNumber` | integer (int32) | The number of the payout's batch in the organization, on `batched` and `sent`; null otherwise. |
| `steps[].by` | string (uuid) | Who took the step: on `requested` and `cancelled`, whoever requested or cancelled the payout; on `paid`, `rejected` and `returned`, the nil UUID for the system; null on `batched` and `sent`. |
| `steps[].byKind` | string | The kind of actor `by` is; null when `by` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself, for what the simulated bank answered. |
| `steps[].creditedTo` | string | Where the amount went back, on `cancelled`, `rejected` and `returned`; null on the other steps. `wallet`: to the payout's wallet; `payouts_to_return`: to payouts to return (2700), because the wallet was closed. |
| `steps[].entryId` | string (uuid) | The identifier of the entry the step recorded; null on `batched` and `sent`, which move no money. |
| `steps[].reason` | string | The simulated bank's reason, on `rejected` and `returned`; null on the other steps. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank identifier; `MS03`: reason not specified, which the ledger also keeps for any other code or none. |
| `steps[].step` | string | The step. `requested`: the payout was requested and its amount left the wallet; `cancelled`: it was cancelled before any batch, and its amount went back; `batched`: a cut put it in a batch; `sent`: the simulated bank acknowledged the batch's file; `paid`: the simulated bank paid it; `rejected`: the simulated bank rejected it, and its amount went back; `returned`: the simulated bank returned it after paying it, and its amount went back. |
| `waitingReturn` | object | A return of the simulated bank that waits for the payout's payment to be recorded, because the bank's report of the payment has not arrived; null when none waits. Only a payout read on its own carries it. |
| `waitingReturn.reason` | string | The simulated bank's reason for the return. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank identifier; `MS03`: reason not specified, which the ledger also keeps for any other code or none. |
| `waitingReturn.receivedAt` | string (date-time) | When the ledger set the return aside to wait for the payment. |
| `wallet` | object | The wallet the payout's amount left, as it is now. |
| `wallet.accountCode` | string | The code of the wallet's account in the chart of accounts. |
| `wallet.accountId` | string (uuid) | The identifier of the wallet's account in the ledger. |
| `wallet.holderName` | string | The name of the wallet's holder. |
| `wallet.id` | string (uuid) | The wallet's identifier. |

**Errors**

Of its own: [`payout-not-found`](../problems.md#payout-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payouts/019ae000-0000-7000-8000-000000000077"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000077",
  "status": "requested",
  "amount": 25000000,
  "currency": "COP",
  "wallet": {
    "id": "019ae000-0000-7000-8000-000000000043",
    "holderName": "Café Demo Manila",
    "accountId": "019ae000-0000-7000-8000-000000000034",
    "accountCode": "2200.0000002"
  },
  "destination": {
    "id": "019ae000-0000-7000-8000-000000000074",
    "walletId": "019ae000-0000-7000-8000-000000000043",
    "bankCode": "9001",
    "bankName": "Banco Simulado Uno",
    "accountType": "savings",
    "accountNumber": "****4242",
    "holder": {
      "name": "Café Demo Manila",
      "documentType": "nit",
      "documentNumber": "****33-2"
    },
    "status": "active",
    "createdAt": "2026-12-02T15:15:50Z",
    "createdBy": "019ae000-0000-7000-8000-000000000003",
    "createdByKind": "token",
    "deactivatedAt": null,
    "deactivatedBy": null,
    "deactivatedByKind": null
  },
  "reason": null,
  "creditedTo": null,
  "requestedAt": "2026-12-02T15:15:55Z",
  "requestedBy": "019ae000-0000-7000-8000-000000000003",
  "requestedByKind": "token",
  "batchId": null,
  "batchNumber": null,
  "batchPosition": null,
  "steps": [
    {
      "step": "requested",
      "at": "2026-12-02T15:15:55Z",
      "entryId": "019ae000-0000-7000-8000-000000000079",
      "reason": null,
      "creditedTo": null,
      "by": "019ae000-0000-7000-8000-000000000003",
      "byKind": "token",
      "batchId": null,
      "batchNumber": null
    }
  ],
  "bankAnswers": [],
  "waitingReturn": null
}
```

## `POST /api/v1/payouts/{payoutId}/cancel`

**Cancels a payout before a batch takes it**

Cancels a requested payout that no batch has taken yet. One entry of kind `payout_cancellation` gives the amount back from payouts in transit (2300) to the wallet or, when the wallet was closed, to payouts to return (2700); `creditedTo` says which. A cancelled payout is answered as it is.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `payouts.request`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `payoutId` | path | string (uuid), required | The payout's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `amount` | integer (int64) | The payout's amount, in the minor unit of its currency. |
| `bankAnswers` | object[] | What the simulated bank's files said of the payout, oldest first. Only a payout read on its own, by `GET /api/v1/payouts/{payoutId}` or its cancellation, carries them; elsewhere the list is empty. |
| `bankAnswers[].answer` | string | What the simulated bank said. `paid`: it paid the payout; `rejected`: it rejected it; `returned`: it returned it after paying it. |
| `bankAnswers[].outcome` | string | What the answer did. `applied`: it moved the payout a step; `repeated`: the payout had that answer already, and nothing changed; `contradictory`: it contradicts how the payout ended, and nothing changed; `waiting`: a return of a payout the ledger has not seen paid yet; the ledger applies it once the payment is recorded, and this answer keeps reading `waiting`. |
| `bankAnswers[].reason` | string | The simulated bank's reason for a rejection or a return; null for `paid`. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank identifier; `MS03`: reason not specified, which the ledger also keeps for any other code or none. |
| `bankAnswers[].recordedAt` | string (date-time) | When the ledger recorded the answer. |
| `batchId` | string (uuid) | The identifier of the payout's batch; null until a cut takes the payout, and on a cancelled one. |
| `batchNumber` | integer (int32) | The number of the payout's batch in the organization; null until a cut takes the payout, and on a cancelled one. |
| `batchPosition` | integer (int32) | The payout's place in its batch's file, from 1; null until a cut takes the payout, and on a cancelled one. |
| `creditedTo` | string | Where the amount went back, on a cancelled, rejected or returned payout; null otherwise. `wallet`: to the payout's wallet; `payouts_to_return`: to payouts to return (2700), because the wallet was closed. |
| `currency` | string | The currency, by its ISO 4217 code: always COP. |
| `destination` | object | The bank account the payout goes to, as it is now. |
| `destination.accountNumber` | string | The account's number, masked: four asterisks and its last characters (at most four, and never more than half). Only the batch's file carries it whole. |
| `destination.accountType` | string | The kind of bank account. `savings`: a savings account; `checking`: a checking account. |
| `destination.bankCode` | string | The code of the destination's bank: four digits. |
| `destination.bankName` | string | The bank's name, as the simulated bank's directory gave it when the destination was added; null when the directory did not list `bankCode`, and the simulated bank then rejects payouts to it with `RC01`. |
| `destination.createdAt` | string (date-time) | When the destination was created. |
| `destination.createdBy` | string (uuid) | Who added the destination: a member's identifier or an API token's. |
| `destination.createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `destination.deactivatedAt` | string (date-time) | When the destination was deactivated; null while it is active. |
| `destination.deactivatedBy` | string (uuid) | Who deactivated the destination: a member's identifier or an API token's; null while it is active. |
| `destination.deactivatedByKind` | string | The kind of actor `deactivatedBy` is; null while the destination is active. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `destination.holder` | object | The account's holder: the wallet's holder when the destination was added. |
| `destination.holder.documentNumber` | string | The document's number, masked: four asterisks and its last characters (at most four, and never more than half). |
| `destination.holder.documentType` | string | The kind of document. `cc`: citizenship card; `ce`: foreigner's identity card; `nit`: tax identification number, with its check digit; `pp`: passport. |
| `destination.holder.name` | string | The holder's name, as the wallet had it when the destination was added. |
| `destination.id` | string (uuid) | The destination's identifier. |
| `destination.status` | string | Where the destination stands. `active`: it takes payouts; `inactive`: deactivated, it takes no new payouts. |
| `destination.walletId` | string (uuid) | The identifier of the destination's wallet. |
| `id` | string (uuid) | The payout's identifier. |
| `reason` | string | The simulated bank's reason, on a rejected or returned payout; null otherwise. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank identifier; `MS03`: reason not specified, which the ledger also keeps for any other code or none. |
| `requestedAt` | string (date-time) | When the payout was requested. |
| `requestedBy` | string (uuid) | Who requested the payout: a member's identifier or an API token's. |
| `requestedByKind` | string | The kind of actor `requestedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `status` | string | Where the payout stands. `requested`: waiting for a batch, its amount already out of the wallet; `cancelled`: cancelled before any batch, its amount given back; `batched`: in a batch whose file the simulated bank has not acknowledged yet; `sent`: in a batch the simulated bank acknowledged, waiting for its answer; `paid`: paid by the simulated bank; `rejected`: rejected by the simulated bank, its amount given back; `returned`: returned by the simulated bank after it paid it, its amount given back. |
| `steps` | object[] | The payout's steps, oldest first: `requested`, then `cancelled`, or `batched` and `sent`, then `paid` or `rejected`, and `returned` after `paid`. |
| `steps[].at` | string (date-time) | When the step happened. |
| `steps[].batchId` | string (uuid) | The identifier of the payout's batch, on `batched` and `sent`; null otherwise. |
| `steps[].batchNumber` | integer (int32) | The number of the payout's batch in the organization, on `batched` and `sent`; null otherwise. |
| `steps[].by` | string (uuid) | Who took the step: on `requested` and `cancelled`, whoever requested or cancelled the payout; on `paid`, `rejected` and `returned`, the nil UUID for the system; null on `batched` and `sent`. |
| `steps[].byKind` | string | The kind of actor `by` is; null when `by` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself, for what the simulated bank answered. |
| `steps[].creditedTo` | string | Where the amount went back, on `cancelled`, `rejected` and `returned`; null on the other steps. `wallet`: to the payout's wallet; `payouts_to_return`: to payouts to return (2700), because the wallet was closed. |
| `steps[].entryId` | string (uuid) | The identifier of the entry the step recorded; null on `batched` and `sent`, which move no money. |
| `steps[].reason` | string | The simulated bank's reason, on `rejected` and `returned`; null on the other steps. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank identifier; `MS03`: reason not specified, which the ledger also keeps for any other code or none. |
| `steps[].step` | string | The step. `requested`: the payout was requested and its amount left the wallet; `cancelled`: it was cancelled before any batch, and its amount went back; `batched`: a cut put it in a batch; `sent`: the simulated bank acknowledged the batch's file; `paid`: the simulated bank paid it; `rejected`: the simulated bank rejected it, and its amount went back; `returned`: the simulated bank returned it after paying it, and its amount went back. |
| `waitingReturn` | object | A return of the simulated bank that waits for the payout's payment to be recorded, because the bank's report of the payment has not arrived; null when none waits. Only a payout read on its own carries it. |
| `waitingReturn.reason` | string | The simulated bank's reason for the return. `AC01`: incorrect account number; `AC04`: closed account; `AC06`: blocked account; `AM04`: insufficient funds; `RC01`: incorrect bank identifier; `MS03`: reason not specified, which the ledger also keeps for any other code or none. |
| `waitingReturn.receivedAt` | string (date-time) | When the ledger set the return aside to wait for the payment. |
| `wallet` | object | The wallet the payout's amount left, as it is now. |
| `wallet.accountCode` | string | The code of the wallet's account in the chart of accounts. |
| `wallet.accountId` | string (uuid) | The identifier of the wallet's account in the ledger. |
| `wallet.holderName` | string | The name of the wallet's holder. |
| `wallet.id` | string (uuid) | The wallet's identifier. |

**Errors**

Of its own: [`payout-not-found`](../problems.md#payout-not-found) (404), [`payout-not-cancellable`](../problems.md#payout-not-cancellable) (409), [`account-closed`](../problems.md#account-closed) (422), [`amount-out-of-range`](../problems.md#amount-out-of-range) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/payouts/019ae000-0000-7000-8000-000000000073/cancel"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000073",
  "status": "cancelled",
  "amount": 3000000,
  "currency": "COP",
  "wallet": {
    "id": "019ae000-0000-7000-8000-000000000043",
    "holderName": "Café Demo Manila",
    "accountId": "019ae000-0000-7000-8000-000000000034",
    "accountCode": "2200.0000002"
  },
  "destination": {
    "id": "019ae000-0000-7000-8000-000000000074",
    "walletId": "019ae000-0000-7000-8000-000000000043",
    "bankCode": "9001",
    "bankName": "Banco Simulado Uno",
    "accountType": "savings",
    "accountNumber": "****4242",
    "holder": {
      "name": "Café Demo Manila",
      "documentType": "nit",
      "documentNumber": "****33-2"
    },
    "status": "active",
    "createdAt": "2026-12-02T15:15:50Z",
    "createdBy": "019ae000-0000-7000-8000-000000000003",
    "createdByKind": "token",
    "deactivatedAt": null,
    "deactivatedBy": null,
    "deactivatedByKind": null
  },
  "reason": null,
  "creditedTo": "wallet",
  "requestedAt": "2026-12-02T15:15:55Z",
  "requestedBy": "019ae000-0000-7000-8000-000000000003",
  "requestedByKind": "token",
  "batchId": null,
  "batchNumber": null,
  "batchPosition": null,
  "steps": [
    {
      "step": "requested",
      "at": "2026-12-02T15:15:55Z",
      "entryId": "019ae000-0000-7000-8000-000000000075",
      "reason": null,
      "creditedTo": null,
      "by": "019ae000-0000-7000-8000-000000000003",
      "byKind": "token",
      "batchId": null,
      "batchNumber": null
    },
    {
      "step": "cancelled",
      "at": "2026-12-02T15:16:00Z",
      "entryId": "019ae000-0000-7000-8000-000000000076",
      "reason": null,
      "creditedTo": "wallet",
      "by": "019ae000-0000-7000-8000-000000000003",
      "byKind": "token",
      "batchId": null,
      "batchNumber": null
    }
  ],
  "bankAnswers": [],
  "waitingReturn": null
}
```

## `GET /api/v1/wallets/{walletId}/payout-destinations`

**Lists a wallet's payout destinations**

Reads every bank account the wallet has had as a payout destination, active and inactive.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `payouts.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `walletId` | path | string (uuid), required | The wallet's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The wallet's destinations, newest first, active and inactive. |
| `items[].accountNumber` | string | The account's number, masked: four asterisks and its last characters (at most four, and never more than half). Only the batch's file carries it whole. |
| `items[].accountType` | string | The kind of bank account. `savings`: a savings account; `checking`: a checking account. |
| `items[].bankCode` | string | The code of the destination's bank: four digits. |
| `items[].bankName` | string | The bank's name, as the simulated bank's directory gave it when the destination was added; null when the directory did not list `bankCode`, and the simulated bank then rejects payouts to it with `RC01`. |
| `items[].createdAt` | string (date-time) | When the destination was created. |
| `items[].createdBy` | string (uuid) | Who added the destination: a member's identifier or an API token's. |
| `items[].createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `items[].deactivatedAt` | string (date-time) | When the destination was deactivated; null while it is active. |
| `items[].deactivatedBy` | string (uuid) | Who deactivated the destination: a member's identifier or an API token's; null while it is active. |
| `items[].deactivatedByKind` | string | The kind of actor `deactivatedBy` is; null while the destination is active. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `items[].holder` | object | The account's holder: the wallet's holder when the destination was added. |
| `items[].holder.documentNumber` | string | The document's number, masked: four asterisks and its last characters (at most four, and never more than half). |
| `items[].holder.documentType` | string | The kind of document. `cc`: citizenship card; `ce`: foreigner's identity card; `nit`: tax identification number, with its check digit; `pp`: passport. |
| `items[].holder.name` | string | The holder's name, as the wallet had it when the destination was added. |
| `items[].id` | string (uuid) | The destination's identifier. |
| `items[].status` | string | Where the destination stands. `active`: it takes payouts; `inactive`: deactivated, it takes no new payouts. |
| `items[].walletId` | string (uuid) | The identifier of the destination's wallet. |

**Errors**

Of its own: [`wallet-not-found`](../problems.md#wallet-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/wallets/019ae000-0000-7000-8000-000000000043/payout-destinations"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000090",
      "walletId": "019ae000-0000-7000-8000-000000000043",
      "bankCode": "9003",
      "bankName": "Cooperativa Simulada Tres",
      "accountType": "savings",
      "accountNumber": "****0004",
      "holder": {
        "name": "Café Demo Manila",
        "documentType": "nit",
        "documentNumber": "****33-2"
      },
      "status": "active",
      "createdAt": "2026-12-02T15:05:00Z",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person",
      "deactivatedAt": null,
      "deactivatedBy": null,
      "deactivatedByKind": null
    }
  ]
}
```

## `POST /api/v1/wallets/{walletId}/payout-destinations`

**Adds a payout destination to a wallet**

Adds a bank account that the wallet's payouts can go to, with a copy of the holder's name and identity document as the wallet has them now. Only an active wallet in COP whose holder has a document takes destinations, and a wallet has one active destination per bank code and account number. The bank's name comes from the simulated bank's directory; a code the directory does not list is kept without a name, and the simulated bank rejects payouts to it with `RC01`. An organization that is not yet a participant of the simulated instant-payment rail is enrolled first. Answers 201 with the active destination.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `payouts.request`; a session or an API token | optional | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `walletId` | path | string (uuid), required | The wallet's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `accountNumber` | string, required | The account's number: 6 to 20 digits. Answers show it masked. |
| `accountType` | string, required | The kind of bank account. `savings`: a savings account; `checking`: a checking account. |
| `bankCode` | string, required | The code of the destination's bank: four digits, as `GET /api/v1/payouts/banks` lists them. A code the list does not have is kept without a name, and the simulated bank rejects payouts to it with `RC01`. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `accountNumber` | string | The account's number, masked: four asterisks and its last characters (at most four, and never more than half). Only the batch's file carries it whole. |
| `accountType` | string | The kind of bank account. `savings`: a savings account; `checking`: a checking account. |
| `bankCode` | string | The code of the destination's bank: four digits. |
| `bankName` | string | The bank's name, as the simulated bank's directory gave it when the destination was added; null when the directory did not list `bankCode`, and the simulated bank then rejects payouts to it with `RC01`. |
| `createdAt` | string (date-time) | When the destination was created. |
| `createdBy` | string (uuid) | Who added the destination: a member's identifier or an API token's. |
| `createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `deactivatedAt` | string (date-time) | When the destination was deactivated; null while it is active. |
| `deactivatedBy` | string (uuid) | Who deactivated the destination: a member's identifier or an API token's; null while it is active. |
| `deactivatedByKind` | string | The kind of actor `deactivatedBy` is; null while the destination is active. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `holder` | object | The account's holder: the wallet's holder when the destination was added. |
| `holder.documentNumber` | string | The document's number, masked: four asterisks and its last characters (at most four, and never more than half). |
| `holder.documentType` | string | The kind of document. `cc`: citizenship card; `ce`: foreigner's identity card; `nit`: tax identification number, with its check digit; `pp`: passport. |
| `holder.name` | string | The holder's name, as the wallet had it when the destination was added. |
| `id` | string (uuid) | The destination's identifier. |
| `status` | string | Where the destination stands. `active`: it takes payouts; `inactive`: deactivated, it takes no new payouts. |
| `walletId` | string (uuid) | The identifier of the destination's wallet. |

**Errors**

Of its own: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`payout-destination-already-exists`](../problems.md#payout-destination-already-exists) (409), [`wallet-takes-no-payouts`](../problems.md#wallet-takes-no-payouts) (422), [`payout-destination-document-required`](../problems.md#payout-destination-document-required) (422), [`rail-unavailable`](../problems.md#rail-unavailable) (503), [`bank-unavailable`](../problems.md#bank-unavailable) (503); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Body, JSON, Credential, Write, Permission, Organization, Key optional.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-destination-0001' -H 'Content-Type: application/json' "$API/wallets/019ae000-0000-7000-8000-000000000043/payout-destinations" \
  -d '{"bankCode":"9001","accountType":"savings","accountNumber":"9990004242"}'
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000074",
  "walletId": "019ae000-0000-7000-8000-000000000043",
  "bankCode": "9001",
  "bankName": "Banco Simulado Uno",
  "accountType": "savings",
  "accountNumber": "****4242",
  "holder": {
    "name": "Café Demo Manila",
    "documentType": "nit",
    "documentNumber": "****33-2"
  },
  "status": "active",
  "createdAt": "2026-12-02T15:15:50Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "deactivatedAt": null,
  "deactivatedBy": null,
  "deactivatedByKind": null
}
```

## `POST /api/v1/wallets/{walletId}/payout-destinations/{destinationId}/deactivate`

**Deactivates a payout destination**

Deactivates one of the wallet's destinations: it takes no new payouts and is never active again, although the same bank account may be added again as a new destination. Payouts already requested to it go ahead. An inactive destination is answered as it is.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `payouts.request`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `walletId` | path | string (uuid), required | The wallet's identifier. |
| `destinationId` | path | string (uuid), required | The destination's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `accountNumber` | string | The account's number, masked: four asterisks and its last characters (at most four, and never more than half). Only the batch's file carries it whole. |
| `accountType` | string | The kind of bank account. `savings`: a savings account; `checking`: a checking account. |
| `bankCode` | string | The code of the destination's bank: four digits. |
| `bankName` | string | The bank's name, as the simulated bank's directory gave it when the destination was added; null when the directory did not list `bankCode`, and the simulated bank then rejects payouts to it with `RC01`. |
| `createdAt` | string (date-time) | When the destination was created. |
| `createdBy` | string (uuid) | Who added the destination: a member's identifier or an API token's. |
| `createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `deactivatedAt` | string (date-time) | When the destination was deactivated; null while it is active. |
| `deactivatedBy` | string (uuid) | Who deactivated the destination: a member's identifier or an API token's; null while it is active. |
| `deactivatedByKind` | string | The kind of actor `deactivatedBy` is; null while the destination is active. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `holder` | object | The account's holder: the wallet's holder when the destination was added. |
| `holder.documentNumber` | string | The document's number, masked: four asterisks and its last characters (at most four, and never more than half). |
| `holder.documentType` | string | The kind of document. `cc`: citizenship card; `ce`: foreigner's identity card; `nit`: tax identification number, with its check digit; `pp`: passport. |
| `holder.name` | string | The holder's name, as the wallet had it when the destination was added. |
| `id` | string (uuid) | The destination's identifier. |
| `status` | string | Where the destination stands. `active`: it takes payouts; `inactive`: deactivated, it takes no new payouts. |
| `walletId` | string (uuid) | The identifier of the destination's wallet. |

**Errors**

Of its own: [`payout-destination-not-found`](../problems.md#payout-destination-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/wallets/019ae000-0000-7000-8000-000000000043/payout-destinations/019ae000-0000-7000-8000-000000000091/deactivate"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000091",
  "walletId": "019ae000-0000-7000-8000-000000000043",
  "bankCode": "9001",
  "bankName": "Banco Simulado Uno",
  "accountType": "checking",
  "accountNumber": "****4343",
  "holder": {
    "name": "Café Demo Manila",
    "documentType": "nit",
    "documentNumber": "****33-2"
  },
  "status": "inactive",
  "createdAt": "2026-12-02T15:16:30Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "deactivatedAt": "2026-12-02T15:16:35Z",
  "deactivatedBy": "019ae000-0000-7000-8000-000000000003",
  "deactivatedByKind": "token"
}
```
