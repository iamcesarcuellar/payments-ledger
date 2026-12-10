# Reconciliation

[Español](../../es/api/reference/reconciliation.md)

Settlement files, their differences and adjustments, and the proof of balance.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/reconciliation/adjustments/{adjustmentId}`](#get-apiv1reconciliationadjustmentsadjustmentid) | Gets a proposed adjustment |
| [`POST /api/v1/reconciliation/adjustments/{adjustmentId}/approve`](#post-apiv1reconciliationadjustmentsadjustmentidapprove) | Approves a proposed adjustment and records its entry |
| [`POST /api/v1/reconciliation/adjustments/{adjustmentId}/reject`](#post-apiv1reconciliationadjustmentsadjustmentidreject) | Rejects a proposed adjustment |
| [`POST /api/v1/reconciliation/adjustments/{adjustmentId}/withdraw`](#post-apiv1reconciliationadjustmentsadjustmentidwithdraw) | Withdraws a proposed adjustment |
| [`GET /api/v1/reconciliation/differences`](#get-apiv1reconciliationdifferences) | Lists the differences reconciliation found |
| [`GET /api/v1/reconciliation/differences/{differenceId}`](#get-apiv1reconciliationdifferencesdifferenceid) | Gets a difference with both sides, its entry and its history |
| [`POST /api/v1/reconciliation/differences/{differenceId}/adjustments`](#post-apiv1reconciliationdifferencesdifferenceidadjustments) | Proposes the adjusting entry of a difference |
| [`POST /api/v1/reconciliation/mailbox/read`](#post-apiv1reconciliationmailboxread) | Reads the organization's mailbox at the rail now |
| [`GET /api/v1/reconciliation/proof`](#get-apiv1reconciliationproof) | Reads the proof of balance of the rail clearing account |
| [`GET /api/v1/reconciliation/settlement-files`](#get-apiv1reconciliationsettlement-files) | Lists the organization's settlement files |
| [`GET /api/v1/reconciliation/settlement-files/{fileId}`](#get-apiv1reconciliationsettlement-filesfileid) | Gets a settlement file with its lines, differences and mailbox entries |
| [`GET /api/v1/reconciliation/settlement-files/{fileId}/content`](#get-apiv1reconciliationsettlement-filesfileidcontent) | Downloads the bytes of a settlement file |

## `GET /api/v1/reconciliation/adjustments/{adjustmentId}`

**Gets a proposed adjustment**

Reads one adjustment of the organization's reconciliation, whatever its status: the difference it resolves, its accounts and amount, its proposal and its decision. Once it is approved, it names the journal entry it recorded, whose origin is the adjustment.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `reconciliation.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `adjustmentId` | path | string (uuid), required | The adjustment's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `amount` | integer (int64) | The entry's amount, the difference's amount without its sign, in the minor unit of its currency. |
| `cancelReason` | string | Why the system cancelled the adjustment; null unless it is cancelled. `late`: something the difference lacked arrived; `reversed`: the reversal of its line of the ledger arrived. |
| `creditAccountId` | string (uuid) | The identifier of the account the entry credits, fixed by the difference. |
| `debitAccountId` | string (uuid) | The identifier of the account the entry debits, fixed by the difference. |
| `decidedAt` | string (date-time) | When the adjustment was decided; null while it is pending. |
| `decidedBy` | string (uuid) | Who decided the adjustment: the member who approved or rejected it, whoever withdrew it, or the nil identifier when the system cancelled it. Null while it is pending. |
| `decidedByKind` | string | The kind of actor `decidedBy` is; null while the adjustment is pending. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `decisionNote` | string | The note of the decision: the reason of a rejection, or an approval's note when it has one; null otherwise. |
| `differenceId` | string (uuid) | The identifier of the difference the adjustment resolves. |
| `effect` | integer (int64) | The difference's amount, with its sign, in the minor unit of its currency: positive when the rail says there is more. |
| `entryId` | string (uuid) | The journal entry the approval recorded, whose origin is the adjustment; null unless it is approved. |
| `id` | string (uuid) | The adjustment's identifier. |
| `proposalNote` | string | Why the adjustment was proposed, as its proposer wrote it. |
| `proposedAt` | string (date-time) | When the adjustment was proposed. |
| `proposedBy` | string (uuid) | Who proposed the adjustment: a member's or an API token's identifier. |
| `proposedByKind` | string | The kind of actor `proposedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `status` | string | Where the adjustment stands. `pending`: waiting for a decision; `approved`: its entry was recorded and the difference closed; `rejected`: refused, with a note; `withdrawn`: taken back by whoever proposed it; `cancelled`: cancelled by the system when the difference closed on its own. |

**Errors**

Of its own: [`adjustment-not-found`](../problems.md#adjustment-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reconciliation/adjustments/019ae000-0000-7000-8000-000000000103"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000103",
  "differenceId": "019ae000-0000-7000-8000-000000000104",
  "status": "approved",
  "amount": 2730000,
  "effect": 2730000,
  "debitAccountId": "019ae000-0000-7000-8000-000000000006",
  "creditAccountId": "019ae000-0000-7000-8000-000000000018",
  "proposedBy": "019ac7a0-0000-7000-8000-000000000103",
  "proposedByKind": "person",
  "proposedAt": "2026-12-02T15:05:00Z",
  "proposalNote": "The settlement file carries this payment twice: hold the extra amount as unidentified funds.",
  "decidedBy": "019ac7a0-0000-7000-8000-000000000101",
  "decidedByKind": "person",
  "decidedAt": "2026-12-02T15:17:10Z",
  "decisionNote": "Checked against the settlement file of the day: the rail carries this payment twice.",
  "cancelReason": null,
  "entryId": "019ae000-0000-7000-8000-000000000105"
}
```

## `POST /api/v1/reconciliation/adjustments/{adjustmentId}/approve`

**Approves a proposed adjustment and records its entry**

Approves a pending adjustment: its adjusting entry is recorded in the ledger in the same transaction, and the difference closes as `adjusted`. Whoever proposed it, or created the API token that proposed it, cannot approve it. If the ledger refuses the entry, nothing is approved.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `reconciliation.approve`; a session only | required | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `adjustmentId` | path | string (uuid), required | The adjustment's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string, required | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. Required: a request without it is answered 400 idempotency-key-required. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `note` | string | A note on the approval, up to 500 characters, counted as sent. It may be left out, and a blank note is kept as none; the spaces around it are dropped. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `amount` | integer (int64) | The entry's amount, the difference's amount without its sign, in the minor unit of its currency. |
| `cancelReason` | string | Why the system cancelled the adjustment; null unless it is cancelled. `late`: something the difference lacked arrived; `reversed`: the reversal of its line of the ledger arrived. |
| `creditAccountId` | string (uuid) | The identifier of the account the entry credits, fixed by the difference. |
| `debitAccountId` | string (uuid) | The identifier of the account the entry debits, fixed by the difference. |
| `decidedAt` | string (date-time) | When the adjustment was decided; null while it is pending. |
| `decidedBy` | string (uuid) | Who decided the adjustment: the member who approved or rejected it, whoever withdrew it, or the nil identifier when the system cancelled it. Null while it is pending. |
| `decidedByKind` | string | The kind of actor `decidedBy` is; null while the adjustment is pending. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `decisionNote` | string | The note of the decision: the reason of a rejection, or an approval's note when it has one; null otherwise. |
| `differenceId` | string (uuid) | The identifier of the difference the adjustment resolves. |
| `effect` | integer (int64) | The difference's amount, with its sign, in the minor unit of its currency: positive when the rail says there is more. |
| `entryId` | string (uuid) | The journal entry the approval recorded, whose origin is the adjustment; null unless it is approved. |
| `id` | string (uuid) | The adjustment's identifier. |
| `proposalNote` | string | Why the adjustment was proposed, as its proposer wrote it. |
| `proposedAt` | string (date-time) | When the adjustment was proposed. |
| `proposedBy` | string (uuid) | Who proposed the adjustment: a member's or an API token's identifier. |
| `proposedByKind` | string | The kind of actor `proposedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `status` | string | Where the adjustment stands. `pending`: waiting for a decision; `approved`: its entry was recorded and the difference closed; `rejected`: refused, with a note; `withdrawn`: taken back by whoever proposed it; `cancelled`: cancelled by the system when the difference closed on its own. |

**Errors**

Of its own: [`adjustment-not-found`](../problems.md#adjustment-not-found) (404), [`adjustment-not-pending`](../problems.md#adjustment-not-pending) (409), [`own-proposal`](../problems.md#own-proposal) (403), [`amount-out-of-range`](../problems.md#amount-out-of-range) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Body, JSON, Credential, Write, Permission, Organization, Key required.

**Example**

```sh
curl -s -X POST -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H "Organization-Id: $ORG" -H 'Idempotency-Key: example-approve-0001' -H 'Content-Type: application/json' "$API/reconciliation/adjustments/019ae000-0000-7000-8000-000000000103/approve" \
  --data-binary @- <<'JSON'
{
  "note": "Checked against the settlement file of the day: the rail carries this payment twice."
}
JSON
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000103",
  "differenceId": "019ae000-0000-7000-8000-000000000104",
  "status": "approved",
  "amount": 2730000,
  "effect": 2730000,
  "debitAccountId": "019ae000-0000-7000-8000-000000000006",
  "creditAccountId": "019ae000-0000-7000-8000-000000000018",
  "proposedBy": "019ac7a0-0000-7000-8000-000000000103",
  "proposedByKind": "person",
  "proposedAt": "2026-12-02T15:05:00Z",
  "proposalNote": "The settlement file carries this payment twice: hold the extra amount as unidentified funds.",
  "decidedBy": "019ac7a0-0000-7000-8000-000000000101",
  "decidedByKind": "person",
  "decidedAt": "2026-12-02T15:17:10Z",
  "decisionNote": "Checked against the settlement file of the day: the rail carries this payment twice.",
  "cancelReason": null,
  "entryId": "019ae000-0000-7000-8000-000000000105"
}
```

## `POST /api/v1/reconciliation/adjustments/{adjustmentId}/reject`

**Rejects a proposed adjustment**

Rejects a pending adjustment, with a note: nothing is recorded in the ledger, and the difference stays open and takes another proposal. Whoever proposed it, or created the API token that proposed it, cannot reject it.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `reconciliation.approve`; a session only | required | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `adjustmentId` | path | string (uuid), required | The adjustment's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string, required | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. Required: a request without it is answered 400 idempotency-key-required. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `note` | string, required | Why the adjustment is rejected, up to 500 characters, counted as sent, not blank. The spaces around it are dropped. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `amount` | integer (int64) | The entry's amount, the difference's amount without its sign, in the minor unit of its currency. |
| `cancelReason` | string | Why the system cancelled the adjustment; null unless it is cancelled. `late`: something the difference lacked arrived; `reversed`: the reversal of its line of the ledger arrived. |
| `creditAccountId` | string (uuid) | The identifier of the account the entry credits, fixed by the difference. |
| `debitAccountId` | string (uuid) | The identifier of the account the entry debits, fixed by the difference. |
| `decidedAt` | string (date-time) | When the adjustment was decided; null while it is pending. |
| `decidedBy` | string (uuid) | Who decided the adjustment: the member who approved or rejected it, whoever withdrew it, or the nil identifier when the system cancelled it. Null while it is pending. |
| `decidedByKind` | string | The kind of actor `decidedBy` is; null while the adjustment is pending. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `decisionNote` | string | The note of the decision: the reason of a rejection, or an approval's note when it has one; null otherwise. |
| `differenceId` | string (uuid) | The identifier of the difference the adjustment resolves. |
| `effect` | integer (int64) | The difference's amount, with its sign, in the minor unit of its currency: positive when the rail says there is more. |
| `entryId` | string (uuid) | The journal entry the approval recorded, whose origin is the adjustment; null unless it is approved. |
| `id` | string (uuid) | The adjustment's identifier. |
| `proposalNote` | string | Why the adjustment was proposed, as its proposer wrote it. |
| `proposedAt` | string (date-time) | When the adjustment was proposed. |
| `proposedBy` | string (uuid) | Who proposed the adjustment: a member's or an API token's identifier. |
| `proposedByKind` | string | The kind of actor `proposedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `status` | string | Where the adjustment stands. `pending`: waiting for a decision; `approved`: its entry was recorded and the difference closed; `rejected`: refused, with a note; `withdrawn`: taken back by whoever proposed it; `cancelled`: cancelled by the system when the difference closed on its own. |

**Errors**

Of its own: [`adjustment-not-found`](../problems.md#adjustment-not-found) (404), [`adjustment-not-pending`](../problems.md#adjustment-not-pending) (409), [`own-proposal`](../problems.md#own-proposal) (403); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Body, JSON, Credential, Write, Permission, Organization, Key required.

**Example**

```sh
curl -s -X POST -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H "Organization-Id: $ORG" -H 'Idempotency-Key: example-reject-0001' -H 'Content-Type: application/json' "$API/reconciliation/adjustments/019ae000-0000-7000-8000-000000000106/reject" \
  --data-binary @- <<'JSON'
{
  "note": "The bank statement does not show this payment: ask the rail first."
}
JSON
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000106",
  "differenceId": "019ae000-0000-7000-8000-000000000107",
  "status": "rejected",
  "amount": 1000000,
  "effect": 1000000,
  "debitAccountId": "019ae000-0000-7000-8000-000000000006",
  "creditAccountId": "019ae000-0000-7000-8000-000000000018",
  "proposedBy": "019ac7a0-0000-7000-8000-000000000103",
  "proposedByKind": "person",
  "proposedAt": "2026-12-02T15:17:25Z",
  "proposalNote": "Record what the settlement file carries.",
  "decidedBy": "019ac7a0-0000-7000-8000-000000000101",
  "decidedByKind": "person",
  "decidedAt": "2026-12-02T15:17:30Z",
  "decisionNote": "The bank statement does not show this payment: ask the rail first.",
  "cancelReason": null,
  "entryId": null
}
```

## `POST /api/v1/reconciliation/adjustments/{adjustmentId}/withdraw`

**Withdraws a proposed adjustment**

Withdraws a pending adjustment; only the member or the API token that proposed it may. Nothing is recorded in the ledger, and the difference stays open and takes another proposal. The body may be left out.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `reconciliation.resolve`; a session or an API token | required | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `adjustmentId` | path | string (uuid), required | The adjustment's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string, required | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. Required: a request without it is answered 400 idempotency-key-required. |

**Request body** (`application/json`)

No body.

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `amount` | integer (int64) | The entry's amount, the difference's amount without its sign, in the minor unit of its currency. |
| `cancelReason` | string | Why the system cancelled the adjustment; null unless it is cancelled. `late`: something the difference lacked arrived; `reversed`: the reversal of its line of the ledger arrived. |
| `creditAccountId` | string (uuid) | The identifier of the account the entry credits, fixed by the difference. |
| `debitAccountId` | string (uuid) | The identifier of the account the entry debits, fixed by the difference. |
| `decidedAt` | string (date-time) | When the adjustment was decided; null while it is pending. |
| `decidedBy` | string (uuid) | Who decided the adjustment: the member who approved or rejected it, whoever withdrew it, or the nil identifier when the system cancelled it. Null while it is pending. |
| `decidedByKind` | string | The kind of actor `decidedBy` is; null while the adjustment is pending. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `decisionNote` | string | The note of the decision: the reason of a rejection, or an approval's note when it has one; null otherwise. |
| `differenceId` | string (uuid) | The identifier of the difference the adjustment resolves. |
| `effect` | integer (int64) | The difference's amount, with its sign, in the minor unit of its currency: positive when the rail says there is more. |
| `entryId` | string (uuid) | The journal entry the approval recorded, whose origin is the adjustment; null unless it is approved. |
| `id` | string (uuid) | The adjustment's identifier. |
| `proposalNote` | string | Why the adjustment was proposed, as its proposer wrote it. |
| `proposedAt` | string (date-time) | When the adjustment was proposed. |
| `proposedBy` | string (uuid) | Who proposed the adjustment: a member's or an API token's identifier. |
| `proposedByKind` | string | The kind of actor `proposedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `status` | string | Where the adjustment stands. `pending`: waiting for a decision; `approved`: its entry was recorded and the difference closed; `rejected`: refused, with a note; `withdrawn`: taken back by whoever proposed it; `cancelled`: cancelled by the system when the difference closed on its own. |

**Errors**

Of its own: [`adjustment-not-found`](../problems.md#adjustment-not-found) (404), [`adjustment-not-pending`](../problems.md#adjustment-not-pending) (409), [`not-the-proposer`](../problems.md#not-the-proposer) (403); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Body, JSON, Credential, Write, Permission, Organization, Key required.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-withdraw-0001' -H 'Content-Type: application/json' "$API/reconciliation/adjustments/019ae000-0000-7000-8000-000000000108/withdraw" \
  -d '{}'
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000108",
  "differenceId": "019ae000-0000-7000-8000-000000000109",
  "status": "withdrawn",
  "amount": 6400000,
  "effect": -6400000,
  "debitAccountId": "019ae000-0000-7000-8000-000000000027",
  "creditAccountId": "019ae000-0000-7000-8000-000000000006",
  "proposedBy": "019ae000-0000-7000-8000-000000000003",
  "proposedByKind": "token",
  "proposedAt": "2026-12-02T15:17:20Z",
  "proposalNote": "The ledger and the rail disagree on this payment: record what the settlement file says.",
  "decidedBy": "019ae000-0000-7000-8000-000000000003",
  "decidedByKind": "token",
  "decidedAt": "2026-12-02T15:17:25Z",
  "decisionNote": null,
  "cancelReason": null,
  "entryId": null
}
```

## `GET /api/v1/reconciliation/differences`

**Lists the differences reconciliation found**

Reads the differences reconciliation found between the organization's rail clearing account (1100) and its settlement files, open and closed, newest first. The filters combine: a difference must match every filter given.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `reconciliation.view`; a session or an API token | not read | by cursor |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `type` | query | string | Only the differences of this type. `missing_in_ledger`: a line of a file that no line of the ledger answers; `missing_in_rail`: a line of the ledger, recorded before a file's cut, that no file carries and no reversal explains; `amount_mismatch`: the same reference and direction on both sides, with another amount; `duplicate`: a line of a file whose reference and direction an earlier line of a reconciled file carries; `late`: what was missing arrived after its adjustment was approved, and its entry undoes that adjustment. |
| `status` | query | string | Only the differences in this status. `open`: waiting to be resolved; `closed`: resolved, as its `closedHow` says. |
| `fileId` | query | string (uuid) | Only the differences found with this settlement file; a file the organization does not have matches none. |
| `cursor` | query | string | The `nextCursor` of the previous page; left out for the first page. |
| `limit` | query | integer (int32) | The page size, from 1 to 200; 50 when left out. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The page's differences, newest first. |
| `items[].amount` | integer (int64) | What the difference lacks, in the minor unit of its currency, as an effect on the organization's position at the rail: what the file says minus what the ledger says, minus what approved adjustments added. Positive when the rail says there is more; never zero. |
| `items[].cause` | string | What arrived to open a `late` difference; null for every other type. `rail`: a line of a file; `ledger`: a line the ledger recorded; `reversal`: a reversal the ledger recorded. |
| `items[].closedAt` | string (date-time) | When the difference closed; null while it is open. |
| `items[].closedHow` | string | How the difference closed; null while it is open. `adjusted`: an approved adjustment recorded its entry; `late`: something it lacked arrived later, in a file or in the ledger, and it closed on its own, the rest, if any, in a new difference; `reversed`: the reversal of its line of the ledger arrived, and it closed on its own. |
| `items[].currency` | string | The currency, by its ISO 4217 code: always COP. |
| `items[].dueAt` | string (date-time) | When what the difference lacks was due: the cut of a file, or when the ledger recorded the line that brought it after a cut. `lateByMs` counts from it. |
| `items[].fileId` | string (uuid) | The settlement file the difference was found with: the file being reconciled, or the last one reconciled when what formed it arrived after that file's cut. |
| `items[].id` | string (uuid) | The difference's identifier. |
| `items[].lateByMs` | integer (int64) | How long what arrived took, in milliseconds from `dueAt`; null unless the difference closed `late` or `reversed`. |
| `items[].openedAt` | string (date-time) | When the difference opened. |
| `items[].reference` | string | The rail's reference of the operation: a transfer's transaction identifier at the simulated rail, or the identifier the organization gave a return; null for a line of the ledger without one. |
| `items[].status` | string | Where the difference stands. `open`: waiting to be resolved; `closed`: resolved, as `closedHow` says. |
| `items[].type` | string | The difference's type. `missing_in_ledger`: a line of a file that no line of the ledger answers; `missing_in_rail`: a line of the ledger, recorded before a file's cut, that no file carries and no reversal explains; `amount_mismatch`: the same reference and direction on both sides, with another amount; `duplicate`: a line of a file whose reference and direction an earlier line of a reconciled file carries; `late`: what was missing arrived after its adjustment was approved, and its entry undoes that adjustment. |
| `items[].undoesDifferenceId` | string (uuid) | The difference whose approved adjustment a `late` difference's entry undoes; null for every other type. |
| `nextCursor` | string | The cursor of the next page, passed back as `cursor`; null on the last page. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reconciliation/differences?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000110",
      "type": "missing_in_rail",
      "amount": -1550000,
      "currency": "COP",
      "reference": "019ae000-0000-7000-8000-000000000111",
      "fileId": "019ae000-0000-7000-8000-000000000112",
      "status": "closed",
      "closedHow": "late",
      "lateByMs": 2000,
      "cause": null,
      "undoesDifferenceId": null,
      "dueAt": "2026-12-02T15:05:00Z",
      "openedAt": "2026-12-02T15:05:00Z",
      "closedAt": "2026-12-02T15:05:00Z"
    },
    {
      "id": "019ae000-0000-7000-8000-000000000109",
      "type": "missing_in_rail",
      "amount": -6400000,
      "currency": "COP",
      "reference": "019ae000-0000-7000-8000-000000000113",
      "fileId": "019ae000-0000-7000-8000-000000000112",
      "status": "open",
      "closedHow": null,
      "lateByMs": null,
      "cause": null,
      "undoesDifferenceId": null,
      "dueAt": "2026-12-02T15:05:00Z",
      "openedAt": "2026-12-02T15:05:00Z",
      "closedAt": null
    }
  ],
  "nextCursor": "EXAMPLE-cursor-6"
}
```

## `GET /api/v1/reconciliation/differences/{differenceId}`

**Gets a difference with both sides, its entry and its history**

Reads one difference with the line of a file and the lines of the ledger that formed it, the adjusting entry its adjustment records, the file it was found with, the adjustments proposed for it and its history; for a late difference, also the difference it undoes.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `reconciliation.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `differenceId` | path | string (uuid), required | The difference's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `adjustments` | object[] | The adjustments proposed for the difference, oldest first, whatever their status. |
| `adjustments[].amount` | integer (int64) | The entry's amount, the difference's amount without its sign, in the minor unit of its currency. |
| `adjustments[].cancelReason` | string | Why the system cancelled the adjustment; null unless it is cancelled. `late`: something the difference lacked arrived; `reversed`: the reversal of its line of the ledger arrived. |
| `adjustments[].creditAccountId` | string (uuid) | The identifier of the account the entry credits, fixed by the difference. |
| `adjustments[].debitAccountId` | string (uuid) | The identifier of the account the entry debits, fixed by the difference. |
| `adjustments[].decidedAt` | string (date-time) | When the adjustment was decided; null while it is pending. |
| `adjustments[].decidedBy` | string (uuid) | Who decided the adjustment: the member who approved or rejected it, whoever withdrew it, or the nil identifier when the system cancelled it. Null while it is pending. |
| `adjustments[].decidedByKind` | string | The kind of actor `decidedBy` is; null while the adjustment is pending. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `adjustments[].decisionNote` | string | The note of the decision: the reason of a rejection, or an approval's note when it has one; null otherwise. |
| `adjustments[].differenceId` | string (uuid) | The identifier of the difference the adjustment resolves. |
| `adjustments[].effect` | integer (int64) | The difference's amount, with its sign, in the minor unit of its currency: positive when the rail says there is more. |
| `adjustments[].entryId` | string (uuid) | The journal entry the approval recorded, whose origin is the adjustment; null unless it is approved. |
| `adjustments[].id` | string (uuid) | The adjustment's identifier. |
| `adjustments[].proposalNote` | string | Why the adjustment was proposed, as its proposer wrote it. |
| `adjustments[].proposedAt` | string (date-time) | When the adjustment was proposed. |
| `adjustments[].proposedBy` | string (uuid) | Who proposed the adjustment: a member's or an API token's identifier. |
| `adjustments[].proposedByKind` | string | The kind of actor `proposedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `adjustments[].status` | string | Where the adjustment stands. `pending`: waiting for a decision; `approved`: its entry was recorded and the difference closed; `rejected`: refused, with a note; `withdrawn`: taken back by whoever proposed it; `cancelled`: cancelled by the system when the difference closed on its own. |
| `difference` | object | The difference. |
| `difference.amount` | integer (int64) | What the difference lacks, in the minor unit of its currency, as an effect on the organization's position at the rail: what the file says minus what the ledger says, minus what approved adjustments added. Positive when the rail says there is more; never zero. |
| `difference.cause` | string | What arrived to open a `late` difference; null for every other type. `rail`: a line of a file; `ledger`: a line the ledger recorded; `reversal`: a reversal the ledger recorded. |
| `difference.closedAt` | string (date-time) | When the difference closed; null while it is open. |
| `difference.closedHow` | string | How the difference closed; null while it is open. `adjusted`: an approved adjustment recorded its entry; `late`: something it lacked arrived later, in a file or in the ledger, and it closed on its own, the rest, if any, in a new difference; `reversed`: the reversal of its line of the ledger arrived, and it closed on its own. |
| `difference.currency` | string | The currency, by its ISO 4217 code: always COP. |
| `difference.dueAt` | string (date-time) | When what the difference lacks was due: the cut of a file, or when the ledger recorded the line that brought it after a cut. `lateByMs` counts from it. |
| `difference.fileId` | string (uuid) | The settlement file the difference was found with: the file being reconciled, or the last one reconciled when what formed it arrived after that file's cut. |
| `difference.id` | string (uuid) | The difference's identifier. |
| `difference.lateByMs` | integer (int64) | How long what arrived took, in milliseconds from `dueAt`; null unless the difference closed `late` or `reversed`. |
| `difference.openedAt` | string (date-time) | When the difference opened. |
| `difference.reference` | string | The rail's reference of the operation: a transfer's transaction identifier at the simulated rail, or the identifier the organization gave a return; null for a line of the ledger without one. |
| `difference.status` | string | Where the difference stands. `open`: waiting to be resolved; `closed`: resolved, as `closedHow` says. |
| `difference.type` | string | The difference's type. `missing_in_ledger`: a line of a file that no line of the ledger answers; `missing_in_rail`: a line of the ledger, recorded before a file's cut, that no file carries and no reversal explains; `amount_mismatch`: the same reference and direction on both sides, with another amount; `duplicate`: a line of a file whose reference and direction an earlier line of a reconciled file carries; `late`: what was missing arrived after its adjustment was approved, and its entry undoes that adjustment. |
| `difference.undoesDifferenceId` | string (uuid) | The difference whose approved adjustment a `late` difference's entry undoes; null for every other type. |
| `entry` | object | The adjusting entry an approved adjustment records for the difference, fixed by it, whatever the difference's status. |
| `entry.amount` | integer (int64) | The entry's amount, the difference's amount without its sign, in the minor unit of its currency. |
| `entry.credit` | object | The account the entry credits: 2800 for a positive difference, 1100 for a negative one, and for a late difference the account the undone adjustment debited. |
| `entry.credit.code` | string | The account's code in the chart of accounts. |
| `entry.credit.id` | string (uuid) | The account's identifier. |
| `entry.credit.name` | string | The account's name, as it is now. |
| `entry.currency` | string | The currency, by its ISO 4217 code: always COP. |
| `entry.debit` | object | The account the entry debits: 1100 for a positive difference, 5300 for a negative one, and for a late difference the account the undone adjustment credited. |
| `entry.debit.code` | string | The account's code in the chart of accounts. |
| `entry.debit.id` | string (uuid) | The account's identifier. |
| `entry.debit.name` | string | The account's name, as it is now. |
| `file` | object | The settlement file the difference was found with. |
| `file.closingBalance` | integer (int64) | The closing balance the file states, in the minor unit of its currency, negative for a debit balance; null when the file could not be read. |
| `file.creditCount` | integer (int32) | How many of its lines are credits, counted from its lines; null when the file could not be read. |
| `file.creditSum` | integer (int64) | What its credit lines add up to, in the minor unit of its currency, counted from its lines; null when the file could not be read. |
| `file.currency` | string | The currency, by its ISO 4217 code, as the file states it: COP unless the file was rejected; null when it could not be read. |
| `file.debitCount` | integer (int32) | How many of its lines are debits, counted from its lines; null when the file could not be read. |
| `file.debitSum` | integer (int64) | What its debit lines add up to, in the minor unit of its currency, counted from its lines; null when the file could not be read. |
| `file.id` | string (uuid) | The settlement file's identifier. |
| `file.lineCount` | integer (int32) | How many lines the file has, counted, not taken from the totals it states; null when the file could not be read. |
| `file.messageId` | string | The message identifier the file carries; for a file that could not be read, the one its mailbox entry gave. |
| `file.openingBalance` | integer (int64) | The opening balance the file states, in the minor unit of its currency, negative for a debit balance; null when the file could not be read. |
| `file.periodFrom` | string (date-time) | The start of the file's period, as it states it; null when the file could not be read. |
| `file.periodTo` | string (date-time) | The end of the file's period, its cut: the ledger compares the file with the lines of 1100 recorded before it. Null when the file could not be read. |
| `file.photo` | object | What the file's reconciliation left on it; null until the file is reconciled. |
| `file.photo.differencesOpened` | object | How many differences the file's reconciliation opened, keyed by type (such as `missing_in_ledger`); a type with none is left out, and the map is empty when none opened. |
| `file.photo.inTransit` | integer (int64) | What was in transit when the file was reconciled: what the ledger had recorded in 1100 from the file's cut on and reconciliation had not matched or put in a difference yet, adjustments apart, in the minor unit of its currency. |
| `file.photo.ledgerBalance` | integer (int64) | The balance of the rail clearing account (1100) in the ledger when the file was reconciled, debits minus credits, in the minor unit of its currency. |
| `file.photo.matchedLines` | integer (int32) | How many of the file's lines matched the ledger when it was reconciled: lines that were the first of their operation in any file, whose operation had lines in the ledger and no open difference. |
| `file.photo.openAmount` | integer (int64) | What the organization's open differences added up to when the file was reconciled, each with its sign, in the minor unit of its currency. |
| `file.photo.unexplained` | integer (int64) | What the proof of balance left over when the file was reconciled, in the minor unit of its currency: zero when the equality held. |
| `file.receivedAt` | string (date-time) | When the ledger took the file from the mailbox. |
| `file.reconciledAt` | string (date-time) | When the file was reconciled; null until then. |
| `file.rejectionReason` | string | Why the file was rejected, in English; null unless it is rejected. |
| `file.sequence` | integer (int32) | The file's number, as it states it; the first file is 1. Null when the file could not be read. |
| `file.settlementDate` | string (date) | The settlement date of the simulated instant-payment rail the file closes, the date of its closing balance; null when the file could not be read. |
| `file.sha256` | string | The SHA-256 of the file's bytes, in lowercase hexadecimal: the digest of what the content download answers. |
| `file.size` | integer (int32) | How many bytes the file has. |
| `file.status` | string | Where the file stands. `waiting_previous`: it waits for a file with the number before it that is not rejected and does not wait; `validated`: it passed its checks, opening where that file closed, or at zero for the first, and waits to be reconciled; `rejected`: it could not be read or failed a check, as `rejectionReason` says, is never applied and leaves its number to another file; `reconciled`: compared with the ledger, as `photo` shows. |
| `file.validatedAt` | string (date-time) | When the file was validated; null while it waits for the file before it, and for a rejected file. |
| `fileLine` | object | The line of a file of the difference's operation when it opened, without what reconciliation made of it: its `role` and `openDifferenceId` are null. Null when no file carried one, as for `missing_in_rail`. |
| `fileLine.amount` | integer (int64) | The line's amount, in the minor unit of its currency; `direction` says which way it goes. |
| `fileLine.bookedAt` | string (date-time) | When the simulated rail booked the line, as the file states it. |
| `fileLine.direction` | string | Which way the line moves the organization's position at the simulated rail. `credit`: it adds to it; `debit`: it takes from it. |
| `fileLine.endToEndId` | string | A transfer's end-to-end identifier, as the file carries it; null for a return, and when the file carries none. |
| `fileLine.kind` | string | What the line is. `transfer`: a transfer the simulated rail settled; `return`: a return the organization sent, whole or a refund. |
| `fileLine.lineNo` | integer (int32) | The line's number in the file, from 1, in the file's order. |
| `fileLine.openDifferenceId` | string (uuid) | The open difference the line belongs to, if any, among the organization's newest 10,000 open differences: its operation's for a `primary` line, its own for a `duplicate` one. Null otherwise, until the file is reconciled, and always in a difference's `fileLine`. |
| `fileLine.originalTransactionId` | string | The rail's transaction identifier of the transfer a return gives back; null for a transfer, and when the file carries none. |
| `fileLine.reference` | string | What both sides know the operation by: the rail's transaction identifier of a transfer, or the identifier the organization gave a return. |
| `fileLine.role` | string | What reconciliation made of the line; null until the file is reconciled, and always null in a difference's `fileLine`. `primary`: the first line of the reconciled files with its reference and direction; `duplicate`: a later one. |
| `fileLine.settlementDate` | string (date) | The settlement date of the simulated rail the line settled on. |
| `history` | object[] | Every change of the difference, oldest first. |
| `history[].actor` | string (uuid) | Who did it: a member's or an API token's identifier, or the nil identifier for what the system did: opening the difference, cancelling an adjustment, closing it on its own. |
| `history[].actorKind` | string | The kind of actor `actor` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `history[].adjustmentId` | string (uuid) | The adjustment it concerns; null for `opened`, and for `closed` when the difference closed on its own. |
| `history[].at` | string (date-time) | When it happened. |
| `history[].detail` | string | More about it: for `opened`, the difference's type; for `cancelled` and `closed`, how the difference closed (`adjusted`, `late` or `reversed`); null otherwise. |
| `history[].what` | string | What happened. `opened`: reconciliation opened the difference; `proposed`: an adjustment was proposed; `approved`: an adjustment was approved and its entry recorded; `rejected`: an adjustment was rejected; `withdrawn`: an adjustment was withdrawn; `cancelled`: the system cancelled a pending adjustment; `closed`: the difference closed. |
| `ledgerLines` | object[] | The lines of the rail clearing account that formed the difference when it opened, in the order they were recorded; empty when none did, as for `missing_in_ledger`. |
| `ledgerLines[].amount` | integer (int64) | The line's amount, in the minor unit of its currency; `side` says which way it goes. |
| `ledgerLines[].entryId` | string (uuid) | The identifier of the journal entry the line belongs to. |
| `ledgerLines[].entryKind` | string | The kind of the line's entry, such as `incoming_payment`, `hold_capture`, `payment_return`, `manual` or `reversal`; never `reconciliation_adjustment`, whose lines belong to their difference. |
| `ledgerLines[].lineNo` | integer (int32) | The line's number in its entry. |
| `ledgerLines[].recordedAt` | string (date-time) | When the ledger recorded the line's entry. |
| `ledgerLines[].reference` | string | The rail's reference of the operation the line's entry comes from: of an incoming payment, the rail's transaction identifier; of a return or a refund, the identifier the organization gave it. Null when the entry comes from none, as a manual entry or a reversal. |
| `ledgerLines[].side` | string | The line's side in the rail clearing account. `debit`: it adds to the account; `credit`: it takes from it. |
| `undoes` | object | The difference whose adjustment a `late` difference undoes; null for every other type. |
| `undoes.amount` | integer (int64) | What the difference lacks, in the minor unit of its currency, as an effect on the organization's position at the rail: what the file says minus what the ledger says, minus what approved adjustments added. Positive when the rail says there is more; never zero. |
| `undoes.cause` | string | What arrived to open a `late` difference; null for every other type. `rail`: a line of a file; `ledger`: a line the ledger recorded; `reversal`: a reversal the ledger recorded. |
| `undoes.closedAt` | string (date-time) | When the difference closed; null while it is open. |
| `undoes.closedHow` | string | How the difference closed; null while it is open. `adjusted`: an approved adjustment recorded its entry; `late`: something it lacked arrived later, in a file or in the ledger, and it closed on its own, the rest, if any, in a new difference; `reversed`: the reversal of its line of the ledger arrived, and it closed on its own. |
| `undoes.currency` | string | The currency, by its ISO 4217 code: always COP. |
| `undoes.dueAt` | string (date-time) | When what the difference lacks was due: the cut of a file, or when the ledger recorded the line that brought it after a cut. `lateByMs` counts from it. |
| `undoes.fileId` | string (uuid) | The settlement file the difference was found with: the file being reconciled, or the last one reconciled when what formed it arrived after that file's cut. |
| `undoes.id` | string (uuid) | The difference's identifier. |
| `undoes.lateByMs` | integer (int64) | How long what arrived took, in milliseconds from `dueAt`; null unless the difference closed `late` or `reversed`. |
| `undoes.openedAt` | string (date-time) | When the difference opened. |
| `undoes.reference` | string | The rail's reference of the operation: a transfer's transaction identifier at the simulated rail, or the identifier the organization gave a return; null for a line of the ledger without one. |
| `undoes.status` | string | Where the difference stands. `open`: waiting to be resolved; `closed`: resolved, as `closedHow` says. |
| `undoes.type` | string | The difference's type. `missing_in_ledger`: a line of a file that no line of the ledger answers; `missing_in_rail`: a line of the ledger, recorded before a file's cut, that no file carries and no reversal explains; `amount_mismatch`: the same reference and direction on both sides, with another amount; `duplicate`: a line of a file whose reference and direction an earlier line of a reconciled file carries; `late`: what was missing arrived after its adjustment was approved, and its entry undoes that adjustment. |
| `undoes.undoesDifferenceId` | string (uuid) | The difference whose approved adjustment a `late` difference's entry undoes; null for every other type. |

**Errors**

Of its own: [`difference-not-found`](../problems.md#difference-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reconciliation/differences/019ae000-0000-7000-8000-000000000104"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "difference": {
    "id": "019ae000-0000-7000-8000-000000000104",
    "type": "duplicate",
    "amount": 2730000,
    "currency": "COP",
    "reference": "019ae000-0000-7000-8000-000000000114",
    "fileId": "019ae000-0000-7000-8000-000000000112",
    "status": "open",
    "closedHow": null,
    "lateByMs": null,
    "cause": null,
    "undoesDifferenceId": null,
    "dueAt": "2026-12-02T15:05:00Z",
    "openedAt": "2026-12-02T15:05:00Z",
    "closedAt": null
  },
  "fileLine": {
    "lineNo": 3,
    "direction": "credit",
    "kind": "transfer",
    "amount": 2730000,
    "reference": "019ae000-0000-7000-8000-000000000114",
    "endToEndId": "DEMOMKT0010",
    "originalTransactionId": null,
    "settlementDate": "2026-12-03",
    "bookedAt": "2026-12-02T15:05:00Z",
    "role": null,
    "openDifferenceId": null
  },
  "ledgerLines": [],
  "entry": {
    "debit": {
      "id": "019ae000-0000-7000-8000-000000000006",
      "code": "1100",
      "name": "Instant-payment rail clearing"
    },
    "credit": {
      "id": "019ae000-0000-7000-8000-000000000018",
      "code": "2800",
      "name": "Unidentified rail funds"
    },
    "amount": 2730000,
    "currency": "COP"
  },
  "file": {
    "id": "019ae000-0000-7000-8000-000000000112",
    "messageId": "0006dddddddddddddddddddddddddddd",
    "sequence": 2,
    "settlementDate": "2026-12-03",
    "periodFrom": "2026-12-02T15:05:00Z",
    "periodTo": "2026-12-02T15:05:00Z",
    "currency": "COP",
    "openingBalance": 27780000,
    "closingBalance": 52810000,
    "lineCount": 6,
    "creditCount": 6,
    "creditSum": 25030000,
    "debitCount": 0,
    "debitSum": 0,
    "sha256": "0004eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
    "size": 3749,
    "receivedAt": "2026-12-02T15:05:00Z",
    "status": "reconciled",
    "rejectionReason": null,
    "validatedAt": "2026-12-02T15:05:00Z",
    "reconciledAt": "2026-12-02T15:05:00Z",
    "photo": {
      "ledgerBalance": 55830000,
      "inTransit": 0,
      "openAmount": -3020000,
      "unexplained": 0,
      "matchedLines": 3,
      "differencesOpened": {
        "duplicate": 1,
        "amount_mismatch": 1,
        "missing_in_rail": 2,
        "missing_in_ledger": 1
      }
    }
  },
  "adjustments": [
    {
      "id": "019ae000-0000-7000-8000-000000000103",
      "differenceId": "019ae000-0000-7000-8000-000000000104",
      "status": "pending",
      "amount": 2730000,
      "effect": 2730000,
      "debitAccountId": "019ae000-0000-7000-8000-000000000006",
      "creditAccountId": "019ae000-0000-7000-8000-000000000018",
      "proposedBy": "019ac7a0-0000-7000-8000-000000000103",
      "proposedByKind": "person",
      "proposedAt": "2026-12-02T15:05:00Z",
      "proposalNote": "The settlement file carries this payment twice: hold the extra amount as unidentified funds.",
      "decidedBy": null,
      "decidedByKind": null,
      "decidedAt": null,
      "decisionNote": null,
      "cancelReason": null,
      "entryId": null
    }
  ],
  "history": [
    {
      "what": "opened",
      "actor": "019ae000-0000-7000-8000-000000000038",
      "actorKind": "system",
      "adjustmentId": null,
      "detail": "duplicate",
      "at": "2026-12-02T15:05:00Z"
    },
    {
      "what": "proposed",
      "actor": "019ac7a0-0000-7000-8000-000000000103",
      "actorKind": "person",
      "adjustmentId": "019ae000-0000-7000-8000-000000000103",
      "detail": null,
      "at": "2026-12-02T15:05:00Z"
    }
  ],
  "undoes": null
}
```

## `POST /api/v1/reconciliation/differences/{differenceId}/adjustments`

**Proposes the adjusting entry of a difference**

Proposes the difference's adjusting entry, with a note, for another member to approve or reject. Nobody chooses its accounts or its amount: the difference fixes them, as the difference's `entry` shows. Only an open difference without a pending adjustment takes one, and nothing is recorded in the ledger until the adjustment is approved. Answers 201 with the pending adjustment, and its address in the `Location` header.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `reconciliation.resolve`; a session or an API token | required | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `differenceId` | path | string (uuid), required | The difference's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string, required | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. Required: a request without it is answered 400 idempotency-key-required. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `note` | string, required | Why the adjustment is proposed, which every member of the organization reads: up to 500 characters, counted as sent, not blank. The spaces around it are dropped. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `amount` | integer (int64) | The entry's amount, the difference's amount without its sign, in the minor unit of its currency. |
| `cancelReason` | string | Why the system cancelled the adjustment; null unless it is cancelled. `late`: something the difference lacked arrived; `reversed`: the reversal of its line of the ledger arrived. |
| `creditAccountId` | string (uuid) | The identifier of the account the entry credits, fixed by the difference. |
| `debitAccountId` | string (uuid) | The identifier of the account the entry debits, fixed by the difference. |
| `decidedAt` | string (date-time) | When the adjustment was decided; null while it is pending. |
| `decidedBy` | string (uuid) | Who decided the adjustment: the member who approved or rejected it, whoever withdrew it, or the nil identifier when the system cancelled it. Null while it is pending. |
| `decidedByKind` | string | The kind of actor `decidedBy` is; null while the adjustment is pending. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `decisionNote` | string | The note of the decision: the reason of a rejection, or an approval's note when it has one; null otherwise. |
| `differenceId` | string (uuid) | The identifier of the difference the adjustment resolves. |
| `effect` | integer (int64) | The difference's amount, with its sign, in the minor unit of its currency: positive when the rail says there is more. |
| `entryId` | string (uuid) | The journal entry the approval recorded, whose origin is the adjustment; null unless it is approved. |
| `id` | string (uuid) | The adjustment's identifier. |
| `proposalNote` | string | Why the adjustment was proposed, as its proposer wrote it. |
| `proposedAt` | string (date-time) | When the adjustment was proposed. |
| `proposedBy` | string (uuid) | Who proposed the adjustment: a member's or an API token's identifier. |
| `proposedByKind` | string | The kind of actor `proposedBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `status` | string | Where the adjustment stands. `pending`: waiting for a decision; `approved`: its entry was recorded and the difference closed; `rejected`: refused, with a note; `withdrawn`: taken back by whoever proposed it; `cancelled`: cancelled by the system when the difference closed on its own. |

**Errors**

Of its own: [`difference-not-found`](../problems.md#difference-not-found) (404), [`difference-not-open`](../problems.md#difference-not-open) (409), [`adjustment-pending`](../problems.md#adjustment-pending) (409); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Body, JSON, Credential, Write, Permission, Organization, Key required.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-propose-0001' -H 'Content-Type: application/json' "$API/reconciliation/differences/019ae000-0000-7000-8000-000000000109/adjustments" \
  --data-binary @- <<'JSON'
{
  "note": "The ledger and the rail disagree on this payment: record what the settlement file says."
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000108",
  "differenceId": "019ae000-0000-7000-8000-000000000109",
  "status": "pending",
  "amount": 6400000,
  "effect": -6400000,
  "debitAccountId": "019ae000-0000-7000-8000-000000000027",
  "creditAccountId": "019ae000-0000-7000-8000-000000000006",
  "proposedBy": "019ae000-0000-7000-8000-000000000003",
  "proposedByKind": "token",
  "proposedAt": "2026-12-02T15:17:20Z",
  "proposalNote": "The ledger and the rail disagree on this payment: record what the settlement file says.",
  "decidedBy": null,
  "decidedByKind": null,
  "decidedAt": null,
  "decisionNote": null,
  "cancelReason": null,
  "entryId": null
}
```

## `POST /api/v1/reconciliation/mailbox/read`

**Reads the organization's mailbox at the rail now**

Asks the simulated instant-payment rail for the entries of the organization's mailbox after the last one taken, up to a number the server sets (50 unless configured otherwise), and keeps each new settlement file whole, with its lines, once; no transaction is held while the rail answers. A file that fails a check is kept rejected, one that cannot follow the file before it yet waits, the same message with the same content changes nothing, and a message or number kept already with other content is refused, a rejected file's number apart. `entries` counts every entry the rail answered, also those a read running at the same time took first, and one whose download failed or did not match its SHA-256, with those after it, so only `stored`, `repeated`, `conflicts` and `rejected` say what this read did. `rejected` counts the files this read kept rejected, not a waiting file rejected when the one before it arrives. The worker reconciles the validated files in order, and reads every mailbox, on its own.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `reconciliation.resolve`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `answered` | boolean | Whether the simulated rail answered: always true, since a read the rail does not answer is answered 503 `rail-unavailable`. |
| `conflicts` | integer (int32) | How many entries brought a message kept already, or the number of a kept file that is not rejected, with other content: refused. |
| `entries` | integer (int32) | How many entries the rail listed after the organization's cursor, up to the server's limit: also those a read running at the same time took first, and one whose download failed or did not match its SHA-256, with those after it. Only `stored`, `repeated`, `conflicts` and `rejected` say what this read did. |
| `lastSequence` | integer (int64) | The number of the last mailbox entry this read went through, those another read took first included; the number it started after when it went through none. |
| `rejected` | integer (int32) | How many of the new files this read kept were kept rejected, also counted in `stored`. A file that waited and is rejected when the one before it arrives is not counted. |
| `repeated` | integer (int32) | How many entries brought a message kept already, with the same content: no effect. |
| `stored` | integer (int32) | How many new settlement files this read kept, rejected ones included. |

**Errors**

Of its own: [`not-a-rail-participant`](../problems.md#not-a-rail-participant) (409), [`rail-unavailable`](../problems.md#rail-unavailable) (503); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/reconciliation/mailbox/read"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "answered": true,
  "entries": 0,
  "stored": 0,
  "repeated": 0,
  "conflicts": 0,
  "rejected": 0,
  "lastSequence": 3
}
```

## `GET /api/v1/reconciliation/proof`

**Reads the proof of balance of the rail clearing account**

Reads, in one snapshot, the balance of the rail clearing account (1100) in the ledger now and checks it against the last reconciled settlement file: its closing balance, plus what is in transit, minus what the open differences add up to. What the equality leaves over is `unexplained`. Before any file is reconciled, the whole balance counts as in transit, also before the ledger first reads the organization's mailbox at the rail.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `reconciliation.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `checkedAt` | string (date-time) | When the proof was read. |
| `closingBalance` | integer (int64) | The closing balance of the last reconciled file, in the minor unit of its currency; 0 before the first one. |
| `currency` | string | The currency, by its ISO 4217 code: always COP. |
| `file` | object | The last reconciled settlement file, which the proof stands on; null before the first one. |
| `file.cut` | string (date-time) | The end of the file's period: what the ledger recorded in 1100 from then on, adjustments apart, is in transit until reconciliation matches it or puts it in a difference. |
| `file.id` | string (uuid) | The settlement file's identifier. |
| `file.sequence` | integer (int32) | The file's number. |
| `file.settlementDate` | string (date) | The settlement date of the simulated rail the file closes. |
| `holds` | boolean | Whether the equality holds: true when `unexplained` is zero. |
| `inTransit` | integer (int64) | What the ledger recorded in 1100 from the file's cut on and reconciliation has not matched or put in a difference yet, adjustments apart, in the minor unit of its currency; before the first reconciled file, the whole balance. |
| `ledgerBalance` | integer (int64) | The balance of the rail clearing account (1100) in the ledger now, debits minus credits, in the minor unit of its currency. |
| `openAmount` | integer (int64) | What the open differences add up to, each with its sign, in the minor unit of its currency. |
| `openDifferences` | integer (int64) | How many differences of the organization are open. |
| `reconciled` | boolean | Whether a settlement file of the organization was reconciled; false before the first one, when the whole balance counts as in transit. |
| `unexplained` | integer (int64) | What the equality leaves over, in the minor unit of its currency: `ledgerBalance` minus `closingBalance` and `inTransit`, plus `openAmount`. Zero when the equality holds. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reconciliation/proof"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "reconciled": true,
  "file": {
    "id": "019ae000-0000-7000-8000-000000000115",
    "sequence": 3,
    "settlementDate": "2026-12-04",
    "cut": "2026-12-02T15:05:00Z"
  },
  "ledgerBalance": 46260000,
  "closingBalance": 54360000,
  "inTransit": -13500000,
  "openDifferences": 2,
  "openAmount": -5400000,
  "unexplained": 0,
  "holds": true,
  "currency": "COP",
  "checkedAt": "2026-12-02T15:17:35Z"
}
```

## `GET /api/v1/reconciliation/settlement-files`

**Lists the organization's settlement files**

Reads the settlement files the ledger took from the organization's mailbox at the simulated instant-payment rail, newest first, rejected ones included: what each states, where it stands and, once it is reconciled, what its reconciliation left on it.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `reconciliation.view`; a session or an API token | not read | by cursor |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `status` | query | string | Only the files in this status. `waiting_previous`: it waits for a file with the number before it that is not rejected and does not wait; `validated`: it passed its checks, opening where that file closed or at zero for the first, and waits to be reconciled; `rejected`: it could not be read or failed a check, as its `rejectionReason` says, is never applied and leaves its number to another file; `reconciled`: compared with the ledger. |
| `cursor` | query | string | The `nextCursor` of the previous page; left out for the first page. |
| `limit` | query | integer (int32) | The page size, from 1 to 200; 50 when left out. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The page's settlement files, newest first. |
| `items[].closingBalance` | integer (int64) | The closing balance the file states, in the minor unit of its currency, negative for a debit balance; null when the file could not be read. |
| `items[].creditCount` | integer (int32) | How many of its lines are credits, counted from its lines; null when the file could not be read. |
| `items[].creditSum` | integer (int64) | What its credit lines add up to, in the minor unit of its currency, counted from its lines; null when the file could not be read. |
| `items[].currency` | string | The currency, by its ISO 4217 code, as the file states it: COP unless the file was rejected; null when it could not be read. |
| `items[].debitCount` | integer (int32) | How many of its lines are debits, counted from its lines; null when the file could not be read. |
| `items[].debitSum` | integer (int64) | What its debit lines add up to, in the minor unit of its currency, counted from its lines; null when the file could not be read. |
| `items[].id` | string (uuid) | The settlement file's identifier. |
| `items[].lineCount` | integer (int32) | How many lines the file has, counted, not taken from the totals it states; null when the file could not be read. |
| `items[].messageId` | string | The message identifier the file carries; for a file that could not be read, the one its mailbox entry gave. |
| `items[].openingBalance` | integer (int64) | The opening balance the file states, in the minor unit of its currency, negative for a debit balance; null when the file could not be read. |
| `items[].periodFrom` | string (date-time) | The start of the file's period, as it states it; null when the file could not be read. |
| `items[].periodTo` | string (date-time) | The end of the file's period, its cut: the ledger compares the file with the lines of 1100 recorded before it. Null when the file could not be read. |
| `items[].photo` | object | What the file's reconciliation left on it; null until the file is reconciled. |
| `items[].photo.differencesOpened` | object | How many differences the file's reconciliation opened, keyed by type (such as `missing_in_ledger`); a type with none is left out, and the map is empty when none opened. |
| `items[].photo.inTransit` | integer (int64) | What was in transit when the file was reconciled: what the ledger had recorded in 1100 from the file's cut on and reconciliation had not matched or put in a difference yet, adjustments apart, in the minor unit of its currency. |
| `items[].photo.ledgerBalance` | integer (int64) | The balance of the rail clearing account (1100) in the ledger when the file was reconciled, debits minus credits, in the minor unit of its currency. |
| `items[].photo.matchedLines` | integer (int32) | How many of the file's lines matched the ledger when it was reconciled: lines that were the first of their operation in any file, whose operation had lines in the ledger and no open difference. |
| `items[].photo.openAmount` | integer (int64) | What the organization's open differences added up to when the file was reconciled, each with its sign, in the minor unit of its currency. |
| `items[].photo.unexplained` | integer (int64) | What the proof of balance left over when the file was reconciled, in the minor unit of its currency: zero when the equality held. |
| `items[].receivedAt` | string (date-time) | When the ledger took the file from the mailbox. |
| `items[].reconciledAt` | string (date-time) | When the file was reconciled; null until then. |
| `items[].rejectionReason` | string | Why the file was rejected, in English; null unless it is rejected. |
| `items[].sequence` | integer (int32) | The file's number, as it states it; the first file is 1. Null when the file could not be read. |
| `items[].settlementDate` | string (date) | The settlement date of the simulated instant-payment rail the file closes, the date of its closing balance; null when the file could not be read. |
| `items[].sha256` | string | The SHA-256 of the file's bytes, in lowercase hexadecimal: the digest of what the content download answers. |
| `items[].size` | integer (int32) | How many bytes the file has. |
| `items[].status` | string | Where the file stands. `waiting_previous`: it waits for a file with the number before it that is not rejected and does not wait; `validated`: it passed its checks, opening where that file closed, or at zero for the first, and waits to be reconciled; `rejected`: it could not be read or failed a check, as `rejectionReason` says, is never applied and leaves its number to another file; `reconciled`: compared with the ledger, as `photo` shows. |
| `items[].validatedAt` | string (date-time) | When the file was validated; null while it waits for the file before it, and for a rejected file. |
| `nextCursor` | string | The cursor of the next page, passed back as `cursor`; null on the last page. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reconciliation/settlement-files?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000115",
      "messageId": "0007dddddddddddddddddddddddddddd",
      "sequence": 3,
      "settlementDate": "2026-12-04",
      "periodFrom": "2026-12-02T15:05:00Z",
      "periodTo": "2026-12-02T15:05:00Z",
      "currency": "COP",
      "openingBalance": 52810000,
      "closingBalance": 54360000,
      "lineCount": 1,
      "creditCount": 1,
      "creditSum": 1550000,
      "debitCount": 0,
      "debitSum": 0,
      "sha256": "0005eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "size": 1662,
      "receivedAt": "2026-12-02T15:05:00Z",
      "status": "reconciled",
      "rejectionReason": null,
      "validatedAt": "2026-12-02T15:05:00Z",
      "reconciledAt": "2026-12-02T15:05:00Z",
      "photo": {
        "ledgerBalance": 57030000,
        "inTransit": 0,
        "openAmount": -2670000,
        "unexplained": 0,
        "matchedLines": 1,
        "differencesOpened": {}
      }
    },
    {
      "id": "019ae000-0000-7000-8000-000000000112",
      "messageId": "0006dddddddddddddddddddddddddddd",
      "sequence": 2,
      "settlementDate": "2026-12-03",
      "periodFrom": "2026-12-02T15:05:00Z",
      "periodTo": "2026-12-02T15:05:00Z",
      "currency": "COP",
      "openingBalance": 27780000,
      "closingBalance": 52810000,
      "lineCount": 6,
      "creditCount": 6,
      "creditSum": 25030000,
      "debitCount": 0,
      "debitSum": 0,
      "sha256": "0004eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "size": 3749,
      "receivedAt": "2026-12-02T15:05:00Z",
      "status": "reconciled",
      "rejectionReason": null,
      "validatedAt": "2026-12-02T15:05:00Z",
      "reconciledAt": "2026-12-02T15:05:00Z",
      "photo": {
        "ledgerBalance": 55830000,
        "inTransit": 0,
        "openAmount": -3020000,
        "unexplained": 0,
        "matchedLines": 3,
        "differencesOpened": {
          "duplicate": 1,
          "amount_mismatch": 1,
          "missing_in_rail": 2,
          "missing_in_ledger": 1
        }
      }
    }
  ],
  "nextCursor": "EXAMPLE-cursor-7"
}
```

## `GET /api/v1/reconciliation/settlement-files/{fileId}`

**Gets a settlement file with its lines, differences and mailbox entries**

Reads one settlement file of the organization with its lines and what reconciliation made of each, the differences found with it and the entries of the rail's mailbox that carried it.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `reconciliation.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `fileId` | path | string (uuid), required | The settlement file's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `differences` | object[] | The differences found with the file, newest first: the newest 1,000 at most. |
| `differences[].amount` | integer (int64) | What the difference lacks, in the minor unit of its currency, as an effect on the organization's position at the rail: what the file says minus what the ledger says, minus what approved adjustments added. Positive when the rail says there is more; never zero. |
| `differences[].cause` | string | What arrived to open a `late` difference; null for every other type. `rail`: a line of a file; `ledger`: a line the ledger recorded; `reversal`: a reversal the ledger recorded. |
| `differences[].closedAt` | string (date-time) | When the difference closed; null while it is open. |
| `differences[].closedHow` | string | How the difference closed; null while it is open. `adjusted`: an approved adjustment recorded its entry; `late`: something it lacked arrived later, in a file or in the ledger, and it closed on its own, the rest, if any, in a new difference; `reversed`: the reversal of its line of the ledger arrived, and it closed on its own. |
| `differences[].currency` | string | The currency, by its ISO 4217 code: always COP. |
| `differences[].dueAt` | string (date-time) | When what the difference lacks was due: the cut of a file, or when the ledger recorded the line that brought it after a cut. `lateByMs` counts from it. |
| `differences[].fileId` | string (uuid) | The settlement file the difference was found with: the file being reconciled, or the last one reconciled when what formed it arrived after that file's cut. |
| `differences[].id` | string (uuid) | The difference's identifier. |
| `differences[].lateByMs` | integer (int64) | How long what arrived took, in milliseconds from `dueAt`; null unless the difference closed `late` or `reversed`. |
| `differences[].openedAt` | string (date-time) | When the difference opened. |
| `differences[].reference` | string | The rail's reference of the operation: a transfer's transaction identifier at the simulated rail, or the identifier the organization gave a return; null for a line of the ledger without one. |
| `differences[].status` | string | Where the difference stands. `open`: waiting to be resolved; `closed`: resolved, as `closedHow` says. |
| `differences[].type` | string | The difference's type. `missing_in_ledger`: a line of a file that no line of the ledger answers; `missing_in_rail`: a line of the ledger, recorded before a file's cut, that no file carries and no reversal explains; `amount_mismatch`: the same reference and direction on both sides, with another amount; `duplicate`: a line of a file whose reference and direction an earlier line of a reconciled file carries; `late`: what was missing arrived after its adjustment was approved, and its entry undoes that adjustment. |
| `differences[].undoesDifferenceId` | string (uuid) | The difference whose approved adjustment a `late` difference's entry undoes; null for every other type. |
| `file` | object | The settlement file. |
| `file.closingBalance` | integer (int64) | The closing balance the file states, in the minor unit of its currency, negative for a debit balance; null when the file could not be read. |
| `file.creditCount` | integer (int32) | How many of its lines are credits, counted from its lines; null when the file could not be read. |
| `file.creditSum` | integer (int64) | What its credit lines add up to, in the minor unit of its currency, counted from its lines; null when the file could not be read. |
| `file.currency` | string | The currency, by its ISO 4217 code, as the file states it: COP unless the file was rejected; null when it could not be read. |
| `file.debitCount` | integer (int32) | How many of its lines are debits, counted from its lines; null when the file could not be read. |
| `file.debitSum` | integer (int64) | What its debit lines add up to, in the minor unit of its currency, counted from its lines; null when the file could not be read. |
| `file.id` | string (uuid) | The settlement file's identifier. |
| `file.lineCount` | integer (int32) | How many lines the file has, counted, not taken from the totals it states; null when the file could not be read. |
| `file.messageId` | string | The message identifier the file carries; for a file that could not be read, the one its mailbox entry gave. |
| `file.openingBalance` | integer (int64) | The opening balance the file states, in the minor unit of its currency, negative for a debit balance; null when the file could not be read. |
| `file.periodFrom` | string (date-time) | The start of the file's period, as it states it; null when the file could not be read. |
| `file.periodTo` | string (date-time) | The end of the file's period, its cut: the ledger compares the file with the lines of 1100 recorded before it. Null when the file could not be read. |
| `file.photo` | object | What the file's reconciliation left on it; null until the file is reconciled. |
| `file.photo.differencesOpened` | object | How many differences the file's reconciliation opened, keyed by type (such as `missing_in_ledger`); a type with none is left out, and the map is empty when none opened. |
| `file.photo.inTransit` | integer (int64) | What was in transit when the file was reconciled: what the ledger had recorded in 1100 from the file's cut on and reconciliation had not matched or put in a difference yet, adjustments apart, in the minor unit of its currency. |
| `file.photo.ledgerBalance` | integer (int64) | The balance of the rail clearing account (1100) in the ledger when the file was reconciled, debits minus credits, in the minor unit of its currency. |
| `file.photo.matchedLines` | integer (int32) | How many of the file's lines matched the ledger when it was reconciled: lines that were the first of their operation in any file, whose operation had lines in the ledger and no open difference. |
| `file.photo.openAmount` | integer (int64) | What the organization's open differences added up to when the file was reconciled, each with its sign, in the minor unit of its currency. |
| `file.photo.unexplained` | integer (int64) | What the proof of balance left over when the file was reconciled, in the minor unit of its currency: zero when the equality held. |
| `file.receivedAt` | string (date-time) | When the ledger took the file from the mailbox. |
| `file.reconciledAt` | string (date-time) | When the file was reconciled; null until then. |
| `file.rejectionReason` | string | Why the file was rejected, in English; null unless it is rejected. |
| `file.sequence` | integer (int32) | The file's number, as it states it; the first file is 1. Null when the file could not be read. |
| `file.settlementDate` | string (date) | The settlement date of the simulated instant-payment rail the file closes, the date of its closing balance; null when the file could not be read. |
| `file.sha256` | string | The SHA-256 of the file's bytes, in lowercase hexadecimal: the digest of what the content download answers. |
| `file.size` | integer (int32) | How many bytes the file has. |
| `file.status` | string | Where the file stands. `waiting_previous`: it waits for a file with the number before it that is not rejected and does not wait; `validated`: it passed its checks, opening where that file closed, or at zero for the first, and waits to be reconciled; `rejected`: it could not be read or failed a check, as `rejectionReason` says, is never applied and leaves its number to another file; `reconciled`: compared with the ledger, as `photo` shows. |
| `file.validatedAt` | string (date-time) | When the file was validated; null while it waits for the file before it, and for a rejected file. |
| `lines` | object[] | The file's lines, in the file's order, each with what reconciliation made of it. |
| `lines[].amount` | integer (int64) | The line's amount, in the minor unit of its currency; `direction` says which way it goes. |
| `lines[].bookedAt` | string (date-time) | When the simulated rail booked the line, as the file states it. |
| `lines[].direction` | string | Which way the line moves the organization's position at the simulated rail. `credit`: it adds to it; `debit`: it takes from it. |
| `lines[].endToEndId` | string | A transfer's end-to-end identifier, as the file carries it; null for a return, and when the file carries none. |
| `lines[].kind` | string | What the line is. `transfer`: a transfer the simulated rail settled; `return`: a return the organization sent, whole or a refund. |
| `lines[].lineNo` | integer (int32) | The line's number in the file, from 1, in the file's order. |
| `lines[].openDifferenceId` | string (uuid) | The open difference the line belongs to, if any, among the organization's newest 10,000 open differences: its operation's for a `primary` line, its own for a `duplicate` one. Null otherwise, until the file is reconciled, and always in a difference's `fileLine`. |
| `lines[].originalTransactionId` | string | The rail's transaction identifier of the transfer a return gives back; null for a transfer, and when the file carries none. |
| `lines[].reference` | string | What both sides know the operation by: the rail's transaction identifier of a transfer, or the identifier the organization gave a return. |
| `lines[].role` | string | What reconciliation made of the line; null until the file is reconciled, and always null in a difference's `fileLine`. `primary`: the first line of the reconciled files with its reference and direction; `duplicate`: a later one. |
| `lines[].settlementDate` | string (date) | The settlement date of the simulated rail the line settled on. |
| `receipts` | object[] | The entries of the rail's mailbox that carried the file, in the mailbox's order. |
| `receipts[].detail` | string | What the entry did, in English: null for `stored`; for `repeated`, that it had no effect. |
| `receipts[].mailboxSequence` | integer (int64) | The entry's number in the organization's mailbox at the simulated rail. |
| `receipts[].outcome` | string | What the entry was. `stored`: it brought the file, kept then for the first time, rejected or not; `repeated`: the same message with the same content again, with no effect. |
| `receipts[].receivedAt` | string (date-time) | When the ledger took the entry from the mailbox. |

**Errors**

Of its own: [`settlement-file-not-found`](../problems.md#settlement-file-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reconciliation/settlement-files/019ae000-0000-7000-8000-000000000112"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "file": {
    "id": "019ae000-0000-7000-8000-000000000112",
    "messageId": "0006dddddddddddddddddddddddddddd",
    "sequence": 2,
    "settlementDate": "2026-12-03",
    "periodFrom": "2026-12-02T15:05:00Z",
    "periodTo": "2026-12-02T15:05:00Z",
    "currency": "COP",
    "openingBalance": 27780000,
    "closingBalance": 52810000,
    "lineCount": 6,
    "creditCount": 6,
    "creditSum": 25030000,
    "debitCount": 0,
    "debitSum": 0,
    "sha256": "0004eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
    "size": 3749,
    "receivedAt": "2026-12-02T15:05:00Z",
    "status": "reconciled",
    "rejectionReason": null,
    "validatedAt": "2026-12-02T15:05:00Z",
    "reconciledAt": "2026-12-02T15:05:00Z",
    "photo": {
      "ledgerBalance": 55830000,
      "inTransit": 0,
      "openAmount": -3020000,
      "unexplained": 0,
      "matchedLines": 3,
      "differencesOpened": {
        "duplicate": 1,
        "amount_mismatch": 1,
        "missing_in_rail": 2,
        "missing_in_ledger": 1
      }
    }
  },
  "lines": [
    {
      "lineNo": 1,
      "direction": "credit",
      "kind": "transfer",
      "amount": 13200000,
      "reference": "019ae000-0000-7000-8000-000000000032",
      "endToEndId": "DEMOMKT0009",
      "originalTransactionId": null,
      "settlementDate": "2026-12-03",
      "bookedAt": "2026-12-02T15:05:00Z",
      "role": "primary",
      "openDifferenceId": null
    },
    {
      "lineNo": 2,
      "direction": "credit",
      "kind": "transfer",
      "amount": 2730000,
      "reference": "019ae000-0000-7000-8000-000000000114",
      "endToEndId": "DEMOMKT0010",
      "originalTransactionId": null,
      "settlementDate": "2026-12-03",
      "bookedAt": "2026-12-02T15:05:00Z",
      "role": "primary",
      "openDifferenceId": null
    },
    {
      "lineNo": 3,
      "direction": "credit",
      "kind": "transfer",
      "amount": 2730000,
      "reference": "019ae000-0000-7000-8000-000000000114",
      "endToEndId": "DEMOMKT0010",
      "originalTransactionId": null,
      "settlementDate": "2026-12-03",
      "bookedAt": "2026-12-02T15:05:00Z",
      "role": "duplicate",
      "openDifferenceId": "019ae000-0000-7000-8000-000000000104"
    }
  ],
  "differences": [
    {
      "id": "019ae000-0000-7000-8000-000000000110",
      "type": "missing_in_rail",
      "amount": -1550000,
      "currency": "COP",
      "reference": "019ae000-0000-7000-8000-000000000111",
      "fileId": "019ae000-0000-7000-8000-000000000112",
      "status": "closed",
      "closedHow": "late",
      "lateByMs": 2000,
      "cause": null,
      "undoesDifferenceId": null,
      "dueAt": "2026-12-02T15:05:00Z",
      "openedAt": "2026-12-02T15:05:00Z",
      "closedAt": "2026-12-02T15:05:00Z"
    },
    {
      "id": "019ae000-0000-7000-8000-000000000109",
      "type": "missing_in_rail",
      "amount": -6400000,
      "currency": "COP",
      "reference": "019ae000-0000-7000-8000-000000000113",
      "fileId": "019ae000-0000-7000-8000-000000000112",
      "status": "open",
      "closedHow": null,
      "lateByMs": null,
      "cause": null,
      "undoesDifferenceId": null,
      "dueAt": "2026-12-02T15:05:00Z",
      "openedAt": "2026-12-02T15:05:00Z",
      "closedAt": null
    },
    {
      "id": "019ae000-0000-7000-8000-000000000107",
      "type": "missing_in_ledger",
      "amount": 1000000,
      "currency": "COP",
      "reference": "019ae000-0000-7000-8000-000000000116",
      "fileId": "019ae000-0000-7000-8000-000000000112",
      "status": "open",
      "closedHow": null,
      "lateByMs": null,
      "cause": null,
      "undoesDifferenceId": null,
      "dueAt": "2026-12-02T15:05:00Z",
      "openedAt": "2026-12-02T15:05:00Z",
      "closedAt": null
    }
  ],
  "receipts": [
    {
      "mailboxSequence": 2,
      "outcome": "stored",
      "detail": null,
      "receivedAt": "2026-12-02T15:05:00Z"
    }
  ]
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/reconciliation.json) has them whole.

## `GET /api/v1/reconciliation/settlement-files/{fileId}/content`

**Downloads the bytes of a settlement file**

Answers the file's bytes exactly as the ledger took them from the simulated instant-payment rail, the same on every request, as an `application/xml` attachment named after its number and settlement date, such as `settlement-file-000002-20261128.xml`, or after its identifier when it could not be read. They are a camt.053.001.08 statement, unless the file could not be read. The `Repr-Digest` header carries their SHA-256 in Base64: the digest the file's `sha256` gives in hexadecimal.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `reconciliation.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `fileId` | path | string (uuid), required | The settlement file's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/xml`)

No body.

**Errors**

Of its own: [`settlement-file-not-found`](../problems.md#settlement-file-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reconciliation/settlement-files/019ae000-0000-7000-8000-000000000112/content"
```

```http
HTTP/1.1 200
Content-Type: application/xml

<?xml version="1.0" encoding="UTF-8"?><Document xmlns="urn:iso:std:iso:20022:tech:xsd:camt.053.001.08"><BkToCstmrStmt><GrpHdr><MsgId>0006dddddddddddddddddddddddddddd</MsgId><CreDtTm>2026-12-02T15:05:00Z</CreDtTm></GrpHdr><Stmt><Id>100002-20261210</Id><ElctrncSeqNb>2</ElctrncSeqNb><CreDtTm>2026-12-02T15:05:00Z</CreDtTm><FrToDt><FrDtTm>2026-12-02T15:05:00Z</FrDtTm><ToDtTm>2026-12-02T15:05:00Z</ToDtTm></FrToDt><Acct><Id><Othr><Id>100002</Id><SchmeNm><Prtry>SIMULATED-RAIL-PARTICIPANT</Prtry></SchmeNm></Othr></Id><Ccy>COP</Ccy><Svcr><FinInstnId><Othr><Id>SIMULATED-RAIL</Id></Othr></FinInstnId></Svcr></Acct><Bal><Tp><CdOrPrtry><Cd>OPBD</Cd></CdOrPrtry></Tp><Amt Ccy="COP">277800.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Dt><Dt>2026-12-03</Dt></Dt></Bal><Bal><Tp><CdOrPrtry><Cd>CLBD</Cd></CdOrPrtry></Tp><Amt Ccy="COP">528100.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Dt><Dt>2026-12-03</Dt></Dt></Bal><TxsSummry><TtlNtries><NbOfNtries>6</NbOfNtries><Sum>250300.00</Sum><TtlNetNtry><Amt>250300.00</Amt><CdtDbtInd>CRDT</CdtDbtInd></TtlNetNtry></TtlNtries><TtlCdtNtries><NbOfNtries>6</NbOfNtries><Sum>250300.00</Sum></TtlCdtNtries><TtlDbtNtries><NbOfNtries>0</NbOfNtries><Sum>0.00</Sum></TtlDbtNtries></TxsSummry><Ntry><NtryRef>1</NtryRef><Amt Ccy="COP">132000.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts><Cd>BOOK</Cd></Sts><BookgDt><DtTm>2026-12-02T15:05:00Z</DtTm></BookgDt><ValDt><Dt>2026-12-03</Dt></ValDt><BkTxCd><Prtry><Cd>TRANSFER</Cd><Issr>SIMULATED-RAIL</Issr></Prtry></BkTxCd><NtryDtls><TxDtls><Refs><EndToEndId>DEMOMKT0009</EndToEndId><TxId>019ae000-0000-7000-8000-000000000032</TxId></Refs></TxDtls></NtryDtls></Ntry><Ntry><NtryRef>2</NtryRef><Amt Ccy="COP">27300.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts><Cd>BOOK</Cd></Sts><BookgDt><DtTm>2026-12-02T15:05:00Z</DtTm></BookgDt><ValDt><Dt>2026-12-03</Dt></ValDt><BkTxCd><Prtry><Cd>TRANSFER</Cd><Issr>SIMULATED-RAIL</Issr></Prtry></BkTxCd><NtryDtls><TxDtls><Refs><EndToEndId>DEMOMKT0010</EndToEndId><TxId>019ae000-0000-7000-8000-000000000114</TxId></Refs></TxDtls></NtryDtls></Ntry><Ntry><NtryRef>3</NtryRef><Amt Ccy="COP">27300.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts><Cd>BOOK</Cd></Sts><BookgDt><DtTm>2026-12-02T15:05:00Z</DtTm></BookgDt><ValDt><Dt>2026-12-03</Dt></ValDt><BkTxCd><Prtry><Cd>TRANSFER</Cd><Issr>SIMULATED-RAIL</Issr></Prtry></BkTxCd><NtryDtls><TxDtls><Refs><EndToEndId>DEMOMKT0010</EndToEndId><TxId>019ae000-0000-7000-8000-000000000114</TxId></Refs></TxDtls></NtryDtls></Ntry><Ntry><NtryRef>4</NtryRef><Amt Ccy="COP">43800.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts><Cd>BOOK</Cd></Sts><BookgDt><DtTm>2026-12-02T15:05:00Z</DtTm></BookgDt><ValDt><Dt>2026-12-03</Dt></ValDt><BkTxCd><Prtry><Cd>TRANSFER</Cd><Issr>SIMULATED-RAIL</Issr></Prtry></BkTxCd><NtryDtls><TxDtls><Refs><EndToEndId>DEMOMKT0011</EndToEndId><TxId>019ae000-0000-7000-8000-000000000037</TxId></Refs></TxDtls></NtryDtls></Ntry><Ntry><NtryRef>5</NtryRef><Amt Ccy="COP">9900.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts><Cd>BOOK</Cd></Sts><BookgDt><DtTm>2026-12-02T15:05:00Z</DtTm></BookgDt><ValDt><Dt>2026-12-03</Dt></ValDt><BkTxCd><Prtry><Cd>TRANSFER</Cd><Issr>SIMULATED-RAIL</Issr></Prtry></BkTxCd><NtryDtls><TxDtls><Refs><EndToEndId>DEMOMKT0012</EndToEndId><TxId>019ae000-0000-7000-8000-000000000045</TxId></Refs></TxDtls></NtryDtls></Ntry><Ntry><NtryRef>6</NtryRef><Amt Ccy="COP">10000.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts><Cd>BOOK</Cd></Sts><BookgDt><DtTm>2026-12-02T15:05:00Z</DtTm></BookgDt><ValDt><Dt>2026-12-03</Dt></ValDt><BkTxCd><Prtry><Cd>TRANSFER</Cd><Issr>SIMULATED-RAIL</Issr></Prtry></BkTxCd><NtryDtls><TxDtls><Refs><EndToEndId>SIMPHANTOM2026121001</EndToEndId><TxId>019ae000-0000-7000-8000-000000000116</TxId></Refs></TxDtls></NtryDtls></Ntry></Stmt></BkToCstmrStmt></Document>
```
