# Pricing

[Español](../../es/api/reference/pricing.md)

Fees, VAT, withholdings and the release schedule, the organization's and each merchant's.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/pricing`](#get-apiv1pricing) | Reads the organization's prices with their history |
| [`POST /api/v1/pricing/agent`](#post-apiv1pricingagent) | Sets a new version of the withholding agent's details |
| [`POST /api/v1/pricing/fee`](#post-apiv1pricingfee) | Sets a new version of the organization's fee |
| [`POST /api/v1/pricing/release`](#post-apiv1pricingrelease) | Sets a new version of the organization's release delay |
| [`POST /api/v1/pricing/vat`](#post-apiv1pricingvat) | Sets a new version of the VAT rate on the fee |
| [`POST /api/v1/pricing/withholdings`](#post-apiv1pricingwithholdings) | Creates a withholding rule |
| [`POST /api/v1/pricing/withholdings/{ruleId}/versions`](#post-apiv1pricingwithholdingsruleidversions) | Sets a new version of a withholding rule |
| [`GET /api/v1/wallets/{walletId}/pricing`](#get-apiv1walletswalletidpricing) | Reads a merchant's price exceptions and what applies now |
| [`POST /api/v1/wallets/{walletId}/pricing/fee`](#post-apiv1walletswalletidpricingfee) | Sets a new version of a merchant's fee exception |
| [`POST /api/v1/wallets/{walletId}/pricing/release`](#post-apiv1walletswalletidpricingrelease) | Sets a new version of a merchant's release delay |

## `GET /api/v1/pricing`

**Reads the organization's prices with their history**

Reads every price of the organization, each with the version in force and every version: the fee merchants pay on incoming payments of the simulated instant-payment rail, the VAT rate on the fee, the withholding rules with their limits, the release delay of merchants' money, and the organization's details as withholding agent. A merchant's own exceptions are read through `GET /api/v1/wallets/{walletId}/pricing`.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `pricing.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `agent` | object | The organization's details as withholding agent, with their history. |
| `agent.current` | object | The version in force: the latest; null when there was never one. |
| `agent.current.address` | string | The organization's address. |
| `agent.current.city` | string | The city of the address. |
| `agent.current.createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `agent.current.createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `agent.current.effectiveFrom` | string (date-time) | When the version takes effect; a withholding summary carries the version in force when it is made. |
| `agent.current.id` | string (uuid) | The version's identifier. |
| `agent.current.legalName` | string | The organization's legal name. |
| `agent.current.nit` | string | The organization's NIT: the digits, a hyphen and the check digit. |
| `agent.versions` | object[] | Every version, newest first. |
| `agent.versions[].address` | string | The organization's address. |
| `agent.versions[].city` | string | The city of the address. |
| `agent.versions[].createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `agent.versions[].createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `agent.versions[].effectiveFrom` | string (date-time) | When the version takes effect; a withholding summary carries the version in force when it is made. |
| `agent.versions[].id` | string (uuid) | The version's identifier. |
| `agent.versions[].legalName` | string | The organization's legal name. |
| `agent.versions[].nit` | string | The organization's NIT: the digits, a hyphen and the check digit. |
| `fee` | object | The organization's fee on the rail's incoming payments, with its history. |
| `fee.current` | object | The version in force: the latest; null when there was never one. |
| `fee.current.createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `fee.current.createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `fee.current.currency` | string | The currency, by its ISO 4217 code: always COP. |
| `fee.current.effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `fee.current.enabled` | boolean | Whether the version sets a fee. False ends it: for the organization's fee, merchants without an exception that is on pay none; for an exception, the organization's fee, if it is on, applies to the merchant again. |
| `fee.current.fixedAmount` | integer (int64) | The fee's fixed part, added to what the rate gives, in the minor unit of its currency; null when `enabled` is false. |
| `fee.current.id` | string (uuid) | The version's identifier. |
| `fee.current.maximumAmount` | integer (int64) | What the fee is lowered to when the rate and the fixed part give more, in the minor unit of its currency; null when there is none. |
| `fee.current.minimumAmount` | integer (int64) | What the fee is raised to when the rate and the fixed part give less, in the minor unit of its currency; null when there is none. |
| `fee.current.rail` | string | The rail the fee is for. `instant`: the simulated instant-payment rail. |
| `fee.current.rate` | integer (int32) | The fee's rate of the payment's amount, in thousandths of a percent (1200 is 1.2 %); null when `enabled` is false. |
| `fee.current.walletId` | string (uuid) | The identifier of the merchant's wallet, for a merchant's exception; null for the organization's fee. |
| `fee.versions` | object[] | Every version, newest first. |
| `fee.versions[].createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `fee.versions[].createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `fee.versions[].currency` | string | The currency, by its ISO 4217 code: always COP. |
| `fee.versions[].effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `fee.versions[].enabled` | boolean | Whether the version sets a fee. False ends it: for the organization's fee, merchants without an exception that is on pay none; for an exception, the organization's fee, if it is on, applies to the merchant again. |
| `fee.versions[].fixedAmount` | integer (int64) | The fee's fixed part, added to what the rate gives, in the minor unit of its currency; null when `enabled` is false. |
| `fee.versions[].id` | string (uuid) | The version's identifier. |
| `fee.versions[].maximumAmount` | integer (int64) | What the fee is lowered to when the rate and the fixed part give more, in the minor unit of its currency; null when there is none. |
| `fee.versions[].minimumAmount` | integer (int64) | What the fee is raised to when the rate and the fixed part give less, in the minor unit of its currency; null when there is none. |
| `fee.versions[].rail` | string | The rail the fee is for. `instant`: the simulated instant-payment rail. |
| `fee.versions[].rate` | integer (int32) | The fee's rate of the payment's amount, in thousandths of a percent (1200 is 1.2 %); null when `enabled` is false. |
| `fee.versions[].walletId` | string (uuid) | The identifier of the merchant's wallet, for a merchant's exception; null for the organization's fee. |
| `rail` | string | The rail of `fee`. `instant`: the simulated instant-payment rail. |
| `release` | object | The organization's release delay of merchants' money, with its history. |
| `release.current` | object | The version in force: the latest; null when there was never one. |
| `release.current.createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `release.current.createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `release.current.delaySeconds` | integer (int32) | How long a merchant's money from a payment stays set apart after the payment is credited, in seconds: 0 for available at once, or from 60 to 2,592,000 (one minute to 30 days). Null when `enabled` is false. |
| `release.current.effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `release.current.enabled` | boolean | Whether the version sets a delay. Always true for the organization's; false ends a merchant's exception, and the organization's delay applies again. |
| `release.current.id` | string (uuid) | The version's identifier. |
| `release.current.walletId` | string (uuid) | The identifier of the merchant's wallet, for a merchant's exception; null for the organization's delay. |
| `release.versions` | object[] | Every version, newest first. |
| `release.versions[].createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `release.versions[].createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `release.versions[].delaySeconds` | integer (int32) | How long a merchant's money from a payment stays set apart after the payment is credited, in seconds: 0 for available at once, or from 60 to 2,592,000 (one minute to 30 days). Null when `enabled` is false. |
| `release.versions[].effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `release.versions[].enabled` | boolean | Whether the version sets a delay. Always true for the organization's; false ends a merchant's exception, and the organization's delay applies again. |
| `release.versions[].id` | string (uuid) | The version's identifier. |
| `release.versions[].walletId` | string (uuid) | The identifier of the merchant's wallet, for a merchant's exception; null for the organization's delay. |
| `vat` | object | The VAT rate on the fee, with its history. |
| `vat.current` | object | The version in force: the latest; null when there was never one. |
| `vat.current.createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `vat.current.createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `vat.current.effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `vat.current.id` | string (uuid) | The version's identifier. |
| `vat.current.rate` | integer (int32) | The VAT rate on the fee, in thousandths of a percent (1200 is 1.2 %). |
| `vat.versions` | object[] | Every version, newest first. |
| `vat.versions[].createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `vat.versions[].createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `vat.versions[].effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `vat.versions[].id` | string (uuid) | The version's identifier. |
| `vat.versions[].rate` | integer (int32) | The VAT rate on the fee, in thousandths of a percent (1200 is 1.2 %). |
| `withholdings` | object | The withholding rules, with their limits. |
| `withholdings.enabledCount` | integer (int32) | How many rules are on, by their versions in force. |
| `withholdings.enabledRate` | integer (int32) | What the rates of the rules that are on add up to, in thousandths of a percent (1200 is 1.2 %). |
| `withholdings.maxEnabled` | integer (int32) | The most rules that may be on at once: 10. |
| `withholdings.maxTotalRate` | integer (int32) | The most that the rates of the rules that are on may add up to, in thousandths of a percent (1200 is 1.2 %): 100,000, which is 100 %. |
| `withholdings.rules` | object[] | The withholding rules, oldest first: the order in which a payment's withholdings are taken, each cut to what is left when they do not fit in its amount. |
| `withholdings.rules[].createdAt` | string (date-time) | When the rule was created. |
| `withholdings.rules[].createdBy` | string (uuid) | Who created the rule: a member's identifier or an API token's. |
| `withholdings.rules[].createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `withholdings.rules[].current` | object | The version in force: the latest. |
| `withholdings.rules[].current.createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `withholdings.rules[].current.createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `withholdings.rules[].current.effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `withholdings.rules[].current.enabled` | boolean | Whether the rule is on in this version. |
| `withholdings.rules[].current.id` | string (uuid) | The version's identifier. |
| `withholdings.rules[].current.name` | string | The rule's name in this version, which withholding summaries carry as a line's concept. |
| `withholdings.rules[].current.rate` | integer (int32) | The rule's rate of each payment's amount in this version, in thousandths of a percent (1200 is 1.2 %). |
| `withholdings.rules[].current.ruleId` | string (uuid) | The identifier of the version's rule. |
| `withholdings.rules[].id` | string (uuid) | The rule's identifier. |
| `withholdings.rules[].tax` | string | The tax the rule withholds on account of, the label it carries on withholding summaries; it never changes. `income`: income tax; `vat`: VAT; `ica`: ICA. |
| `withholdings.rules[].versions` | object[] | Every version of the rule, newest first. |
| `withholdings.rules[].versions[].createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `withholdings.rules[].versions[].createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `withholdings.rules[].versions[].effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `withholdings.rules[].versions[].enabled` | boolean | Whether the rule is on in this version. |
| `withholdings.rules[].versions[].id` | string (uuid) | The version's identifier. |
| `withholdings.rules[].versions[].name` | string | The rule's name in this version, which withholding summaries carry as a line's concept. |
| `withholdings.rules[].versions[].rate` | integer (int32) | The rule's rate of each payment's amount in this version, in thousandths of a percent (1200 is 1.2 %). |
| `withholdings.rules[].versions[].ruleId` | string (uuid) | The identifier of the version's rule. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/pricing"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "rail": "instant",
  "fee": {
    "current": {
      "id": "019ae000-0000-7000-8000-000000000061",
      "rail": "instant",
      "walletId": null,
      "enabled": true,
      "rate": 1200,
      "fixedAmount": 30000,
      "minimumAmount": null,
      "maximumAmount": null,
      "currency": "COP",
      "effectiveFrom": "2026-12-02T15:05:00Z",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person"
    },
    "versions": [
      {
        "id": "019ae000-0000-7000-8000-000000000061",
        "rail": "instant",
        "walletId": null,
        "enabled": true,
        "rate": 1200,
        "fixedAmount": 30000,
        "minimumAmount": null,
        "maximumAmount": null,
        "currency": "COP",
        "effectiveFrom": "2026-12-02T15:05:00Z",
        "createdBy": "019ac7a0-0000-7000-8000-000000000101",
        "createdByKind": "person"
      }
    ]
  },
  "vat": {
    "current": {
      "id": "019ae000-0000-7000-8000-000000000058",
      "rate": 19000,
      "effectiveFrom": "2026-12-02T15:05:00Z",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person"
    },
    "versions": [
      {
        "id": "019ae000-0000-7000-8000-000000000058",
        "rate": 19000,
        "effectiveFrom": "2026-12-02T15:05:00Z",
        "createdBy": "019ac7a0-0000-7000-8000-000000000101",
        "createdByKind": "person"
      }
    ]
  },
  "withholdings": {
    "maxEnabled": 10,
    "maxTotalRate": 100000,
    "enabledCount": 1,
    "enabledRate": 1500,
    "rules": [
      {
        "id": "019ae000-0000-7000-8000-000000000060",
        "tax": "income",
        "createdAt": "2026-12-02T15:05:00Z",
        "createdBy": "019ac7a0-0000-7000-8000-000000000101",
        "createdByKind": "person",
        "current": {
          "id": "019ae000-0000-7000-8000-000000000059",
          "ruleId": "019ae000-0000-7000-8000-000000000060",
          "name": "Income tax withholding (example rate)",
          "rate": 1500,
          "enabled": true,
          "effectiveFrom": "2026-12-02T15:05:00Z",
          "createdBy": "019ac7a0-0000-7000-8000-000000000101",
          "createdByKind": "person"
        },
        "versions": [
          {
            "id": "019ae000-0000-7000-8000-000000000059",
            "ruleId": "019ae000-0000-7000-8000-000000000060",
            "name": "Income tax withholding (example rate)",
            "rate": 1500,
            "enabled": true,
            "effectiveFrom": "2026-12-02T15:05:00Z",
            "createdBy": "019ac7a0-0000-7000-8000-000000000101",
            "createdByKind": "person"
          }
        ]
      }
    ]
  },
  "release": {
    "current": {
      "id": "019ae000-0000-7000-8000-000000000092",
      "walletId": null,
      "enabled": true,
      "delaySeconds": 86400,
      "effectiveFrom": "2026-12-02T15:05:00Z",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person"
    },
    "versions": [
      {
        "id": "019ae000-0000-7000-8000-000000000092",
        "walletId": null,
        "enabled": true,
        "delaySeconds": 86400,
        "effectiveFrom": "2026-12-02T15:05:00Z",
        "createdBy": "019ac7a0-0000-7000-8000-000000000101",
        "createdByKind": "person"
      }
    ]
  },
  "agent": {
    "current": {
      "id": "019ae000-0000-7000-8000-000000000093",
      "legalName": "Demo Marketplace SAS",
      "nit": "999000111-4",
      "address": "Calle 10 # 00-00, oficina 101 (synthetic address)",
      "city": "Medellín",
      "effectiveFrom": "2026-12-02T15:05:00Z",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person"
    },
    "versions": [
      {
        "id": "019ae000-0000-7000-8000-000000000093",
        "legalName": "Demo Marketplace SAS",
        "nit": "999000111-4",
        "address": "Calle 10 # 00-00, oficina 101 (synthetic address)",
        "city": "Medellín",
        "effectiveFrom": "2026-12-02T15:05:00Z",
        "createdBy": "019ac7a0-0000-7000-8000-000000000101",
        "createdByKind": "person"
      }
    ]
  }
}
```

## `POST /api/v1/pricing/agent`

**Sets a new version of the withholding agent's details**

Adds a version of the organization's details as withholding agent: legal name, NIT, address and city. Withholding rules are switched on only once these details exist, and each withholding summary carries the version in force when it is made. Answers 201 with the new version.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `pricing.manage`; a session or an API token | optional | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `address` | string, required | The organization's address: at most 200 characters, not blank; the spaces around it are dropped. |
| `city` | string, required | The city of the address: at most 100 characters, not blank; the spaces around it are dropped. Withholding summaries carry it as their `city`. |
| `legalName` | string, required | The organization's legal name: at most 200 characters, not blank; the spaces around it are dropped. |
| `nit` | string, required | The organization's NIT, at most 40 characters: 5 to 15 digits and the check digit the number gives, with or without a hyphen between them; dots and spaces are dropped. It is kept as the digits, a hyphen and the check digit, as in 999000222-3. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `address` | string | The organization's address. |
| `city` | string | The city of the address. |
| `createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `effectiveFrom` | string (date-time) | When the version takes effect; a withholding summary carries the version in force when it is made. |
| `id` | string (uuid) | The version's identifier. |
| `legalName` | string | The organization's legal name. |
| `nit` | string | The organization's NIT: the digits, a hyphen and the check digit. |

**Errors**

Of its own: [`document-invalid`](../problems.md#document-invalid) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Body, JSON, Credential, Write, Permission, Organization, Key optional.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/pricing/agent" \
  --data-binary @- <<'JSON'
{
  "legalName": "Demo Marketplace SAS",
  "nit": "999000111-4",
  "address": "Calle 10 # 00-00, oficina 102 (synthetic address)",
  "city": "Medellín"
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000094",
  "legalName": "Demo Marketplace SAS",
  "nit": "999000111-4",
  "address": "Calle 10 # 00-00, oficina 102 (synthetic address)",
  "city": "Medellín",
  "effectiveFrom": "2026-12-02T15:14:55Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token"
}
```

## `POST /api/v1/pricing/fee`

**Sets a new version of the organization's fee**

Adds a version of the fee the organization's merchants pay on each incoming payment of the simulated instant-payment rail: its rate of the payment's amount, rounded half up, plus a fixed part, the sum raised to the minimum and lowered to the maximum when they are given. With `enabled` false the version ends the fee: merchants pay none, unless an exception of their own is on. A version applies to the payments credited from its `effectiveFrom` on; customers never pay a fee. Answers 201 with the new version.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `pricing.manage`; a session or an API token | optional | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `enabled` | boolean | Whether the version sets a fee; true when left out. False ends it: for the organization's fee, merchants without an exception that is on pay none; for an exception, the organization's fee, if it is on, applies to the merchant again. |
| `fixedAmount` | integer (int64) | The fee's fixed part, added to what the rate gives, in the minor unit of its currency: from 0 to 999,999,999,999,999. Required while `enabled` is true; a version with `enabled` false keeps none. |
| `maximumAmount` | integer (int64) | What the fee is lowered to when the rate and the fixed part give more, in the minor unit of its currency: from 0 to 999,999,999,999,999. No maximum when left out; a version with `enabled` false keeps none. |
| `minimumAmount` | integer (int64) | What the fee is raised to when the rate and the fixed part give less, in the minor unit of its currency: from 0 to 999,999,999,999,999, and not above `maximumAmount`. No minimum when left out; a version with `enabled` false keeps none. |
| `rail` | string | The rail the fee is for; `instant` when left out. `instant`: the simulated instant-payment rail. |
| `rate` | integer (int32) | The fee's rate of the payment's amount, in thousandths of a percent (1200 is 1.2 %): from 0 to 100,000. Required while `enabled` is true; a version with `enabled` false keeps none. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `currency` | string | The currency, by its ISO 4217 code: always COP. |
| `effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `enabled` | boolean | Whether the version sets a fee. False ends it: for the organization's fee, merchants without an exception that is on pay none; for an exception, the organization's fee, if it is on, applies to the merchant again. |
| `fixedAmount` | integer (int64) | The fee's fixed part, added to what the rate gives, in the minor unit of its currency; null when `enabled` is false. |
| `id` | string (uuid) | The version's identifier. |
| `maximumAmount` | integer (int64) | What the fee is lowered to when the rate and the fixed part give more, in the minor unit of its currency; null when there is none. |
| `minimumAmount` | integer (int64) | What the fee is raised to when the rate and the fixed part give less, in the minor unit of its currency; null when there is none. |
| `rail` | string | The rail the fee is for. `instant`: the simulated instant-payment rail. |
| `rate` | integer (int32) | The fee's rate of the payment's amount, in thousandths of a percent (1200 is 1.2 %); null when `enabled` is false. |
| `walletId` | string (uuid) | The identifier of the merchant's wallet, for a merchant's exception; null for the organization's fee. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Body, JSON, Credential, Write, Permission, Organization, Key optional.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/pricing/fee" \
  --data-binary @- <<'JSON'
{
  "rail": "instant",
  "rate": 1300,
  "fixedAmount": 30000,
  "minimumAmount": 50000,
  "maximumAmount": 5000000,
  "enabled": true
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000095",
  "rail": "instant",
  "walletId": null,
  "enabled": true,
  "rate": 1300,
  "fixedAmount": 30000,
  "minimumAmount": 50000,
  "maximumAmount": 5000000,
  "currency": "COP",
  "effectiveFrom": "2026-12-02T15:15:00Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token"
}
```

## `POST /api/v1/pricing/release`

**Sets a new version of the organization's release delay**

Adds a version of how long a merchant's money from an incoming payment stays set apart with a hold after the payment is credited, for every merchant whose own delay is not on. The organization's delay is always on: 0 makes the money available at once, as it is before any version exists. A version applies to the payments credited from its `effectiveFrom` on, and customers' money is never set apart. Answers 201 with the new version.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `pricing.manage`; a session or an API token | optional | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `delaySeconds` | integer (int32) | How long a merchant's money from a payment stays set apart after the payment is credited, in seconds: 0 for available at once, or from 60 to 2,592,000 (one minute to 30 days). Required while `enabled` is true; a version with `enabled` false keeps none. |
| `enabled` | boolean | Whether the version sets a delay; true when left out. The organization's delay is always on, so false is refused for it; for a merchant, false ends its exception, and the organization's delay applies again. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `delaySeconds` | integer (int32) | How long a merchant's money from a payment stays set apart after the payment is credited, in seconds: 0 for available at once, or from 60 to 2,592,000 (one minute to 30 days). Null when `enabled` is false. |
| `effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `enabled` | boolean | Whether the version sets a delay. Always true for the organization's; false ends a merchant's exception, and the organization's delay applies again. |
| `id` | string (uuid) | The version's identifier. |
| `walletId` | string (uuid) | The identifier of the merchant's wallet, for a merchant's exception; null for the organization's delay. |

**Errors**

Of its own: [`release-delay-out-of-range`](../problems.md#release-delay-out-of-range) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Body, JSON, Credential, Write, Permission, Organization, Key optional.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/pricing/release" \
  -d '{"delaySeconds":172800,"enabled":true}'
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000096",
  "walletId": null,
  "enabled": true,
  "delaySeconds": 172800,
  "effectiveFrom": "2026-12-02T15:15:10Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token"
}
```

## `POST /api/v1/pricing/vat`

**Sets a new version of the VAT rate on the fee**

Adds a version of the VAT rate charged together with the fee: its rate of the fee charged, rounded half up, on each payment that pays a fee. Zero is allowed; before any version exists, no VAT is charged. A version applies to the payments credited from its `effectiveFrom` on. Answers 201 with the new version.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `pricing.manage`; a session or an API token | optional | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `rate` | integer (int32), required | The VAT rate on the fee, in thousandths of a percent (1200 is 1.2 %): from 0 to 100,000. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `id` | string (uuid) | The version's identifier. |
| `rate` | integer (int32) | The VAT rate on the fee, in thousandths of a percent (1200 is 1.2 %). |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Body, JSON, Credential, Write, Permission, Organization, Key optional.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/pricing/vat" \
  -d '{"rate":19000}'
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000097",
  "rate": 19000,
  "effectiveFrom": "2026-12-02T15:15:05Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token"
}
```

## `POST /api/v1/pricing/withholdings`

**Creates a withholding rule**

Creates a withholding rule with its first version: a rule that is on withholds its rate of the amount of every incoming payment a merchant receives, rounded half up. The rule is on unless `enabled` is false. A rule is switched on only once the organization's details as withholding agent exist, at most 10 rules are on at once, and their rates add up to at most 100 %. The version applies to the payments credited from its `effectiveFrom` on. Answers 201 with the rule.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `pricing.manage`; a session or an API token | optional | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `enabled` | boolean | Whether the rule is on; true when left out. |
| `name` | string, required | The rule's name, which withholding summaries carry as a line's concept: at most 120 characters, not blank; the spaces around it are dropped. |
| `rate` | integer (int32), required | The rule's rate of each payment's amount, in thousandths of a percent (1200 is 1.2 %): from 1 to 100,000. |
| `tax` | string, required | The tax the rule withholds on account of, the label it carries on withholding summaries; it never changes. `income`: income tax; `vat`: VAT; `ica`: ICA. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `createdAt` | string (date-time) | When the rule was created. |
| `createdBy` | string (uuid) | Who created the rule: a member's identifier or an API token's. |
| `createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `current` | object | The version in force: the latest. |
| `current.createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `current.createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `current.effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `current.enabled` | boolean | Whether the rule is on in this version. |
| `current.id` | string (uuid) | The version's identifier. |
| `current.name` | string | The rule's name in this version, which withholding summaries carry as a line's concept. |
| `current.rate` | integer (int32) | The rule's rate of each payment's amount in this version, in thousandths of a percent (1200 is 1.2 %). |
| `current.ruleId` | string (uuid) | The identifier of the version's rule. |
| `id` | string (uuid) | The rule's identifier. |
| `tax` | string | The tax the rule withholds on account of, the label it carries on withholding summaries; it never changes. `income`: income tax; `vat`: VAT; `ica`: ICA. |
| `versions` | object[] | Every version of the rule, newest first. |
| `versions[].createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `versions[].createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `versions[].effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `versions[].enabled` | boolean | Whether the rule is on in this version. |
| `versions[].id` | string (uuid) | The version's identifier. |
| `versions[].name` | string | The rule's name in this version, which withholding summaries carry as a line's concept. |
| `versions[].rate` | integer (int32) | The rule's rate of each payment's amount in this version, in thousandths of a percent (1200 is 1.2 %). |
| `versions[].ruleId` | string (uuid) | The identifier of the version's rule. |

**Errors**

Of its own: [`withholding-agent-required`](../problems.md#withholding-agent-required) (422), [`too-many-withholding-rules`](../problems.md#too-many-withholding-rules) (422), [`withholding-rates-exceed-total`](../problems.md#withholding-rates-exceed-total) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Body, JSON, Credential, Write, Permission, Organization, Key optional.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/pricing/withholdings" \
  --data-binary @- <<'JSON'
{
  "name": "Example withholding of industry and commerce tax",
  "tax": "ica",
  "rate": 700,
  "enabled": true
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000098",
  "tax": "ica",
  "createdAt": "2026-12-02T15:15:15Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "current": {
    "id": "019ae000-0000-7000-8000-000000000099",
    "ruleId": "019ae000-0000-7000-8000-000000000098",
    "name": "Example withholding of industry and commerce tax",
    "rate": 700,
    "enabled": true,
    "effectiveFrom": "2026-12-02T15:15:15Z",
    "createdBy": "019ae000-0000-7000-8000-000000000003",
    "createdByKind": "token"
  },
  "versions": [
    {
      "id": "019ae000-0000-7000-8000-000000000099",
      "ruleId": "019ae000-0000-7000-8000-000000000098",
      "name": "Example withholding of industry and commerce tax",
      "rate": 700,
      "enabled": true,
      "effectiveFrom": "2026-12-02T15:15:15Z",
      "createdBy": "019ae000-0000-7000-8000-000000000003",
      "createdByKind": "token"
    }
  ]
}
```

## `POST /api/v1/pricing/withholdings/{ruleId}/versions`

**Sets a new version of a withholding rule**

Adds a version of a withholding rule: its name, its rate and whether it is on; its tax never changes. A version with `enabled` true follows the same limits as a new rule: the withholding agent's details exist, at most 10 rules are on at once, and their rates add up to at most 100 %. The version applies to the payments credited from its `effectiveFrom` on. Answers 201 with the rule, the new version as its `current`.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `pricing.manage`; a session or an API token | optional | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `ruleId` | path | string (uuid), required | The withholding rule's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `enabled` | boolean, required | Whether the rule is on from this version on. |
| `name` | string, required | The rule's name from this version on: at most 120 characters, not blank; the spaces around it are dropped. |
| `rate` | integer (int32), required | The rule's rate from this version on, in thousandths of a percent (1200 is 1.2 %): from 1 to 100,000. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `createdAt` | string (date-time) | When the rule was created. |
| `createdBy` | string (uuid) | Who created the rule: a member's identifier or an API token's. |
| `createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `current` | object | The version in force: the latest. |
| `current.createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `current.createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `current.effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `current.enabled` | boolean | Whether the rule is on in this version. |
| `current.id` | string (uuid) | The version's identifier. |
| `current.name` | string | The rule's name in this version, which withholding summaries carry as a line's concept. |
| `current.rate` | integer (int32) | The rule's rate of each payment's amount in this version, in thousandths of a percent (1200 is 1.2 %). |
| `current.ruleId` | string (uuid) | The identifier of the version's rule. |
| `id` | string (uuid) | The rule's identifier. |
| `tax` | string | The tax the rule withholds on account of, the label it carries on withholding summaries; it never changes. `income`: income tax; `vat`: VAT; `ica`: ICA. |
| `versions` | object[] | Every version of the rule, newest first. |
| `versions[].createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `versions[].createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `versions[].effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `versions[].enabled` | boolean | Whether the rule is on in this version. |
| `versions[].id` | string (uuid) | The version's identifier. |
| `versions[].name` | string | The rule's name in this version, which withholding summaries carry as a line's concept. |
| `versions[].rate` | integer (int32) | The rule's rate of each payment's amount in this version, in thousandths of a percent (1200 is 1.2 %). |
| `versions[].ruleId` | string (uuid) | The identifier of the version's rule. |

**Errors**

Of its own: [`withholding-rule-not-found`](../problems.md#withholding-rule-not-found) (404), [`withholding-agent-required`](../problems.md#withholding-agent-required) (422), [`too-many-withholding-rules`](../problems.md#too-many-withholding-rules) (422), [`withholding-rates-exceed-total`](../problems.md#withholding-rates-exceed-total) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Body, JSON, Credential, Write, Permission, Organization, Key optional.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/pricing/withholdings/019ae000-0000-7000-8000-000000000098/versions" \
  --data-binary @- <<'JSON'
{
  "name": "Example withholding of industry and commerce tax",
  "rate": 966,
  "enabled": true
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000098",
  "tax": "ica",
  "createdAt": "2026-12-02T15:15:15Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "current": {
    "id": "019ae000-0000-7000-8000-000000000100",
    "ruleId": "019ae000-0000-7000-8000-000000000098",
    "name": "Example withholding of industry and commerce tax",
    "rate": 966,
    "enabled": true,
    "effectiveFrom": "2026-12-02T15:15:20Z",
    "createdBy": "019ae000-0000-7000-8000-000000000003",
    "createdByKind": "token"
  },
  "versions": [
    {
      "id": "019ae000-0000-7000-8000-000000000100",
      "ruleId": "019ae000-0000-7000-8000-000000000098",
      "name": "Example withholding of industry and commerce tax",
      "rate": 966,
      "enabled": true,
      "effectiveFrom": "2026-12-02T15:15:20Z",
      "createdBy": "019ae000-0000-7000-8000-000000000003",
      "createdByKind": "token"
    },
    {
      "id": "019ae000-0000-7000-8000-000000000099",
      "ruleId": "019ae000-0000-7000-8000-000000000098",
      "name": "Example withholding of industry and commerce tax",
      "rate": 700,
      "enabled": true,
      "effectiveFrom": "2026-12-02T15:15:15Z",
      "createdBy": "019ae000-0000-7000-8000-000000000003",
      "createdByKind": "token"
    }
  ]
}
```

## `GET /api/v1/wallets/{walletId}/pricing`

**Reads a merchant's price exceptions and what applies now**

Reads a merchant's exceptions to the organization's fee and release delay, each with its history, and what applies to the merchant now: its exception while it is on, otherwise the organization's default while it is on, otherwise nothing.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `pricing.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `walletId` | path | string (uuid), required | The identifier of the merchant's wallet. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `fee` | object | The merchant's fee: its exception and what applies now. |
| `fee.effective` | object | The fee that applies to the merchant now. |
| `fee.effective.source` | string | Where the fee that applies now comes from. `merchant`: the merchant's exception; `organization`: the organization's fee; `none`: no fee applies. |
| `fee.effective.tariff` | object | The version that applies now; null when `source` is `none`. |
| `fee.effective.tariff.createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `fee.effective.tariff.createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `fee.effective.tariff.currency` | string | The currency, by its ISO 4217 code: always COP. |
| `fee.effective.tariff.effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `fee.effective.tariff.enabled` | boolean | Whether the version sets a fee. False ends it: for the organization's fee, merchants without an exception that is on pay none; for an exception, the organization's fee, if it is on, applies to the merchant again. |
| `fee.effective.tariff.fixedAmount` | integer (int64) | The fee's fixed part, added to what the rate gives, in the minor unit of its currency; null when `enabled` is false. |
| `fee.effective.tariff.id` | string (uuid) | The version's identifier. |
| `fee.effective.tariff.maximumAmount` | integer (int64) | What the fee is lowered to when the rate and the fixed part give more, in the minor unit of its currency; null when there is none. |
| `fee.effective.tariff.minimumAmount` | integer (int64) | What the fee is raised to when the rate and the fixed part give less, in the minor unit of its currency; null when there is none. |
| `fee.effective.tariff.rail` | string | The rail the fee is for. `instant`: the simulated instant-payment rail. |
| `fee.effective.tariff.rate` | integer (int32) | The fee's rate of the payment's amount, in thousandths of a percent (1200 is 1.2 %); null when `enabled` is false. |
| `fee.effective.tariff.walletId` | string (uuid) | The identifier of the merchant's wallet, for a merchant's exception; null for the organization's fee. |
| `fee.exception` | object | The merchant's exception to the organization's fee, with its history. |
| `fee.exception.current` | object | The version in force: the latest; null when there was never one. |
| `fee.exception.current.createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `fee.exception.current.createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `fee.exception.current.currency` | string | The currency, by its ISO 4217 code: always COP. |
| `fee.exception.current.effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `fee.exception.current.enabled` | boolean | Whether the version sets a fee. False ends it: for the organization's fee, merchants without an exception that is on pay none; for an exception, the organization's fee, if it is on, applies to the merchant again. |
| `fee.exception.current.fixedAmount` | integer (int64) | The fee's fixed part, added to what the rate gives, in the minor unit of its currency; null when `enabled` is false. |
| `fee.exception.current.id` | string (uuid) | The version's identifier. |
| `fee.exception.current.maximumAmount` | integer (int64) | What the fee is lowered to when the rate and the fixed part give more, in the minor unit of its currency; null when there is none. |
| `fee.exception.current.minimumAmount` | integer (int64) | What the fee is raised to when the rate and the fixed part give less, in the minor unit of its currency; null when there is none. |
| `fee.exception.current.rail` | string | The rail the fee is for. `instant`: the simulated instant-payment rail. |
| `fee.exception.current.rate` | integer (int32) | The fee's rate of the payment's amount, in thousandths of a percent (1200 is 1.2 %); null when `enabled` is false. |
| `fee.exception.current.walletId` | string (uuid) | The identifier of the merchant's wallet, for a merchant's exception; null for the organization's fee. |
| `fee.exception.versions` | object[] | Every version, newest first. |
| `fee.exception.versions[].createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `fee.exception.versions[].createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `fee.exception.versions[].currency` | string | The currency, by its ISO 4217 code: always COP. |
| `fee.exception.versions[].effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `fee.exception.versions[].enabled` | boolean | Whether the version sets a fee. False ends it: for the organization's fee, merchants without an exception that is on pay none; for an exception, the organization's fee, if it is on, applies to the merchant again. |
| `fee.exception.versions[].fixedAmount` | integer (int64) | The fee's fixed part, added to what the rate gives, in the minor unit of its currency; null when `enabled` is false. |
| `fee.exception.versions[].id` | string (uuid) | The version's identifier. |
| `fee.exception.versions[].maximumAmount` | integer (int64) | What the fee is lowered to when the rate and the fixed part give more, in the minor unit of its currency; null when there is none. |
| `fee.exception.versions[].minimumAmount` | integer (int64) | What the fee is raised to when the rate and the fixed part give less, in the minor unit of its currency; null when there is none. |
| `fee.exception.versions[].rail` | string | The rail the fee is for. `instant`: the simulated instant-payment rail. |
| `fee.exception.versions[].rate` | integer (int32) | The fee's rate of the payment's amount, in thousandths of a percent (1200 is 1.2 %); null when `enabled` is false. |
| `fee.exception.versions[].walletId` | string (uuid) | The identifier of the merchant's wallet, for a merchant's exception; null for the organization's fee. |
| `release` | object | The merchant's release delay: its exception and what applies now. |
| `release.effective` | object | The release delay that applies to the merchant now. |
| `release.effective.delay` | object | The version that applies now; null when `source` is `none`. |
| `release.effective.delay.createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `release.effective.delay.createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `release.effective.delay.delaySeconds` | integer (int32) | How long a merchant's money from a payment stays set apart after the payment is credited, in seconds: 0 for available at once, or from 60 to 2,592,000 (one minute to 30 days). Null when `enabled` is false. |
| `release.effective.delay.effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `release.effective.delay.enabled` | boolean | Whether the version sets a delay. Always true for the organization's; false ends a merchant's exception, and the organization's delay applies again. |
| `release.effective.delay.id` | string (uuid) | The version's identifier. |
| `release.effective.delay.walletId` | string (uuid) | The identifier of the merchant's wallet, for a merchant's exception; null for the organization's delay. |
| `release.effective.source` | string | Where the release delay that applies now comes from. `merchant`: the merchant's exception; `organization`: the organization's delay; `none`: the merchant has no exception that is on, and the organization has no delay, so the money is available at once. |
| `release.exception` | object | The merchant's exception to the organization's release delay, with its history. |
| `release.exception.current` | object | The version in force: the latest; null when there was never one. |
| `release.exception.current.createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `release.exception.current.createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `release.exception.current.delaySeconds` | integer (int32) | How long a merchant's money from a payment stays set apart after the payment is credited, in seconds: 0 for available at once, or from 60 to 2,592,000 (one minute to 30 days). Null when `enabled` is false. |
| `release.exception.current.effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `release.exception.current.enabled` | boolean | Whether the version sets a delay. Always true for the organization's; false ends a merchant's exception, and the organization's delay applies again. |
| `release.exception.current.id` | string (uuid) | The version's identifier. |
| `release.exception.current.walletId` | string (uuid) | The identifier of the merchant's wallet, for a merchant's exception; null for the organization's delay. |
| `release.exception.versions` | object[] | Every version, newest first. |
| `release.exception.versions[].createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `release.exception.versions[].createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `release.exception.versions[].delaySeconds` | integer (int32) | How long a merchant's money from a payment stays set apart after the payment is credited, in seconds: 0 for available at once, or from 60 to 2,592,000 (one minute to 30 days). Null when `enabled` is false. |
| `release.exception.versions[].effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `release.exception.versions[].enabled` | boolean | Whether the version sets a delay. Always true for the organization's; false ends a merchant's exception, and the organization's delay applies again. |
| `release.exception.versions[].id` | string (uuid) | The version's identifier. |
| `release.exception.versions[].walletId` | string (uuid) | The identifier of the merchant's wallet, for a merchant's exception; null for the organization's delay. |
| `walletId` | string (uuid) | The identifier of the merchant's wallet. |

**Errors**

Of its own: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`wallet-not-a-merchant`](../problems.md#wallet-not-a-merchant) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/wallets/019ae000-0000-7000-8000-000000000052/pricing"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "walletId": "019ae000-0000-7000-8000-000000000052",
  "fee": {
    "exception": {
      "current": null,
      "versions": []
    },
    "effective": {
      "source": "organization",
      "tariff": {
        "id": "019ae000-0000-7000-8000-000000000095",
        "rail": "instant",
        "walletId": null,
        "enabled": true,
        "rate": 1300,
        "fixedAmount": 30000,
        "minimumAmount": 50000,
        "maximumAmount": 5000000,
        "currency": "COP",
        "effectiveFrom": "2026-12-02T15:15:00Z",
        "createdBy": "019ae000-0000-7000-8000-000000000003",
        "createdByKind": "token"
      }
    }
  },
  "release": {
    "exception": {
      "current": null,
      "versions": []
    },
    "effective": {
      "source": "organization",
      "delay": {
        "id": "019ae000-0000-7000-8000-000000000096",
        "walletId": null,
        "enabled": true,
        "delaySeconds": 172800,
        "effectiveFrom": "2026-12-02T15:15:10Z",
        "createdBy": "019ae000-0000-7000-8000-000000000003",
        "createdByKind": "token"
      }
    }
  }
}
```

## `POST /api/v1/wallets/{walletId}/pricing/fee`

**Sets a new version of a merchant's fee exception**

Adds a version of the merchant's exception to the organization's fee, which replaces the default entirely while it is on: its rate of the payment's amount, rounded half up, plus a fixed part, the sum raised to the minimum and lowered to the maximum when they are given. With `enabled` false the exception ends, and the organization's fee, if it is on, applies to the merchant again. A version applies to the payments credited from its `effectiveFrom` on. Answers 201 with the new version.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `pricing.manage`; a session or an API token | optional | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `walletId` | path | string (uuid), required | The identifier of the merchant's wallet. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `enabled` | boolean | Whether the version sets a fee; true when left out. False ends it: for the organization's fee, merchants without an exception that is on pay none; for an exception, the organization's fee, if it is on, applies to the merchant again. |
| `fixedAmount` | integer (int64) | The fee's fixed part, added to what the rate gives, in the minor unit of its currency: from 0 to 999,999,999,999,999. Required while `enabled` is true; a version with `enabled` false keeps none. |
| `maximumAmount` | integer (int64) | What the fee is lowered to when the rate and the fixed part give more, in the minor unit of its currency: from 0 to 999,999,999,999,999. No maximum when left out; a version with `enabled` false keeps none. |
| `minimumAmount` | integer (int64) | What the fee is raised to when the rate and the fixed part give less, in the minor unit of its currency: from 0 to 999,999,999,999,999, and not above `maximumAmount`. No minimum when left out; a version with `enabled` false keeps none. |
| `rail` | string | The rail the fee is for; `instant` when left out. `instant`: the simulated instant-payment rail. |
| `rate` | integer (int32) | The fee's rate of the payment's amount, in thousandths of a percent (1200 is 1.2 %): from 0 to 100,000. Required while `enabled` is true; a version with `enabled` false keeps none. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `currency` | string | The currency, by its ISO 4217 code: always COP. |
| `effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `enabled` | boolean | Whether the version sets a fee. False ends it: for the organization's fee, merchants without an exception that is on pay none; for an exception, the organization's fee, if it is on, applies to the merchant again. |
| `fixedAmount` | integer (int64) | The fee's fixed part, added to what the rate gives, in the minor unit of its currency; null when `enabled` is false. |
| `id` | string (uuid) | The version's identifier. |
| `maximumAmount` | integer (int64) | What the fee is lowered to when the rate and the fixed part give more, in the minor unit of its currency; null when there is none. |
| `minimumAmount` | integer (int64) | What the fee is raised to when the rate and the fixed part give less, in the minor unit of its currency; null when there is none. |
| `rail` | string | The rail the fee is for. `instant`: the simulated instant-payment rail. |
| `rate` | integer (int32) | The fee's rate of the payment's amount, in thousandths of a percent (1200 is 1.2 %); null when `enabled` is false. |
| `walletId` | string (uuid) | The identifier of the merchant's wallet, for a merchant's exception; null for the organization's fee. |

**Errors**

Of its own: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`wallet-not-a-merchant`](../problems.md#wallet-not-a-merchant) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Body, JSON, Credential, Write, Permission, Organization, Key optional.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/wallets/019ae000-0000-7000-8000-000000000052/pricing/fee" \
  -d '{"rail":"instant","rate":1000,"fixedAmount":0,"enabled":true}'
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000101",
  "rail": "instant",
  "walletId": "019ae000-0000-7000-8000-000000000052",
  "enabled": true,
  "rate": 1000,
  "fixedAmount": 0,
  "minimumAmount": null,
  "maximumAmount": null,
  "currency": "COP",
  "effectiveFrom": "2026-12-02T15:15:30Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token"
}
```

## `POST /api/v1/wallets/{walletId}/pricing/release`

**Sets a new version of a merchant's release delay**

Adds a version of the merchant's own release delay, which replaces the organization's while it is on: how long its money from an incoming payment stays set apart with a hold after the payment is credited, 0 for available at once. With `enabled` false the exception ends and the organization's delay applies again. A version applies to the payments credited from its `effectiveFrom` on. Answers 201 with the new version.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `pricing.manage`; a session or an API token | optional | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `walletId` | path | string (uuid), required | The identifier of the merchant's wallet. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `delaySeconds` | integer (int32) | How long a merchant's money from a payment stays set apart after the payment is credited, in seconds: 0 for available at once, or from 60 to 2,592,000 (one minute to 30 days). Required while `enabled` is true; a version with `enabled` false keeps none. |
| `enabled` | boolean | Whether the version sets a delay; true when left out. The organization's delay is always on, so false is refused for it; for a merchant, false ends its exception, and the organization's delay applies again. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `createdBy` | string (uuid) | Who set the version: a member's identifier or an API token's. |
| `createdByKind` | string | The kind of actor `createdBy` is. `person`: a member signed in to the panel; `token`: an API token of the organization; `system`: the ledger itself. |
| `delaySeconds` | integer (int32) | How long a merchant's money from a payment stays set apart after the payment is credited, in seconds: 0 for available at once, or from 60 to 2,592,000 (one minute to 30 days). Null when `enabled` is false. |
| `effectiveFrom` | string (date-time) | When the version takes effect: it applies to the payments credited from then on, until a newer version takes effect. |
| `enabled` | boolean | Whether the version sets a delay. Always true for the organization's; false ends a merchant's exception, and the organization's delay applies again. |
| `id` | string (uuid) | The version's identifier. |
| `walletId` | string (uuid) | The identifier of the merchant's wallet, for a merchant's exception; null for the organization's delay. |

**Errors**

Of its own: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`wallet-not-a-merchant`](../problems.md#wallet-not-a-merchant) (422), [`release-delay-out-of-range`](../problems.md#release-delay-out-of-range) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Body, JSON, Credential, Write, Permission, Organization, Key optional.

**Example**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' "$API/wallets/019ae000-0000-7000-8000-000000000052/pricing/release" \
  -d '{"delaySeconds":259200,"enabled":true}'
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000102",
  "walletId": "019ae000-0000-7000-8000-000000000052",
  "enabled": true,
  "delaySeconds": 259200,
  "effectiveFrom": "2026-12-02T15:15:35Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token"
}
```
