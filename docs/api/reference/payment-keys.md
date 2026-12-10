# Payment keys

[Español](../../es/api/reference/payment-keys.md)

A wallet's keys at the simulated instant-payment rail, and its QR codes.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/wallets/{walletId}/payment-keys`](#get-apiv1walletswalletidpayment-keys) | Lists the payment keys of a wallet |
| [`POST /api/v1/wallets/{walletId}/payment-keys`](#post-apiv1walletswalletidpayment-keys) | Registers a payment key for a wallet |
| [`POST /api/v1/wallets/{walletId}/payment-keys/{keyId}/cancel`](#post-apiv1walletswalletidpayment-keyskeyidcancel) | Cancels a payment key of a wallet |
| [`GET /api/v1/wallets/{walletId}/payment-keys/{keyId}/qr-code`](#get-apiv1walletswalletidpayment-keyskeyidqr-code) | Generates the content of a QR code for an active payment key |

## `GET /api/v1/wallets/{walletId}/payment-keys`

**Lists the payment keys of a wallet**

Reads every payment key the wallet has had at the simulated instant-payment rail, whatever its status.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `keys.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `walletId` | path | string (uuid), required | The wallet's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The wallet's keys, newest first, whatever their status. |
| `items[].activatedAt` | string (date-time) | When the simulated rail registered the key; null for a pending or refused key. |
| `items[].cancelledAt` | string (date-time) | When the key was cancelled; null unless it is cancelled. |
| `items[].createdAt` | string (date-time) | When the key was created. |
| `items[].createdBy` | string (uuid) | Who registered the key: a member's or an API token's identifier. |
| `items[].createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `items[].id` | string (uuid) | The key's identifier. |
| `items[].refusal` | string | Why the simulated rail did not take the key; null unless it is refused. `taken`: the rail's directory gives it to another account; `no_answer`: the rail did not answer, and the key was taken out of its directory. |
| `items[].status` | string | Where the key stands. `pending`: the simulated rail is registering it; `active`: the ledger and the rail both have it, and only an active key receives payments; `cancelling`: the rail is taking it out of its directory, and no payment reaches it; `cancelled`: neither has it any more; `refused`: the rail did not take it, and `refusal` says why. |
| `items[].type` | string | The kind of key. `document`: the holder's identity document number; `mobile`: a mobile number, 10 digits that start with 3; `email`: an email address, in lower case; `alphanumeric`: @, up to ten letters or digits of the holder's name, and four random ones; `merchant_code`: 10 random digits, for a merchant's wallet only. |
| `items[].value` | string | The key's value; a `document` key's value is masked: four asterisks and its last characters (at most four, and never more than half). |
| `items[].walletId` | string (uuid) | The identifier of the wallet the key belongs to. |

**Errors**

Of its own: [`wallet-not-found`](../problems.md#wallet-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/wallets/019ae000-0000-7000-8000-000000000052/payment-keys"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000053",
      "walletId": "019ae000-0000-7000-8000-000000000052",
      "type": "merchant_code",
      "value": "9000000001",
      "status": "active",
      "createdAt": "2026-12-02T15:05:00Z",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person",
      "activatedAt": "2026-12-02T15:05:00Z",
      "cancelledAt": null,
      "refusal": null
    },
    {
      "id": "019ae000-0000-7000-8000-000000000054",
      "walletId": "019ae000-0000-7000-8000-000000000052",
      "type": "mobile",
      "value": "3995550201",
      "status": "active",
      "createdAt": "2026-12-02T15:05:00Z",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person",
      "activatedAt": "2026-12-02T15:05:00Z",
      "cancelledAt": null,
      "refusal": null
    }
  ]
}
```

## `POST /api/v1/wallets/{walletId}/payment-keys`

**Registers a payment key for a wallet**

Registers a key that names the wallet at the simulated instant-payment rail: in the ledger and in the rail's directory, or in neither. Only an active wallet in COP takes keys, and the organization's first key also enrolls it as a participant of the rail. The ledger writes the value of `document` (the holder's document), `alphanumeric` and `merchant_code` keys; `mobile` and `email` keys take the value given. When the rail gives the key to another account, the key ends refused; when the rail does not answer, the key stays pending, and the ledger later takes it out of the rail's directory and refuses it, unless a retry of the same request registers it first. Answers 201 with the key active.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `keys.manage`; a session or an API token | required | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `walletId` | path | string (uuid), required | The wallet's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string, required | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. Required: a request without it is answered 400 idempotency-key-required. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `type` | string, required | The kind of key to register; the ledger writes the value of `document`, `alphanumeric` and `merchant_code` keys itself. `document`: the holder's identity document number; `mobile`: a mobile number, 10 digits that start with 3; `email`: an email address, in lower case; `alphanumeric`: @, up to ten letters or digits of the holder's name, and four random ones; `merchant_code`: 10 random digits, for a merchant's wallet only. |
| `value` | string | The key's value, at most 254 characters: given for `mobile` and `email` keys, and left out for the others, whose value the ledger writes. A mobile number is 10 digits that start with 3, once spaces, parentheses, hyphens and a leading +57 are dropped; an email address is at most 64 characters, with one @ and a dot after it, and is kept in lower case. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `activatedAt` | string (date-time) | When the simulated rail registered the key; null for a pending or refused key. |
| `cancelledAt` | string (date-time) | When the key was cancelled; null unless it is cancelled. |
| `createdAt` | string (date-time) | When the key was created. |
| `createdBy` | string (uuid) | Who registered the key: a member's or an API token's identifier. |
| `createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `id` | string (uuid) | The key's identifier. |
| `refusal` | string | Why the simulated rail did not take the key; null unless it is refused. `taken`: the rail's directory gives it to another account; `no_answer`: the rail did not answer, and the key was taken out of its directory. |
| `status` | string | Where the key stands. `pending`: the simulated rail is registering it; `active`: the ledger and the rail both have it, and only an active key receives payments; `cancelling`: the rail is taking it out of its directory, and no payment reaches it; `cancelled`: neither has it any more; `refused`: the rail did not take it, and `refusal` says why. |
| `type` | string | The kind of key. `document`: the holder's identity document number; `mobile`: a mobile number, 10 digits that start with 3; `email`: an email address, in lower case; `alphanumeric`: @, up to ten letters or digits of the holder's name, and four random ones; `merchant_code`: 10 random digits, for a merchant's wallet only. |
| `value` | string | The key's value; a `document` key's value is masked: four asterisks and its last characters (at most four, and never more than half). |
| `walletId` | string (uuid) | The identifier of the wallet the key belongs to. |

**Errors**

Of its own: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`key-registration-in-progress`](../problems.md#key-registration-in-progress) (409), [`key-already-registered`](../problems.md#key-already-registered) (409), [`key-not-active`](../problems.md#key-not-active) (409), [`wallet-takes-no-keys`](../problems.md#wallet-takes-no-keys) (422), [`key-type-not-allowed`](../problems.md#key-type-not-allowed) (422), [`key-value-invalid`](../problems.md#key-value-invalid) (422), [`rail-unavailable`](../problems.md#rail-unavailable) (503); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Body, JSON, Credential, Write, Permission, Organization, Key required.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-key-0001' -H 'Content-Type: application/json' "$API/wallets/019ae000-0000-7000-8000-000000000052/payment-keys" \
  -d '{"type":"mobile","value":"3995550299"}'
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000055",
  "walletId": "019ae000-0000-7000-8000-000000000052",
  "type": "mobile",
  "value": "3995550299",
  "status": "active",
  "createdAt": "2026-12-02T15:14:05Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "activatedAt": "2026-12-02T15:14:05Z",
  "cancelledAt": null,
  "refusal": null
}
```

## `POST /api/v1/wallets/{walletId}/payment-keys/{keyId}/cancel`

**Cancels a payment key of a wallet**

Takes an active key out of use: from the moment it is cancelling no payment reaches it, and it is cancelled once the simulated instant-payment rail has taken it out of its directory. A cancelled key is answered as it is; for a key still cancelling, the rail is asked again. When the rail does not answer, the key stays cancelling until the ledger finishes the cancellation with the rail.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `keys.manage`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `walletId` | path | string (uuid), required | The wallet's identifier. |
| `keyId` | path | string (uuid), required | The key's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `activatedAt` | string (date-time) | When the simulated rail registered the key; null for a pending or refused key. |
| `cancelledAt` | string (date-time) | When the key was cancelled; null unless it is cancelled. |
| `createdAt` | string (date-time) | When the key was created. |
| `createdBy` | string (uuid) | Who registered the key: a member's or an API token's identifier. |
| `createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `id` | string (uuid) | The key's identifier. |
| `refusal` | string | Why the simulated rail did not take the key; null unless it is refused. `taken`: the rail's directory gives it to another account; `no_answer`: the rail did not answer, and the key was taken out of its directory. |
| `status` | string | Where the key stands. `pending`: the simulated rail is registering it; `active`: the ledger and the rail both have it, and only an active key receives payments; `cancelling`: the rail is taking it out of its directory, and no payment reaches it; `cancelled`: neither has it any more; `refused`: the rail did not take it, and `refusal` says why. |
| `type` | string | The kind of key. `document`: the holder's identity document number; `mobile`: a mobile number, 10 digits that start with 3; `email`: an email address, in lower case; `alphanumeric`: @, up to ten letters or digits of the holder's name, and four random ones; `merchant_code`: 10 random digits, for a merchant's wallet only. |
| `value` | string | The key's value; a `document` key's value is masked: four asterisks and its last characters (at most four, and never more than half). |
| `walletId` | string (uuid) | The identifier of the wallet the key belongs to. |

**Errors**

Of its own: [`key-not-found`](../problems.md#key-not-found) (404), [`key-not-active`](../problems.md#key-not-active) (409), [`rail-unavailable`](../problems.md#rail-unavailable) (503); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/wallets/019ae000-0000-7000-8000-000000000052/payment-keys/019ae000-0000-7000-8000-000000000055/cancel"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000055",
  "walletId": "019ae000-0000-7000-8000-000000000052",
  "type": "mobile",
  "value": "3995550299",
  "status": "cancelled",
  "createdAt": "2026-12-02T15:14:05Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "activatedAt": "2026-12-02T15:14:05Z",
  "cancelledAt": "2026-12-02T15:14:15Z",
  "refusal": null
}
```

## `GET /api/v1/wallets/{walletId}/payment-keys/{keyId}/qr-code`

**Generates the content of a QR code for an active payment key**

Answers JSON (application/json), not an image: `content` is the text to encode in a QR image, made of data objects that carry the key, the holder's name, a city and a merchant category, closed by a CRC-16 checksum. Without `amount` the code is static and the payer types the amount; with one it is dynamic and also carries the amount and a reference, which reaches the ledger with the payment. The key travels under an identifier of the simulator's own, so only the simulated instant-payment rail reads the code. Nothing is recorded.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `keys.manage`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `walletId` | path | string (uuid), required | The wallet's identifier. |
| `keyId` | path | string (uuid), required | The key's identifier. |
| `amount` | query | integer (int64) | The amount the payer pays, in the minor unit of its currency: from 1 to the most an instant payment takes, 1,211,000,000 (COP 12,110,000) by default. Left out, the code is static and the payer types the amount. |
| `reference` | query | string | The reference a dynamic code carries: 1 to 25 letters, digits or hyphens, only with `amount`. Left out, the ledger generates `QR-` and 8 characters. |
| `merchantCategory` | query | string | The merchant category the code carries: four digits; `0000` when left out. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `amount` | integer (int64) | The amount the payer pays, in the minor unit of its currency; null for a static code. |
| `content` | string | The text a QR image encodes, for the simulated rail only: data objects of a two-digit identifier, a two-digit length and a value, closed by a CRC-16 checksum (63). They carry the format (00, and 01: 11 static or 12 dynamic), the key under the simulator's own identifier (26), the category (52), the currency (53: 170), the amount in pesos with two decimals (54, dynamic only), the country (58: CO), the name (59), the city (60) and the reference (62, dynamic only). |
| `currency` | string | The currency, by its ISO 4217 code: always COP. |
| `keyId` | string (uuid) | The key's identifier. |
| `keyType` | string | The kind of key. `document`: the holder's identity document number; `mobile`: a mobile number, 10 digits that start with 3; `email`: an email address, in lower case; `alphanumeric`: @, up to ten letters or digits of the holder's name, and four random ones; `merchant_code`: 10 random digits, for a merchant's wallet only. |
| `keyValue` | string | The key's value, whole, as the code carries it: a `document` key's value is not masked here. |
| `kind` | string | Whether the code carries an amount. `dynamic`: the key, an amount and a reference; `static`: the key alone, and the payer types the amount. |
| `merchantCategory` | string | The merchant category the code carries: four digits, `0000` when none was asked for. |
| `merchantCity` | string | The city the code carries, in printable ASCII and at most 15 characters: Medellin unless the ledger is configured otherwise. |
| `merchantName` | string | The name the code carries: the wallet holder's name in printable ASCII without accents, cut to 25 characters, or `NA` when nothing is left. |
| `reference` | string | The reference the code carries to the ledger with the payment: the one asked for, or `QR-` and 8 generated characters; null for a static code. |

**Errors**

Of its own: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`key-not-found`](../problems.md#key-not-found) (404), [`key-not-active`](../problems.md#key-not-active) (409), [`payment-amount-out-of-range`](../problems.md#payment-amount-out-of-range) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/wallets/019ae000-0000-7000-8000-000000000052/payment-keys/019ae000-0000-7000-8000-000000000055/qr-code?amount=8500000&reference=PEDIDO-0042"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "kind": "dynamic",
  "content": "00020101021226360018SIM.PAYMENTSLEDGER02103995550299520400005303170540885000.005802CO5923Flores Demo Santa Elena6008Medellin62150511PEDIDO-00426304F2AD",
  "keyId": "019ae000-0000-7000-8000-000000000055",
  "keyType": "mobile",
  "keyValue": "3995550299",
  "amount": 8500000,
  "currency": "COP",
  "reference": "PEDIDO-0042",
  "merchantName": "Flores Demo Santa Elena",
  "merchantCity": "Medellin",
  "merchantCategory": "0000"
}
```
