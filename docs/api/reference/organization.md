# Organization

[Español](../../es/api/reference/organization.md)

The person's organizations and the active one.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/organization`](#get-apiv1organization) | Describes the active organization and what the caller may do there |
| [`PATCH /api/v1/organization`](#patch-apiv1organization) | Renames the active organization |
| [`GET /api/v1/organizations`](#get-apiv1organizations) | Lists the organizations the signed-in person belongs to |
| [`POST /api/v1/organizations`](#post-apiv1organizations) | Creates an organization owned by the signed-in person |

## `GET /api/v1/organization`

**Describes the active organization and what the caller may do there**

Answers the active organization, the caller's role in it and every permission the caller may use there. For an API token, the role is its creator's now, and the permissions are its scopes that this role grants, never one only a person holds.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `organization.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `createdAt` | string (date-time) | When the organization was created. |
| `id` | string (uuid) | The organization's identifier; send it in the `Organization-Id` header to act on the organization. |
| `name` | string | The organization's name. |
| `permissions` | string[] | What the caller may do in the organization: for a person, every permission their role grants; for an API token, its scopes that its creator's role grants, never one only a person holds. The codes come in the order listed here. `organization.view`: see the organization; `organization.rename`: change its name; `members.view`: see the members and their roles; `members.manage`: invite members, cancel invitations, change roles and remove members; `ownership.manage`: grant the owner role, or change or remove an owner; `accounts.view`: see the chart of accounts and the currencies; `accounts.manage`: create, rename, close and reopen the organization's own accounts; `wallets.view`: see wallets and their holders; `wallets.manage`: create, close and reopen wallets; `personal.data.view`: see a merchant's identity document whole on the withholding summary; `entries.view`: see journal entries and balances; `entries.record`: record manual journal entries and reverse entries; `holds.view`: see holds; `holds.manage`: place, capture and release holds; `payments.view`: see incoming payments, their entries and their returns; `payments.return`: return an incoming payment to its payer; `payments.refund`: refund part or all of an incoming payment to its payer; `payouts.view`: see payouts, their batches and files, and the bank accounts wallets are paid out to; `payouts.request`: request and cancel payouts, and add and deactivate those bank accounts; `payout.batches.close`: close the payout batch before its scheduled cutoff and download batch files; `keys.view`: see the payment keys of wallets; `keys.manage`: register and cancel payment keys and generate their QR codes; `pricing.view`: see the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details, merchants' exceptions and their withholding summaries; `pricing.manage`: change the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details and merchants' exceptions; `webhooks.view`: see webhook destinations, never their secrets, and their deliveries with every attempt; `webhooks.manage`: create, pause, resume and disable webhook destinations, rotate their secrets and resend deliveries; `events.view`: see the system's health; `reconciliation.view`: see the reconciliation against the simulated instant-payment rail; `reconciliation.resolve`: propose the adjusting entry of a difference, withdraw one's own proposal, and read the rail's mailbox now; `reconciliation.approve`: approve or reject another member's proposed adjustment, which records its entry when approved; `tokens.view`: see the organization's API tokens; `tokens.manage`: create and revoke API tokens; `security.view`: read the security trail; `reports.view`: see and download the reports: statements, the trial balance and merchants' settlements; `seals.view`: see the ledger's seals; `seals.manage`: seal waiting entries now and verify the chain of seals; `invariants.view`: see the invariants' results and their failures; `invariants.evaluate`: evaluate the invariants now; `dashboard.view`: see the dashboard. |
| `role` | string | The caller's role in the organization; for an API token, the role its creator holds now. `owner`: every permission; `admin`: every permission but `ownership.manage`; `operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every permission ending in `.view` but `personal.data.view`, `tokens.view` and `security.view`. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/organization"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000029",
  "name": "Demo Marketplace SAS",
  "role": "owner",
  "permissions": [
    "organization.view",
    "organization.rename",
    "members.view"
  ],
  "createdAt": "2026-12-02T15:05:00Z"
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/organization.json) has them whole.

## `PATCH /api/v1/organization`

**Renames the active organization**

Gives the active organization a new name and answers it as GET /api/v1/organization does. Another organization may have the same name.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `organization.rename`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `name` | string, required | The organization's name; at most 120 characters, kept without the spaces around it. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `createdAt` | string (date-time) | When the organization was created. |
| `id` | string (uuid) | The organization's identifier; send it in the `Organization-Id` header to act on the organization. |
| `name` | string | The organization's name. |
| `permissions` | string[] | What the caller may do in the organization: for a person, every permission their role grants; for an API token, its scopes that its creator's role grants, never one only a person holds. The codes come in the order listed here. `organization.view`: see the organization; `organization.rename`: change its name; `members.view`: see the members and their roles; `members.manage`: invite members, cancel invitations, change roles and remove members; `ownership.manage`: grant the owner role, or change or remove an owner; `accounts.view`: see the chart of accounts and the currencies; `accounts.manage`: create, rename, close and reopen the organization's own accounts; `wallets.view`: see wallets and their holders; `wallets.manage`: create, close and reopen wallets; `personal.data.view`: see a merchant's identity document whole on the withholding summary; `entries.view`: see journal entries and balances; `entries.record`: record manual journal entries and reverse entries; `holds.view`: see holds; `holds.manage`: place, capture and release holds; `payments.view`: see incoming payments, their entries and their returns; `payments.return`: return an incoming payment to its payer; `payments.refund`: refund part or all of an incoming payment to its payer; `payouts.view`: see payouts, their batches and files, and the bank accounts wallets are paid out to; `payouts.request`: request and cancel payouts, and add and deactivate those bank accounts; `payout.batches.close`: close the payout batch before its scheduled cutoff and download batch files; `keys.view`: see the payment keys of wallets; `keys.manage`: register and cancel payment keys and generate their QR codes; `pricing.view`: see the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details, merchants' exceptions and their withholding summaries; `pricing.manage`: change the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details and merchants' exceptions; `webhooks.view`: see webhook destinations, never their secrets, and their deliveries with every attempt; `webhooks.manage`: create, pause, resume and disable webhook destinations, rotate their secrets and resend deliveries; `events.view`: see the system's health; `reconciliation.view`: see the reconciliation against the simulated instant-payment rail; `reconciliation.resolve`: propose the adjusting entry of a difference, withdraw one's own proposal, and read the rail's mailbox now; `reconciliation.approve`: approve or reject another member's proposed adjustment, which records its entry when approved; `tokens.view`: see the organization's API tokens; `tokens.manage`: create and revoke API tokens; `security.view`: read the security trail; `reports.view`: see and download the reports: statements, the trial balance and merchants' settlements; `seals.view`: see the ledger's seals; `seals.manage`: seal waiting entries now and verify the chain of seals; `invariants.view`: see the invariants' results and their failures; `invariants.evaluate`: evaluate the invariants now; `dashboard.view`: see the dashboard. |
| `role` | string | The caller's role in the organization; for an API token, the role its creator holds now. `owner`: every permission; `admin`: every permission but `ownership.manage`; `operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every permission ending in `.view` but `personal.data.view`, `tokens.view` and `security.view`. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Body, JSON, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X PATCH -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H "Organization-Id: $ORG" -H 'Content-Type: application/json' "$API/organization" \
  -d '{"name":"Demo Logistics Belén SAS"}'
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000050",
  "name": "Demo Logistics Belén SAS",
  "role": "owner",
  "permissions": [
    "organization.view",
    "organization.rename",
    "members.view"
  ],
  "createdAt": "2026-12-02T15:10:35Z"
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/organization.json) has them whole.

## `GET /api/v1/organizations`

**Lists the organizations the signed-in person belongs to**

Answers every organization the signed-in person belongs to, ordered by name, each with their role and the permissions it grants. It leaves open invitations of the person's e-mail address open; GET /api/v1/me turns them into memberships.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| none; a session only | not read | none |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The items, in the order the operation's description gives. |
| `items[].createdAt` | string (date-time) | When the organization was created. |
| `items[].id` | string (uuid) | The organization's identifier; send it in the `Organization-Id` header to act on the organization. |
| `items[].name` | string | The organization's name. |
| `items[].permissions` | string[] | What the caller may do in the organization: for a person, every permission their role grants; for an API token, its scopes that its creator's role grants, never one only a person holds. The codes come in the order listed here. `organization.view`: see the organization; `organization.rename`: change its name; `members.view`: see the members and their roles; `members.manage`: invite members, cancel invitations, change roles and remove members; `ownership.manage`: grant the owner role, or change or remove an owner; `accounts.view`: see the chart of accounts and the currencies; `accounts.manage`: create, rename, close and reopen the organization's own accounts; `wallets.view`: see wallets and their holders; `wallets.manage`: create, close and reopen wallets; `personal.data.view`: see a merchant's identity document whole on the withholding summary; `entries.view`: see journal entries and balances; `entries.record`: record manual journal entries and reverse entries; `holds.view`: see holds; `holds.manage`: place, capture and release holds; `payments.view`: see incoming payments, their entries and their returns; `payments.return`: return an incoming payment to its payer; `payments.refund`: refund part or all of an incoming payment to its payer; `payouts.view`: see payouts, their batches and files, and the bank accounts wallets are paid out to; `payouts.request`: request and cancel payouts, and add and deactivate those bank accounts; `payout.batches.close`: close the payout batch before its scheduled cutoff and download batch files; `keys.view`: see the payment keys of wallets; `keys.manage`: register and cancel payment keys and generate their QR codes; `pricing.view`: see the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details, merchants' exceptions and their withholding summaries; `pricing.manage`: change the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details and merchants' exceptions; `webhooks.view`: see webhook destinations, never their secrets, and their deliveries with every attempt; `webhooks.manage`: create, pause, resume and disable webhook destinations, rotate their secrets and resend deliveries; `events.view`: see the system's health; `reconciliation.view`: see the reconciliation against the simulated instant-payment rail; `reconciliation.resolve`: propose the adjusting entry of a difference, withdraw one's own proposal, and read the rail's mailbox now; `reconciliation.approve`: approve or reject another member's proposed adjustment, which records its entry when approved; `tokens.view`: see the organization's API tokens; `tokens.manage`: create and revoke API tokens; `security.view`: read the security trail; `reports.view`: see and download the reports: statements, the trial balance and merchants' settlements; `seals.view`: see the ledger's seals; `seals.manage`: seal waiting entries now and verify the chain of seals; `invariants.view`: see the invariants' results and their failures; `invariants.evaluate`: evaluate the invariants now; `dashboard.view`: see the dashboard. |
| `items[].role` | string | The caller's role in the organization; for an API token, the role its creator holds now. `owner`: every permission; `admin`: every permission but `ownership.manage`; `operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every permission ending in `.view` but `personal.data.view`, `tokens.view` and `security.view`. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Person.

**Example**

```sh
curl -s -b jar -c jar "$API/organizations"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000029",
      "name": "Demo Marketplace SAS",
      "role": "owner",
      "permissions": [
        "organization.view",
        "organization.rename",
        "members.view"
      ],
      "createdAt": "2026-12-02T15:05:00Z"
    },
    {
      "id": "019ae000-0000-7000-8000-000000000051",
      "name": "Demo Wallet SAS",
      "role": "owner",
      "permissions": [
        "organization.view",
        "organization.rename",
        "members.view"
      ],
      "createdAt": "2026-12-02T15:05:00Z"
    }
  ]
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/organization.json) has them whole.

## `POST /api/v1/organizations`

**Creates an organization owned by the signed-in person**

Creates an organization with its starter chart of accounts and makes the signed-in person its owner. Answers 201 with the organization, the owner role and every permission.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| none; a session only | optional | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Idempotency-Key` | header | string | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `name` | string, required | The organization's name; at most 120 characters, kept without the spaces around it. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `createdAt` | string (date-time) | When the organization was created. |
| `id` | string (uuid) | The organization's identifier; send it in the `Organization-Id` header to act on the organization. |
| `name` | string | The organization's name. |
| `permissions` | string[] | What the caller may do in the organization: for a person, every permission their role grants; for an API token, its scopes that its creator's role grants, never one only a person holds. The codes come in the order listed here. `organization.view`: see the organization; `organization.rename`: change its name; `members.view`: see the members and their roles; `members.manage`: invite members, cancel invitations, change roles and remove members; `ownership.manage`: grant the owner role, or change or remove an owner; `accounts.view`: see the chart of accounts and the currencies; `accounts.manage`: create, rename, close and reopen the organization's own accounts; `wallets.view`: see wallets and their holders; `wallets.manage`: create, close and reopen wallets; `personal.data.view`: see a merchant's identity document whole on the withholding summary; `entries.view`: see journal entries and balances; `entries.record`: record manual journal entries and reverse entries; `holds.view`: see holds; `holds.manage`: place, capture and release holds; `payments.view`: see incoming payments, their entries and their returns; `payments.return`: return an incoming payment to its payer; `payments.refund`: refund part or all of an incoming payment to its payer; `payouts.view`: see payouts, their batches and files, and the bank accounts wallets are paid out to; `payouts.request`: request and cancel payouts, and add and deactivate those bank accounts; `payout.batches.close`: close the payout batch before its scheduled cutoff and download batch files; `keys.view`: see the payment keys of wallets; `keys.manage`: register and cancel payment keys and generate their QR codes; `pricing.view`: see the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details, merchants' exceptions and their withholding summaries; `pricing.manage`: change the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details and merchants' exceptions; `webhooks.view`: see webhook destinations, never their secrets, and their deliveries with every attempt; `webhooks.manage`: create, pause, resume and disable webhook destinations, rotate their secrets and resend deliveries; `events.view`: see the system's health; `reconciliation.view`: see the reconciliation against the simulated instant-payment rail; `reconciliation.resolve`: propose the adjusting entry of a difference, withdraw one's own proposal, and read the rail's mailbox now; `reconciliation.approve`: approve or reject another member's proposed adjustment, which records its entry when approved; `tokens.view`: see the organization's API tokens; `tokens.manage`: create and revoke API tokens; `security.view`: read the security trail; `reports.view`: see and download the reports: statements, the trial balance and merchants' settlements; `seals.view`: see the ledger's seals; `seals.manage`: seal waiting entries now and verify the chain of seals; `invariants.view`: see the invariants' results and their failures; `invariants.evaluate`: evaluate the invariants now; `dashboard.view`: see the dashboard. |
| `role` | string | The caller's role in the organization; for an API token, the role its creator holds now. `owner`: every permission; `admin`: every permission but `ownership.manage`; `operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every permission ending in `.view` but `personal.data.view`, `tokens.view` and `security.view`. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Body, JSON, Credential, Write, Person, Key optional.

**Example**

```sh
curl -s -X POST -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H 'Content-Type: application/json' "$API/organizations" \
  -d '{"name":"Demo Logistics El Poblado SAS"}'
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000050",
  "name": "Demo Logistics El Poblado SAS",
  "role": "owner",
  "permissions": [
    "organization.view",
    "organization.rename",
    "members.view"
  ],
  "createdAt": "2026-12-02T15:10:35Z"
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/organization.json) has them whole.
