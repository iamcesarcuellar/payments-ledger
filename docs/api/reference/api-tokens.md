# API tokens

[Español](../../es/api/reference/api-tokens.md)

The organization's API tokens: created in person, shown once, revoked.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/organization/tokens`](#get-apiv1organizationtokens) | Lists the organization's API tokens |
| [`POST /api/v1/organization/tokens`](#post-apiv1organizationtokens) | Creates an API token and shows its secret once |
| [`GET /api/v1/organization/tokens/scopes`](#get-apiv1organizationtokensscopes) | Lists the scopes a token may have and the permissions only a person holds |
| [`GET /api/v1/organization/tokens/{tokenId}`](#get-apiv1organizationtokenstokenid) | Gets an API token, without its secret |
| [`POST /api/v1/organization/tokens/{tokenId}/revoke`](#post-apiv1organizationtokenstokenidrevoke) | Revokes an API token for good |

## `GET /api/v1/organization/tokens`

**Lists the organization's API tokens**

Answers every API token of the organization, newest first, revoked and expired ones included, each with its scopes, status and last use. The answer never holds a secret.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `tokens.view`; a session only | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The items, in the order the operation's description gives. |
| `items[].createdAt` | string (date-time) | When the API token was created. |
| `items[].createdBy` | string (uuid) | The user identifier of the person who created the token. |
| `items[].createdByKind` | string | The kind of actor `createdBy` is. `person`: a person signed in with a session; `token`: an API token of the organization; `system`: the system itself, for what no person or token does. Only a person creates a token, so it is always `person`. |
| `items[].expiresAt` | string (date-time) | When the token expires; null when it never expires. |
| `items[].id` | string (uuid) | The API token's identifier. |
| `items[].lastUsedAt` | string (date-time) | When a request last authenticated with the token, written at most once a minute with the server's defaults; null until its first use. |
| `items[].name` | string | The token's name, unique among the organization's tokens that are not revoked. |
| `items[].prefix` | string | The secret's first 12 characters, `plt_` and 8 more, which tell tokens apart without the secret. |
| `items[].revokedAt` | string (date-time) | When the token was revoked; null while it is not. |
| `items[].revokedBy` | string (uuid) | The user identifier of the person who revoked the token, or who removed its creator from the organization; null while it is not revoked. |
| `items[].revokedByKind` | string | The kind of actor `revokedBy` is; null while the token is not revoked. `person`: a person signed in with a session; `token`: an API token of the organization; `system`: the system itself, for what no person or token does. Only a person revokes a token, so it is `person` when set. |
| `items[].scopes` | string[] | The permissions the token may use, as codes; what it does is also bounded by its creator's role now. The codes come in the order listed here. `organization.view`: see the organization; `organization.rename`: change its name; `members.view`: see the members and their roles; `accounts.view`: see the chart of accounts and the currencies; `accounts.manage`: create, rename, close and reopen the organization's own accounts; `wallets.view`: see wallets and their holders; `wallets.manage`: create, close and reopen wallets; `personal.data.view`: see a merchant's identity document whole on the withholding summary; `entries.view`: see journal entries and balances; `entries.record`: record manual journal entries and reverse entries; `holds.view`: see holds; `holds.manage`: place, capture and release holds; `payments.view`: see incoming payments, their entries and their returns; `payments.return`: return an incoming payment to its payer; `payments.refund`: refund part or all of an incoming payment to its payer; `payouts.view`: see payouts, their batches and files, and the bank accounts wallets are paid out to; `payouts.request`: request and cancel payouts, and add and deactivate those bank accounts; `payout.batches.close`: close the payout batch before its scheduled cutoff and download batch files; `keys.view`: see the payment keys of wallets; `keys.manage`: register and cancel payment keys and generate their QR codes; `pricing.view`: see the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details, merchants' exceptions and their withholding summaries; `pricing.manage`: change the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details and merchants' exceptions; `webhooks.view`: see webhook destinations, never their secrets, and their deliveries with every attempt; `webhooks.manage`: create, pause, resume and disable webhook destinations, rotate their secrets and resend deliveries; `events.view`: see the system's health; `reconciliation.view`: see the reconciliation against the simulated instant-payment rail; `reconciliation.resolve`: propose the adjusting entry of a difference, withdraw one's own proposal, and read the rail's mailbox now; `reports.view`: see and download the reports: statements, the trial balance and merchants' settlements; `seals.view`: see the ledger's seals; `seals.manage`: seal waiting entries now and verify the chain of seals; `invariants.view`: see the invariants' results and their failures; `invariants.evaluate`: evaluate the invariants now; `dashboard.view`: see the dashboard. |
| `items[].secret` | string | The secret a request sends as `Authorization: Bearer <secret>`: `plt_` and 43 URL-safe Base64 characters. Only in the answer that creates the token; every other answer leaves it out, even a repeat of that answer for a retry with the same Idempotency-Key. |
| `items[].status` | string | Where the token stands when the answer is made. `revoked`: it no longer works, for good; `expired`: its expiry has come, so it no longer works; `active`: neither revoked nor expired. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Permission, Organization.

**Example**

```sh
curl -s -b jar -c jar -H "Organization-Id: $ORG" "$API/organization/tokens"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000001",
      "name": "A token of the reference examples to revoke",
      "prefix": "plt_EXAMPLE",
      "scopes": [
        "payments.view"
      ],
      "status": "active",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person",
      "createdAt": "2026-12-02T15:10:50Z",
      "expiresAt": null,
      "lastUsedAt": null,
      "revokedAt": null,
      "revokedBy": null,
      "revokedByKind": null
    },
    {
      "id": "019ae000-0000-7000-8000-000000000002",
      "name": "Payments reader of the reference examples",
      "prefix": "plt_EXAMPLE",
      "scopes": [
        "payments.view"
      ],
      "status": "active",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person",
      "createdAt": "2026-12-02T15:10:50Z",
      "expiresAt": null,
      "lastUsedAt": null,
      "revokedAt": null,
      "revokedBy": null,
      "revokedByKind": null
    },
    {
      "id": "019ae000-0000-7000-8000-000000000003",
      "name": "Back office of the reference examples",
      "prefix": "plt_EXAMPLE",
      "scopes": [
        "organization.view",
        "organization.rename",
        "members.view"
      ],
      "status": "active",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person",
      "createdAt": "2026-12-02T15:10:50Z",
      "expiresAt": null,
      "lastUsedAt": null,
      "revokedAt": null,
      "revokedBy": null,
      "revokedByKind": null
    }
  ]
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/api-tokens.json) has them whole.

## `POST /api/v1/organization/tokens`

**Creates an API token and shows its secret once**

Creates an API token of the organization with a name, scopes and an optional expiry. The token may do only what both its scopes and its creator's role allow; it stops working when it expires, when it is revoked, or when its creator is no longer a member. The secret is in this answer only: the server keeps its SHA-256 and its first 12 characters, never the secret. The security trail keeps the creation. Answers 201 with the token and its secret, and the token's address in the Location header.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `tokens.manage`; a session only | optional | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `expiresAt` | string (date-time) | When the token expires, kept to the millisecond: at least 1 minute after the request, and at most 366 days after it with the server's defaults. Left out or null, the token never expires. |
| `name` | string, required | The token's name; at most 80 characters, kept without the spaces around it. No other token of the organization that is not revoked may have it. |
| `scopes` | string[], required | What the token may do: from 1 to 64 permission codes, each granted by the creator's role; a code given twice is kept once. The token keeps them in the order listed here. `organization.view`: see the organization; `organization.rename`: change its name; `members.view`: see the members and their roles; `accounts.view`: see the chart of accounts and the currencies; `accounts.manage`: create, rename, close and reopen the organization's own accounts; `wallets.view`: see wallets and their holders; `wallets.manage`: create, close and reopen wallets; `personal.data.view`: see a merchant's identity document whole on the withholding summary; `entries.view`: see journal entries and balances; `entries.record`: record manual journal entries and reverse entries; `holds.view`: see holds; `holds.manage`: place, capture and release holds; `payments.view`: see incoming payments, their entries and their returns; `payments.return`: return an incoming payment to its payer; `payments.refund`: refund part or all of an incoming payment to its payer; `payouts.view`: see payouts, their batches and files, and the bank accounts wallets are paid out to; `payouts.request`: request and cancel payouts, and add and deactivate those bank accounts; `payout.batches.close`: close the payout batch before its scheduled cutoff and download batch files; `keys.view`: see the payment keys of wallets; `keys.manage`: register and cancel payment keys and generate their QR codes; `pricing.view`: see the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details, merchants' exceptions and their withholding summaries; `pricing.manage`: change the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details and merchants' exceptions; `webhooks.view`: see webhook destinations, never their secrets, and their deliveries with every attempt; `webhooks.manage`: create, pause, resume and disable webhook destinations, rotate their secrets and resend deliveries; `events.view`: see the system's health; `reconciliation.view`: see the reconciliation against the simulated instant-payment rail; `reconciliation.resolve`: propose the adjusting entry of a difference, withdraw one's own proposal, and read the rail's mailbox now; `reports.view`: see and download the reports: statements, the trial balance and merchants' settlements; `seals.view`: see the ledger's seals; `seals.manage`: seal waiting entries now and verify the chain of seals; `invariants.view`: see the invariants' results and their failures; `invariants.evaluate`: evaluate the invariants now; `dashboard.view`: see the dashboard. `members.manage`, `ownership.manage`, `reconciliation.approve`, `tokens.view`, `tokens.manage` and `security.view` are refused: only a person holds them. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `createdAt` | string (date-time) | When the API token was created. |
| `createdBy` | string (uuid) | The user identifier of the person who created the token. |
| `createdByKind` | string | The kind of actor `createdBy` is. `person`: a person signed in with a session; `token`: an API token of the organization; `system`: the system itself, for what no person or token does. Only a person creates a token, so it is always `person`. |
| `expiresAt` | string (date-time) | When the token expires; null when it never expires. |
| `id` | string (uuid) | The API token's identifier. |
| `lastUsedAt` | string (date-time) | When a request last authenticated with the token, written at most once a minute with the server's defaults; null until its first use. |
| `name` | string | The token's name, unique among the organization's tokens that are not revoked. |
| `prefix` | string | The secret's first 12 characters, `plt_` and 8 more, which tell tokens apart without the secret. |
| `revokedAt` | string (date-time) | When the token was revoked; null while it is not. |
| `revokedBy` | string (uuid) | The user identifier of the person who revoked the token, or who removed its creator from the organization; null while it is not revoked. |
| `revokedByKind` | string | The kind of actor `revokedBy` is; null while the token is not revoked. `person`: a person signed in with a session; `token`: an API token of the organization; `system`: the system itself, for what no person or token does. Only a person revokes a token, so it is `person` when set. |
| `scopes` | string[] | The permissions the token may use, as codes; what it does is also bounded by its creator's role now. The codes come in the order listed here. `organization.view`: see the organization; `organization.rename`: change its name; `members.view`: see the members and their roles; `accounts.view`: see the chart of accounts and the currencies; `accounts.manage`: create, rename, close and reopen the organization's own accounts; `wallets.view`: see wallets and their holders; `wallets.manage`: create, close and reopen wallets; `personal.data.view`: see a merchant's identity document whole on the withholding summary; `entries.view`: see journal entries and balances; `entries.record`: record manual journal entries and reverse entries; `holds.view`: see holds; `holds.manage`: place, capture and release holds; `payments.view`: see incoming payments, their entries and their returns; `payments.return`: return an incoming payment to its payer; `payments.refund`: refund part or all of an incoming payment to its payer; `payouts.view`: see payouts, their batches and files, and the bank accounts wallets are paid out to; `payouts.request`: request and cancel payouts, and add and deactivate those bank accounts; `payout.batches.close`: close the payout batch before its scheduled cutoff and download batch files; `keys.view`: see the payment keys of wallets; `keys.manage`: register and cancel payment keys and generate their QR codes; `pricing.view`: see the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details, merchants' exceptions and their withholding summaries; `pricing.manage`: change the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details and merchants' exceptions; `webhooks.view`: see webhook destinations, never their secrets, and their deliveries with every attempt; `webhooks.manage`: create, pause, resume and disable webhook destinations, rotate their secrets and resend deliveries; `events.view`: see the system's health; `reconciliation.view`: see the reconciliation against the simulated instant-payment rail; `reconciliation.resolve`: propose the adjusting entry of a difference, withdraw one's own proposal, and read the rail's mailbox now; `reports.view`: see and download the reports: statements, the trial balance and merchants' settlements; `seals.view`: see the ledger's seals; `seals.manage`: seal waiting entries now and verify the chain of seals; `invariants.view`: see the invariants' results and their failures; `invariants.evaluate`: evaluate the invariants now; `dashboard.view`: see the dashboard. |
| `secret` | string | The secret a request sends as `Authorization: Bearer <secret>`: `plt_` and 43 URL-safe Base64 characters. Only in the answer that creates the token; every other answer leaves it out, even a repeat of that answer for a retry with the same Idempotency-Key. |
| `status` | string | Where the token stands when the answer is made. `revoked`: it no longer works, for good; `expired`: its expiry has come, so it no longer works; `active`: neither revoked nor expired. |

**Errors**

Of its own: [`token-name-taken`](../problems.md#token-name-taken) (409), [`token-scope-not-held`](../problems.md#token-scope-not-held) (403), [`token-scope-people-only`](../problems.md#token-scope-people-only) (422), [`token-expiry-out-of-range`](../problems.md#token-expiry-out-of-range) (422); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Body, JSON, Credential, Write, Permission, Organization, Key optional.

**Example**

```sh
curl -s -X POST -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H "Organization-Id: $ORG" -H 'Content-Type: application/json' "$API/organization/tokens" \
  --data-binary @- <<'JSON'
{
  "name": "Back office of the reference examples",
  "scopes": [
    "organization.view",
    "organization.rename",
    "members.view",
    "accounts.view",
    "accounts.manage",
    "wallets.view",
    "wallets.manage",
    "personal.data.view",
    "entries.view",
    "entries.record",
    "holds.view",
    "holds.manage",
    "payments.view",
    "payments.return",
    "payments.refund",
    "payouts.view",
    "payouts.request",
    "payout.batches.close",
    "keys.view",
    "keys.manage",
    "pricing.view",
    "pricing.manage",
    "webhooks.view",
    "webhooks.manage",
    "events.view",
    "reconciliation.view",
    "reconciliation.resolve",
    "reports.view",
    "seals.view",
    "seals.manage",
    "invariants.view",
    "invariants.evaluate",
    "dashboard.view"
  ]
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000003",
  "name": "Back office of the reference examples",
  "prefix": "plt_EXAMPLE",
  "scopes": [
    "organization.view",
    "organization.rename",
    "members.view"
  ],
  "status": "active",
  "createdBy": "019ac7a0-0000-7000-8000-000000000101",
  "createdByKind": "person",
  "createdAt": "2026-12-02T15:10:50Z",
  "expiresAt": null,
  "lastUsedAt": null,
  "revokedAt": null,
  "revokedBy": null,
  "revokedByKind": null,
  "secret": "plt_EXAMPLE-not-a-real-token-100000000000000000"
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/api-tokens.json) has them whole.

## `GET /api/v1/organization/tokens/scopes`

**Lists the scopes a token may have and the permissions only a person holds**

Answers two lists: the permissions an API token may be given, and those only a person holds, which no token is ever given. Both lists are the same whatever the caller's role; to give a token a scope, its creator's role must also grant it.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `tokens.view`; a session only | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `grantable` | string[] | The permissions an API token may be given, the same whatever the caller's role, in the order listed here. `organization.view`: see the organization; `organization.rename`: change its name; `members.view`: see the members and their roles; `accounts.view`: see the chart of accounts and the currencies; `accounts.manage`: create, rename, close and reopen the organization's own accounts; `wallets.view`: see wallets and their holders; `wallets.manage`: create, close and reopen wallets; `personal.data.view`: see a merchant's identity document whole on the withholding summary; `entries.view`: see journal entries and balances; `entries.record`: record manual journal entries and reverse entries; `holds.view`: see holds; `holds.manage`: place, capture and release holds; `payments.view`: see incoming payments, their entries and their returns; `payments.return`: return an incoming payment to its payer; `payments.refund`: refund part or all of an incoming payment to its payer; `payouts.view`: see payouts, their batches and files, and the bank accounts wallets are paid out to; `payouts.request`: request and cancel payouts, and add and deactivate those bank accounts; `payout.batches.close`: close the payout batch before its scheduled cutoff and download batch files; `keys.view`: see the payment keys of wallets; `keys.manage`: register and cancel payment keys and generate their QR codes; `pricing.view`: see the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details, merchants' exceptions and their withholding summaries; `pricing.manage`: change the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details and merchants' exceptions; `webhooks.view`: see webhook destinations, never their secrets, and their deliveries with every attempt; `webhooks.manage`: create, pause, resume and disable webhook destinations, rotate their secrets and resend deliveries; `events.view`: see the system's health; `reconciliation.view`: see the reconciliation against the simulated instant-payment rail; `reconciliation.resolve`: propose the adjusting entry of a difference, withdraw one's own proposal, and read the rail's mailbox now; `reports.view`: see and download the reports: statements, the trial balance and merchants' settlements; `seals.view`: see the ledger's seals; `seals.manage`: seal waiting entries now and verify the chain of seals; `invariants.view`: see the invariants' results and their failures; `invariants.evaluate`: evaluate the invariants now; `dashboard.view`: see the dashboard. |
| `peopleOnly` | string[] | The permissions only a person holds, which no API token is ever given, in the order listed here. `members.manage`: invite members, cancel invitations, change roles and remove members; `ownership.manage`: grant the owner role, or change or remove an owner; `reconciliation.approve`: approve or reject another member's proposed adjustment, which records its entry when approved; `tokens.view`: see the organization's API tokens; `tokens.manage`: create and revoke API tokens; `security.view`: read the security trail. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Permission, Organization.

**Example**

```sh
curl -s -b jar -c jar -H "Organization-Id: $ORG" "$API/organization/tokens/scopes"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "grantable": [
    "organization.view",
    "organization.rename",
    "members.view"
  ],
  "peopleOnly": [
    "members.manage",
    "ownership.manage",
    "reconciliation.approve"
  ]
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/api-tokens.json) has them whole.

## `GET /api/v1/organization/tokens/{tokenId}`

**Gets an API token, without its secret**

Answers one API token of the organization, with its scopes, status and last use; never its secret.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `tokens.view`; a session only | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `tokenId` | path | string (uuid), required | The API token's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `createdAt` | string (date-time) | When the API token was created. |
| `createdBy` | string (uuid) | The user identifier of the person who created the token. |
| `createdByKind` | string | The kind of actor `createdBy` is. `person`: a person signed in with a session; `token`: an API token of the organization; `system`: the system itself, for what no person or token does. Only a person creates a token, so it is always `person`. |
| `expiresAt` | string (date-time) | When the token expires; null when it never expires. |
| `id` | string (uuid) | The API token's identifier. |
| `lastUsedAt` | string (date-time) | When a request last authenticated with the token, written at most once a minute with the server's defaults; null until its first use. |
| `name` | string | The token's name, unique among the organization's tokens that are not revoked. |
| `prefix` | string | The secret's first 12 characters, `plt_` and 8 more, which tell tokens apart without the secret. |
| `revokedAt` | string (date-time) | When the token was revoked; null while it is not. |
| `revokedBy` | string (uuid) | The user identifier of the person who revoked the token, or who removed its creator from the organization; null while it is not revoked. |
| `revokedByKind` | string | The kind of actor `revokedBy` is; null while the token is not revoked. `person`: a person signed in with a session; `token`: an API token of the organization; `system`: the system itself, for what no person or token does. Only a person revokes a token, so it is `person` when set. |
| `scopes` | string[] | The permissions the token may use, as codes; what it does is also bounded by its creator's role now. The codes come in the order listed here. `organization.view`: see the organization; `organization.rename`: change its name; `members.view`: see the members and their roles; `accounts.view`: see the chart of accounts and the currencies; `accounts.manage`: create, rename, close and reopen the organization's own accounts; `wallets.view`: see wallets and their holders; `wallets.manage`: create, close and reopen wallets; `personal.data.view`: see a merchant's identity document whole on the withholding summary; `entries.view`: see journal entries and balances; `entries.record`: record manual journal entries and reverse entries; `holds.view`: see holds; `holds.manage`: place, capture and release holds; `payments.view`: see incoming payments, their entries and their returns; `payments.return`: return an incoming payment to its payer; `payments.refund`: refund part or all of an incoming payment to its payer; `payouts.view`: see payouts, their batches and files, and the bank accounts wallets are paid out to; `payouts.request`: request and cancel payouts, and add and deactivate those bank accounts; `payout.batches.close`: close the payout batch before its scheduled cutoff and download batch files; `keys.view`: see the payment keys of wallets; `keys.manage`: register and cancel payment keys and generate their QR codes; `pricing.view`: see the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details, merchants' exceptions and their withholding summaries; `pricing.manage`: change the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details and merchants' exceptions; `webhooks.view`: see webhook destinations, never their secrets, and their deliveries with every attempt; `webhooks.manage`: create, pause, resume and disable webhook destinations, rotate their secrets and resend deliveries; `events.view`: see the system's health; `reconciliation.view`: see the reconciliation against the simulated instant-payment rail; `reconciliation.resolve`: propose the adjusting entry of a difference, withdraw one's own proposal, and read the rail's mailbox now; `reports.view`: see and download the reports: statements, the trial balance and merchants' settlements; `seals.view`: see the ledger's seals; `seals.manage`: seal waiting entries now and verify the chain of seals; `invariants.view`: see the invariants' results and their failures; `invariants.evaluate`: evaluate the invariants now; `dashboard.view`: see the dashboard. |
| `secret` | string | The secret a request sends as `Authorization: Bearer <secret>`: `plt_` and 43 URL-safe Base64 characters. Only in the answer that creates the token; every other answer leaves it out, even a repeat of that answer for a retry with the same Idempotency-Key. |
| `status` | string | Where the token stands when the answer is made. `revoked`: it no longer works, for good; `expired`: its expiry has come, so it no longer works; `active`: neither revoked nor expired. |

**Errors**

Of its own: [`token-not-found`](../problems.md#token-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -b jar -c jar -H "Organization-Id: $ORG" "$API/organization/tokens/019ae000-0000-7000-8000-000000000003"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000003",
  "name": "Back office of the reference examples",
  "prefix": "plt_EXAMPLE",
  "scopes": [
    "organization.view",
    "organization.rename",
    "members.view"
  ],
  "status": "active",
  "createdBy": "019ac7a0-0000-7000-8000-000000000101",
  "createdByKind": "person",
  "createdAt": "2026-12-02T15:10:50Z",
  "expiresAt": null,
  "lastUsedAt": null,
  "revokedAt": null,
  "revokedBy": null,
  "revokedByKind": null
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/api-tokens.json) has them whole.

## `POST /api/v1/organization/tokens/{tokenId}/revoke`

**Revokes an API token for good**

Revokes the API token for good: it stops working at once, and no operation undoes it. Revoking a revoked token changes nothing. The security trail keeps each revocation. Answers the token.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `tokens.manage`; a session only | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `tokenId` | path | string (uuid), required | The API token's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `createdAt` | string (date-time) | When the API token was created. |
| `createdBy` | string (uuid) | The user identifier of the person who created the token. |
| `createdByKind` | string | The kind of actor `createdBy` is. `person`: a person signed in with a session; `token`: an API token of the organization; `system`: the system itself, for what no person or token does. Only a person creates a token, so it is always `person`. |
| `expiresAt` | string (date-time) | When the token expires; null when it never expires. |
| `id` | string (uuid) | The API token's identifier. |
| `lastUsedAt` | string (date-time) | When a request last authenticated with the token, written at most once a minute with the server's defaults; null until its first use. |
| `name` | string | The token's name, unique among the organization's tokens that are not revoked. |
| `prefix` | string | The secret's first 12 characters, `plt_` and 8 more, which tell tokens apart without the secret. |
| `revokedAt` | string (date-time) | When the token was revoked; null while it is not. |
| `revokedBy` | string (uuid) | The user identifier of the person who revoked the token, or who removed its creator from the organization; null while it is not revoked. |
| `revokedByKind` | string | The kind of actor `revokedBy` is; null while the token is not revoked. `person`: a person signed in with a session; `token`: an API token of the organization; `system`: the system itself, for what no person or token does. Only a person revokes a token, so it is `person` when set. |
| `scopes` | string[] | The permissions the token may use, as codes; what it does is also bounded by its creator's role now. The codes come in the order listed here. `organization.view`: see the organization; `organization.rename`: change its name; `members.view`: see the members and their roles; `accounts.view`: see the chart of accounts and the currencies; `accounts.manage`: create, rename, close and reopen the organization's own accounts; `wallets.view`: see wallets and their holders; `wallets.manage`: create, close and reopen wallets; `personal.data.view`: see a merchant's identity document whole on the withholding summary; `entries.view`: see journal entries and balances; `entries.record`: record manual journal entries and reverse entries; `holds.view`: see holds; `holds.manage`: place, capture and release holds; `payments.view`: see incoming payments, their entries and their returns; `payments.return`: return an incoming payment to its payer; `payments.refund`: refund part or all of an incoming payment to its payer; `payouts.view`: see payouts, their batches and files, and the bank accounts wallets are paid out to; `payouts.request`: request and cancel payouts, and add and deactivate those bank accounts; `payout.batches.close`: close the payout batch before its scheduled cutoff and download batch files; `keys.view`: see the payment keys of wallets; `keys.manage`: register and cancel payment keys and generate their QR codes; `pricing.view`: see the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details, merchants' exceptions and their withholding summaries; `pricing.manage`: change the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details and merchants' exceptions; `webhooks.view`: see webhook destinations, never their secrets, and their deliveries with every attempt; `webhooks.manage`: create, pause, resume and disable webhook destinations, rotate their secrets and resend deliveries; `events.view`: see the system's health; `reconciliation.view`: see the reconciliation against the simulated instant-payment rail; `reconciliation.resolve`: propose the adjusting entry of a difference, withdraw one's own proposal, and read the rail's mailbox now; `reports.view`: see and download the reports: statements, the trial balance and merchants' settlements; `seals.view`: see the ledger's seals; `seals.manage`: seal waiting entries now and verify the chain of seals; `invariants.view`: see the invariants' results and their failures; `invariants.evaluate`: evaluate the invariants now; `dashboard.view`: see the dashboard. |
| `secret` | string | The secret a request sends as `Authorization: Bearer <secret>`: `plt_` and 43 URL-safe Base64 characters. Only in the answer that creates the token; every other answer leaves it out, even a repeat of that answer for a retry with the same Idempotency-Key. |
| `status` | string | Where the token stands when the answer is made. `revoked`: it no longer works, for good; `expired`: its expiry has come, so it no longer works; `active`: neither revoked nor expired. |

**Errors**

Of its own: [`token-not-found`](../problems.md#token-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X POST -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H "Organization-Id: $ORG" "$API/organization/tokens/019ae000-0000-7000-8000-000000000001/revoke"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000001",
  "name": "A token of the reference examples to revoke",
  "prefix": "plt_EXAMPLE",
  "scopes": [
    "payments.view"
  ],
  "status": "revoked",
  "createdBy": "019ac7a0-0000-7000-8000-000000000101",
  "createdByKind": "person",
  "createdAt": "2026-12-02T15:10:50Z",
  "expiresAt": null,
  "lastUsedAt": null,
  "revokedAt": "2026-12-02T15:11:05Z",
  "revokedBy": "019ac7a0-0000-7000-8000-000000000101",
  "revokedByKind": "person"
}
```
