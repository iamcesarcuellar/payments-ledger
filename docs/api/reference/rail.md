# Rail

[Español](../../es/api/reference/rail.md)

Called by the simulated instant-payment rail, each message signed by a participant.

| Operation | Summary |
| --- | --- |
| [`POST /rail/v1/status-reports`](#post-railv1status-reports) | Applies the simulated rail's settlement notice of a delivered transfer |
| [`POST /rail/v1/transfers`](#post-railv1transfers) | Receives and decides a transfer that the simulated rail delivers |

## `POST /rail/v1/status-reports`

**Applies the simulated rail's settlement notice of a delivered transfer**

Takes a pacs.002.001.10 in application/xml about one transaction the ledger accepted (OrgnlTxId): TxSts ACSC when the rail settled it, or RJCT with its reason in StsRsnInf/Rsn/Cd when it did not. ACSC records one entry that debits the rail's clearing account (1100) and credits the wallet, takes the merchant's charges from it into 4100, 2400 and 2500, and leaves the payment completed, its net held apart while a release schedule keeps it; a closed wallet's money goes to 2600 instead, and the payment is unapplied. RJCT leaves the payment failed with the rail's reason, or MS03 for a code the ledger does not know. A notice that agrees with how the payment already ended changes nothing. Answers 204 with no body once applied, and a refusal with application/problem+json.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| none; the simulated rail, signed | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Rail-Participant` | header | string, required | The participant of the ledger the message is for: six digits. |
| `Rail-Timestamp` | header | string, required | When the message was signed, in Unix seconds; refused outside a window of 30 seconds. |
| `Rail-Signature` | header | string, required | v1= and the URL-safe Base64 of HMAC-SHA256, with the participant's shared secret, over rail-v1, the participant, the timestamp, the method, the path and the hexadecimal SHA-256 of the body, one per line. Answers carry the same headers, signed over rail-v1-response, the participant, their timestamp, the HTTP status, the request's signature and the SHA-256 of their body. |

**Request body** (`application/xml`, required)

No body.

**Response** (`204`)

No body.

**Errors**

Of its own: [`rail-signature-invalid`](../problems.md#rail-signature-invalid) (401), [`rail-message-rejected`](../problems.md#rail-message-rejected) (409), [`account-closed`](../problems.md#account-closed) (422), [`rail-message-invalid`](../problems.md#rail-message-invalid) (400); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, Body.

**No call that works is recorded**: Only the simulated instant-payment rail calls it, with an ISO 20022 message signed by one of its participants; the example is an unsigned message, refused.

**Example: `rail-signature-invalid`**

```sh
curl -s -X POST -H 'Content-Type: application/xml' "http://127.0.0.1:8700/rail/v1/status-reports" \
  --data-binary @- <<'XML'
<?xml version="1.0" encoding="UTF-8"?><Document xmlns="urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08"/>
XML
```

```http
HTTP/1.1 401
Content-Type: application/problem+json

{
  "detail": "The message carries no valid signature of a participant of this ledger, or it is older than the signature window allows.",
  "status": 401,
  "title": "Signature not valid",
  "type": "https://github.com/iamcesarcuellar/payments-ledger/blob/main/docs/api/problems.md#rail-signature-invalid"
}
```

## `POST /rail/v1/transfers`

**Receives and decides a transfer that the simulated rail delivers**

Takes a pacs.008.001.08 of one transaction in application/xml, with its message and transaction identifiers and its amount, whose creditor agent is the participant the message is for. The ledger decides it at once and moves no money: rejected with AM03 when the currency is not COP, AM02 when the amount cannot be read, is not positive or is over the limit of an instant payment, AC03 when the key is not an active key of the organization's wallets or the creditor account is not that wallet's, AC04 when the wallet is closed, and accepted otherwise. The same transaction again gets the same decision, and its identifier with other content gets AM05; neither changes anything. Answers with a pacs.002.001.10 in application/xml, TxSts ACCP or RJCT with the reason in StsRsnInf/Rsn/Cd, and a refusal with application/problem+json. The money is credited only once the rail reports the transfer settled: in its settlement notice (POST /rail/v1/status-reports) or in its answer when the ledger asks about it.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| none; the simulated rail, signed | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Rail-Participant` | header | string, required | The participant of the ledger the message is for: six digits. |
| `Rail-Timestamp` | header | string, required | When the message was signed, in Unix seconds; refused outside a window of 30 seconds. |
| `Rail-Signature` | header | string, required | v1= and the URL-safe Base64 of HMAC-SHA256, with the participant's shared secret, over rail-v1, the participant, the timestamp, the method, the path and the hexadecimal SHA-256 of the body, one per line. Answers carry the same headers, signed over rail-v1-response, the participant, their timestamp, the HTTP status, the request's signature and the SHA-256 of their body. |

**Request body** (`application/xml`, required)

No body.

**Response** (`200`, `application/xml`)

No body.

**Errors**

Of its own: [`rail-signature-invalid`](../problems.md#rail-signature-invalid) (401), [`rail-message-invalid`](../problems.md#rail-message-invalid) (400); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, Body.

**No call that works is recorded**: Only the simulated instant-payment rail calls it, with an ISO 20022 message signed by one of its participants; the example is an unsigned message, refused.

**Example: `rail-signature-invalid`**

```sh
curl -s -X POST -H 'Content-Type: application/xml' "http://127.0.0.1:8700/rail/v1/transfers" \
  --data-binary @- <<'XML'
<?xml version="1.0" encoding="UTF-8"?><Document xmlns="urn:iso:std:iso:20022:tech:xsd:pacs.008.001.08"/>
XML
```

```http
HTTP/1.1 401
Content-Type: application/problem+json

{
  "detail": "The message carries no valid signature of a participant of this ledger, or it is older than the signature window allows.",
  "status": 401,
  "title": "Signature not valid",
  "type": "https://github.com/iamcesarcuellar/payments-ledger/blob/main/docs/api/problems.md#rail-signature-invalid"
}
```
