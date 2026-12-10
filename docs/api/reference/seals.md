# Seals

[Español](../../es/api/reference/seals.md)

The sealed ledger: what waits for a seal, the chain and its check.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/seals`](#get-apiv1seals) | Lists the organization's seals |
| [`POST /api/v1/seals`](#post-apiv1seals) | Seals the entries that wait now |
| [`GET /api/v1/seals/status`](#get-apiv1sealsstatus) | Reads what waits for a seal and the head of the chain |
| [`GET /api/v1/seals/verification`](#get-apiv1sealsverification) | Verifies the organization's chain of seals |
| [`GET /api/v1/seals/{number}`](#get-apiv1sealsnumber) | Reads a seal with its entries |

## `GET /api/v1/seals`

**Lists the organization's seals**

Reads the organization's seals, each with its totals by currency and its fingerprints, without the identifiers of its entries.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `seals.view`; a session or an API token | not read | by number |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `before` | query | integer (int64) | Only the seals numbered below this one: the `nextBefore` of the previous page; left out for the first page. |
| `limit` | query | integer (int32) | The page size, from 1 to 200; 50 when left out. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The page's seals, newest first, without the identifiers of their entries. |
| `items[].entriesSha256` | string | The SHA-256 of the digests of the seal's entries, taken in identifier order, in hexadecimal. Each digest is the SHA-256 of the entry's fixed text form: every field and every line. |
| `items[].entryCount` | integer (int32) | How many entries the seal holds, from 1 to 5,000. |
| `items[].entryIds` | string (uuid)[] | The identifiers of the seal's entries, in identifier order. Only when one seal is read by its number; null in a list of seals and in the answer of sealing now. |
| `items[].firstEntryId` | string (uuid) | The identifier of the seal's first entry, in identifier order. |
| `items[].formatVersion` | integer (int32) | The version of the fixed text form of entries and seals that the fingerprints are computed over; 1 is the only version. |
| `items[].lastEntryId` | string (uuid) | The identifier of the seal's last entry, in identifier order. |
| `items[].lineCount` | integer (int32) | How many lines those entries have, at least two per entry. |
| `items[].number` | integer (int64) | The seal's number in the organization: consecutive, from 1. |
| `items[].previousSha256` | string | The `sha256` of the seal before, in hexadecimal; null for seal 1. |
| `items[].sealedAt` | string (date-time) | When the seal was made; never before the seal before it. |
| `items[].sealedBy` | string (uuid) | Who made the seal: a member's identifier, an API token's, or the nil UUID for the system's scheduled sealing. |
| `items[].sealedByKind` | string | The kind of actor that made the seal. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the system's scheduled sealing. |
| `items[].sha256` | string | The seal's chained fingerprint, in hexadecimal: the SHA-256 of the seal's fixed text form, which holds its fields, its totals, `entriesSha256` and `previousSha256`. |
| `items[].totals` | object[] | The seal's totals, one per currency its entries move, by currency code. |
| `items[].totals[].credits` | integer (int64) | What the credit lines of the seal's entries add up to in this currency, in the minor unit of its currency; always equal to `debits`. |
| `items[].totals[].currency` | string | The currency, by its ISO 4217 code. |
| `items[].totals[].debits` | integer (int64) | What the debit lines of the seal's entries add up to in this currency, in the minor unit of its currency. |
| `nextBefore` | integer (int64) | The `number` of the page's last seal, passed back as `before` for the next page; null on the last page. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/seals?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "number": 2,
      "formatVersion": 1,
      "sealedAt": "2026-12-02T15:18:40Z",
      "sealedBy": "019ae000-0000-7000-8000-000000000003",
      "sealedByKind": "token",
      "entryCount": 12,
      "lineCount": 26,
      "firstEntryId": "019ae000-0000-7000-8000-000000000030",
      "lastEntryId": "019ae000-0000-7000-8000-000000000105",
      "totals": [
        {
          "currency": "COP",
          "debits": 126930000,
          "credits": 126930000
        }
      ],
      "entriesSha256": "0006eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "previousSha256": "0007eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "sha256": "0008eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "entryIds": null
    },
    {
      "number": 1,
      "formatVersion": 1,
      "sealedAt": "2026-12-02T15:05:00Z",
      "sealedBy": "019ac7a0-0000-7000-8000-000000000101",
      "sealedByKind": "person",
      "entryCount": 31,
      "lineCount": 136,
      "firstEntryId": "019ae000-0000-7000-8000-000000000158",
      "lastEntryId": "019ae000-0000-7000-8000-000000000031",
      "totals": [
        {
          "currency": "COP",
          "debits": 3826381595,
          "credits": 3826381595
        }
      ],
      "entriesSha256": "0009eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "previousSha256": null,
      "sha256": "0007eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "entryIds": null
    }
  ],
  "nextBefore": null
}
```

## `POST /api/v1/seals`

**Seals the entries that wait now**

Seals the organization's entries that no seal holds yet, oldest identifier first, without waiting for the scheduled sealing. Each seal is made in a transaction of its own and holds at most the configured number of entries (1,000 unless configured otherwise); one call makes at most 50 seals. When nothing waits, it makes none. It takes no lock that a payment, a payout or an entry waits for.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `seals.manage`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `created` | object[] | The seals this call made, oldest first, without the identifiers of their entries; empty when nothing waited. |
| `created[].entriesSha256` | string | The SHA-256 of the digests of the seal's entries, taken in identifier order, in hexadecimal. Each digest is the SHA-256 of the entry's fixed text form: every field and every line. |
| `created[].entryCount` | integer (int32) | How many entries the seal holds, from 1 to 5,000. |
| `created[].entryIds` | string (uuid)[] | The identifiers of the seal's entries, in identifier order. Only when one seal is read by its number; null in a list of seals and in the answer of sealing now. |
| `created[].firstEntryId` | string (uuid) | The identifier of the seal's first entry, in identifier order. |
| `created[].formatVersion` | integer (int32) | The version of the fixed text form of entries and seals that the fingerprints are computed over; 1 is the only version. |
| `created[].lastEntryId` | string (uuid) | The identifier of the seal's last entry, in identifier order. |
| `created[].lineCount` | integer (int32) | How many lines those entries have, at least two per entry. |
| `created[].number` | integer (int64) | The seal's number in the organization: consecutive, from 1. |
| `created[].previousSha256` | string | The `sha256` of the seal before, in hexadecimal; null for seal 1. |
| `created[].sealedAt` | string (date-time) | When the seal was made; never before the seal before it. |
| `created[].sealedBy` | string (uuid) | Who made the seal: a member's identifier, an API token's, or the nil UUID for the system's scheduled sealing. |
| `created[].sealedByKind` | string | The kind of actor that made the seal. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the system's scheduled sealing. |
| `created[].sha256` | string | The seal's chained fingerprint, in hexadecimal: the SHA-256 of the seal's fixed text form, which holds its fields, its totals, `entriesSha256` and `previousSha256`. |
| `created[].totals` | object[] | The seal's totals, one per currency its entries move, by currency code. |
| `created[].totals[].credits` | integer (int64) | What the credit lines of the seal's entries add up to in this currency, in the minor unit of its currency; always equal to `debits`. |
| `created[].totals[].currency` | string | The currency, by its ISO 4217 code. |
| `created[].totals[].debits` | integer (int64) | What the debit lines of the seal's entries add up to in this currency, in the minor unit of its currency. |
| `waitingEntries` | integer (int64) | How many of the organization's entries still wait for a seal after this call. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/seals"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "created": [
    {
      "number": 2,
      "formatVersion": 1,
      "sealedAt": "2026-12-02T15:18:40Z",
      "sealedBy": "019ae000-0000-7000-8000-000000000003",
      "sealedByKind": "token",
      "entryCount": 12,
      "lineCount": 26,
      "firstEntryId": "019ae000-0000-7000-8000-000000000030",
      "lastEntryId": "019ae000-0000-7000-8000-000000000105",
      "totals": [
        {
          "currency": "COP",
          "debits": 126930000,
          "credits": 126930000
        }
      ],
      "entriesSha256": "0006eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "previousSha256": "0007eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "sha256": "0008eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "entryIds": null
    }
  ],
  "waitingEntries": 0
}
```

## `GET /api/v1/seals/status`

**Reads what waits for a seal and the head of the chain**

Reads how many of the organization's entries no seal holds yet and how long the oldest of them has waited, with the number, the instant and the fingerprint of the last seal. It seals nothing.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `seals.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `checkedAt` | string (date-time) | When these figures were read. |
| `lastNumber` | integer (int64) | The number of the organization's last seal; 0 before the first seal. |
| `lastSealedAt` | string (date-time) | When the last seal was made; null before the first seal. |
| `lastSha256` | string | The last seal's chained fingerprint, in hexadecimal; null before the first seal. |
| `oldestWaitingAt` | string (date-time) | When the oldest of those entries was recorded; null when no entry waits. |
| `oldestWaitingSeconds` | integer (int64) | How long the oldest of those entries has waited, in whole seconds, never below 0; null when no entry waits. |
| `waitingEntries` | integer (int64) | How many of the organization's entries no seal holds yet. |
| `waitingLines` | integer (int64) | How many lines those entries have. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/seals/status"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "waitingEntries": 12,
  "waitingLines": 26,
  "oldestWaitingAt": "2026-12-02T15:12:55Z",
  "oldestWaitingSeconds": 340,
  "lastNumber": 1,
  "lastSealedAt": "2026-12-02T15:05:00Z",
  "lastSha256": "0007eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
  "checkedAt": "2026-12-02T15:18:35Z"
}
```

## `GET /api/v1/seals/verification`

**Verifies the organization's chain of seals**

Recomputes every seal of the organization, in one snapshot, from its entries as they are now: each entry's digest, each seal's fingerprints, the numbers and links of the chain, the totals, and which entries the ledger places in each seal. The answer says whether the chain is intact, what does not match, the entries sealed late, and what waits for a seal. It changes nothing. It finds a sealed entry that no longer matches its seal; it does not prevent the change, it is no digital signature, and it does not detect a rewrite of the whole chain.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `seals.manage`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `entries` | integer (int64) | How many of the entries the seals list are still in the ledger. |
| `firstMismatch` | object | The first finding of `mismatches`; null when the chain is intact. |
| `firstMismatch.detail` | string | The finding, in an English sentence. |
| `firstMismatch.entryId` | string (uuid) | The entry the finding is about; null when it is about the seal itself. |
| `firstMismatch.problem` | string | What does not match. `seal_altered`: the seal's own fields, or the digests it keeps of its entries, no longer give its fingerprints, or it names a version of the text form that this version does not know; `chain_broken`: the seal does not name the fingerprint of the seal before it, or seals are missing before it; `entry_changed`: an entry is not as it was sealed; `entry_missing`: an entry of the seal is no longer in the ledger; `entry_extra`: the ledger places an entry in the seal that the seal does not list; `entry_unplaced`: the seal lists an entry that the ledger no longer places in it; `totals_changed`: what the seal's entries move is not what the seal kept; `head_mismatch`: the organization's chain names another last seal or fingerprint than the last seal kept. |
| `firstMismatch.sealNumber` | integer (int64) | The number of the seal the finding is about; for `head_mismatch`, the number of the last seal kept, 0 when there is none. |
| `intact` | boolean | Whether every seal matches its entries and the chain: true when `mismatches` is empty. Warnings do not make it false. |
| `lastNumber` | integer (int64) | The number of the last seal kept; null when the organization has no seal. |
| `lastSha256` | string | The chained fingerprint of the last seal kept, in hexadecimal; null when the organization has no seal. |
| `lines` | integer (int64) | How many lines those entries have now. |
| `mismatches` | object[] | The findings, in the order of the seals, at most 100; empty when the chain is intact. |
| `mismatches[].detail` | string | The finding, in an English sentence. |
| `mismatches[].entryId` | string (uuid) | The entry the finding is about; null when it is about the seal itself. |
| `mismatches[].problem` | string | What does not match. `seal_altered`: the seal's own fields, or the digests it keeps of its entries, no longer give its fingerprints, or it names a version of the text form that this version does not know; `chain_broken`: the seal does not name the fingerprint of the seal before it, or seals are missing before it; `entry_changed`: an entry is not as it was sealed; `entry_missing`: an entry of the seal is no longer in the ledger; `entry_extra`: the ledger places an entry in the seal that the seal does not list; `entry_unplaced`: the seal lists an entry that the ledger no longer places in it; `totals_changed`: what the seal's entries move is not what the seal kept; `head_mismatch`: the organization's chain names another last seal or fingerprint than the last seal kept. |
| `mismatches[].sealNumber` | integer (int64) | The number of the seal the finding is about; for `head_mismatch`, the number of the last seal kept, 0 when there is none. |
| `organizationId` | string (uuid) | The organization's identifier. |
| `seals` | integer (int64) | How many seals the organization has. |
| `verifiedAt` | string (date-time) | When the verification ended. |
| `waiting` | object | What waits for a seal, read in the same snapshot. |
| `waiting.entries` | integer (int64) | How many of the organization's entries no seal holds yet. |
| `waiting.lines` | integer (int64) | How many lines those entries have. |
| `waiting.oldestRecordedAt` | string (date-time) | When the oldest of those entries was recorded; null when no entry waits. |
| `warnings` | object[] | The entries sealed late, in the order of the seals, at most 100. They do not break the chain. |
| `warnings[].entryId` | string (uuid) | The late entry's identifier. |
| `warnings[].previousSealedAt` | string (date-time) | When the previous seal was made. |
| `warnings[].problem` | string | Always `late_entry`: the entry was recorded more than a margin (1 minute unless configured otherwise) before the previous seal was made, which did not take it. |
| `warnings[].recordedAt` | string (date-time) | When the entry was recorded. |
| `warnings[].sealNumber` | integer (int64) | The number of the seal that holds the entry. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/seals/verification"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "organizationId": "019ae000-0000-7000-8000-000000000029",
  "verifiedAt": "2026-12-02T15:18:55Z",
  "intact": true,
  "seals": 2,
  "entries": 43,
  "lines": 162,
  "lastNumber": 2,
  "lastSha256": "0008eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
  "firstMismatch": null,
  "mismatches": [],
  "warnings": [],
  "waiting": {
    "entries": 0,
    "lines": 0,
    "oldestRecordedAt": null
  }
}
```

## `GET /api/v1/seals/{number}`

**Reads a seal with its entries**

Reads one seal of the organization by its number, with its totals, its fingerprints and the identifiers of its entries.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `seals.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `number` | path | integer (int64), required | The seal's number in the organization, from 1. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `entriesSha256` | string | The SHA-256 of the digests of the seal's entries, taken in identifier order, in hexadecimal. Each digest is the SHA-256 of the entry's fixed text form: every field and every line. |
| `entryCount` | integer (int32) | How many entries the seal holds, from 1 to 5,000. |
| `entryIds` | string (uuid)[] | The identifiers of the seal's entries, in identifier order. Only when one seal is read by its number; null in a list of seals and in the answer of sealing now. |
| `firstEntryId` | string (uuid) | The identifier of the seal's first entry, in identifier order. |
| `formatVersion` | integer (int32) | The version of the fixed text form of entries and seals that the fingerprints are computed over; 1 is the only version. |
| `lastEntryId` | string (uuid) | The identifier of the seal's last entry, in identifier order. |
| `lineCount` | integer (int32) | How many lines those entries have, at least two per entry. |
| `number` | integer (int64) | The seal's number in the organization: consecutive, from 1. |
| `previousSha256` | string | The `sha256` of the seal before, in hexadecimal; null for seal 1. |
| `sealedAt` | string (date-time) | When the seal was made; never before the seal before it. |
| `sealedBy` | string (uuid) | Who made the seal: a member's identifier, an API token's, or the nil UUID for the system's scheduled sealing. |
| `sealedByKind` | string | The kind of actor that made the seal. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the system's scheduled sealing. |
| `sha256` | string | The seal's chained fingerprint, in hexadecimal: the SHA-256 of the seal's fixed text form, which holds its fields, its totals, `entriesSha256` and `previousSha256`. |
| `totals` | object[] | The seal's totals, one per currency its entries move, by currency code. |
| `totals[].credits` | integer (int64) | What the credit lines of the seal's entries add up to in this currency, in the minor unit of its currency; always equal to `debits`. |
| `totals[].currency` | string | The currency, by its ISO 4217 code. |
| `totals[].debits` | integer (int64) | What the debit lines of the seal's entries add up to in this currency, in the minor unit of its currency. |

**Errors**

Of its own: [`seal-not-found`](../problems.md#seal-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/seals/2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "number": 2,
  "formatVersion": 1,
  "sealedAt": "2026-12-02T15:18:40Z",
  "sealedBy": "019ae000-0000-7000-8000-000000000003",
  "sealedByKind": "token",
  "entryCount": 12,
  "lineCount": 26,
  "firstEntryId": "019ae000-0000-7000-8000-000000000030",
  "lastEntryId": "019ae000-0000-7000-8000-000000000105",
  "totals": [
    {
      "currency": "COP",
      "debits": 126930000,
      "credits": 126930000
    }
  ],
  "entriesSha256": "0006eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
  "previousSha256": "0007eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
  "sha256": "0008eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
  "entryIds": [
    "019ae000-0000-7000-8000-000000000030",
    "019ae000-0000-7000-8000-000000000040",
    "019ae000-0000-7000-8000-000000000047"
  ]
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/seals.json) has them whole.
