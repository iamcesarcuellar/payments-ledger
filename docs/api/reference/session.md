# Session

[Español](../../es/api/reference/session.md)

Registering, signing in and out of the panel, and its CSRF token.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/auth/csrf`](#get-apiv1authcsrf) | Sets the CSRF cookie |
| [`POST /api/v1/auth/login`](#post-apiv1authlogin) | Signs a person in with their e-mail address and password |
| [`POST /api/v1/auth/logout`](#post-apiv1authlogout) | Signs the person out and clears the session's cookies |
| [`POST /api/v1/auth/register`](#post-apiv1authregister) | Registers a person with their first organization and signs them in |
| [`GET /api/v1/auth/settings`](#get-apiv1authsettings) | Gives the password's limits and whether sample accounts may exist |
| [`GET /api/v1/me`](#get-apiv1me) | Describes the signed-in person and the organizations they belong to |
| [`PUT /api/v1/me/password`](#put-apiv1mepassword) | Changes the signed-in person's own password |

## `GET /api/v1/auth/csrf`

**Sets the CSRF cookie**

Sets the CSRF cookie when the request carries none, and leaves one it carries as it is. Answers 204 with no body.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| none; no credential | not read | none |

**Response** (`204`)

No body.

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API.

**Example**

```sh
curl -s -b jar -c jar "$API/auth/csrf"
```

```http
HTTP/1.1 204
```

## `POST /api/v1/auth/login`

**Signs a person in with their e-mail address and password**

Checks the e-mail address and the password, then opens a session: the answer sets its cookie and a new CSRF cookie, and any session the request carried ends. The session ends 12 hours after sign-in, or after 2 hours without use, with the server's defaults. Open invitations of the e-mail address become memberships, and the security trail keeps the sign-in. The answer holds the person and every organization they belong to.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| none; no credential | not read | none |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `email` | string, required | The e-mail address the person registered with, compared trimmed and in lower case; at most 254 characters. |
| `password` | string, required | The person's password; at most 1,024 characters. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `organizations` | object[] | The organizations the person belongs to, by name, each with their role and the permissions it grants; empty when they belong to none. |
| `organizations[].createdAt` | string (date-time) | When the organization was created. |
| `organizations[].id` | string (uuid) | The organization's identifier; send it in the `Organization-Id` header to act on the organization. |
| `organizations[].name` | string | The organization's name. |
| `organizations[].permissions` | string[] | What the caller may do in the organization: for a person, every permission their role grants; for an API token, its scopes that its creator's role grants, never one only a person holds. The codes come in the order listed here. `organization.view`: see the organization; `organization.rename`: change its name; `members.view`: see the members and their roles; `members.manage`: invite members, cancel invitations, change roles and remove members; `ownership.manage`: grant the owner role, or change or remove an owner; `accounts.view`: see the chart of accounts and the currencies; `accounts.manage`: create, rename, close and reopen the organization's own accounts; `wallets.view`: see wallets and their holders; `wallets.manage`: create, close and reopen wallets; `personal.data.view`: see a merchant's identity document whole on the withholding summary; `entries.view`: see journal entries and balances; `entries.record`: record manual journal entries and reverse entries; `holds.view`: see holds; `holds.manage`: place, capture and release holds; `payments.view`: see incoming payments, their entries and their returns; `payments.return`: return an incoming payment to its payer; `payments.refund`: refund part or all of an incoming payment to its payer; `payouts.view`: see payouts, their batches and files, and the bank accounts wallets are paid out to; `payouts.request`: request and cancel payouts, and add and deactivate those bank accounts; `payout.batches.close`: close the payout batch before its scheduled cutoff and download batch files; `keys.view`: see the payment keys of wallets; `keys.manage`: register and cancel payment keys and generate their QR codes; `pricing.view`: see the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details, merchants' exceptions and their withholding summaries; `pricing.manage`: change the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details and merchants' exceptions; `webhooks.view`: see webhook destinations, never their secrets, and their deliveries with every attempt; `webhooks.manage`: create, pause, resume and disable webhook destinations, rotate their secrets and resend deliveries; `events.view`: see the system's health; `reconciliation.view`: see the reconciliation against the simulated instant-payment rail; `reconciliation.resolve`: propose the adjusting entry of a difference, withdraw one's own proposal, and read the rail's mailbox now; `reconciliation.approve`: approve or reject another member's proposed adjustment, which records its entry when approved; `tokens.view`: see the organization's API tokens; `tokens.manage`: create and revoke API tokens; `security.view`: read the security trail; `reports.view`: see and download the reports: statements, the trial balance and merchants' settlements; `seals.view`: see the ledger's seals; `seals.manage`: seal waiting entries now and verify the chain of seals; `invariants.view`: see the invariants' results and their failures; `invariants.evaluate`: evaluate the invariants now; `dashboard.view`: see the dashboard. |
| `organizations[].role` | string | The caller's role in the organization; for an API token, the role its creator holds now. `owner`: every permission; `admin`: every permission but `ownership.manage`; `operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every permission ending in `.view` but `personal.data.view`, `tokens.view` and `security.view`. |
| `user` | object | The signed-in person. |
| `user.displayName` | string | The person's name, as given at registration, without the spaces around it. |
| `user.email` | string | The e-mail address the person signs in with, trimmed and in lower case. |
| `user.id` | string (uuid) | The user's identifier. |

**Errors**

Of its own: [`invalid-credentials`](../problems.md#invalid-credentials) (401); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Body, JSON, Write.

**Example**

```sh
curl -s -X POST -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H 'Content-Type: application/json' "$API/auth/login" \
  -d '{"email":"demo@example.com","password":"password"}'
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "user": {
    "id": "019ac7a0-0000-7000-8000-000000000101",
    "email": "demo@example.com",
    "displayName": "Valentina Restrepo"
  },
  "organizations": [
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

Its lists are cut here to their first 3 items; [the example's file](../examples/session.json) has them whole.

## `POST /api/v1/auth/logout`

**Signs the person out and clears the session's cookies**

Ends the session the request carries, if any, and clears the session cookie and the CSRF cookie. The security trail keeps the sign-out. Answers 204, also when the request carries no session.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| none; no credential | not read | none |

**Response** (`204`)

No body.

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Write.

**Example**

```sh
curl -s -X POST -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" "$API/auth/logout"
```

```http
HTTP/1.1 204
```

## `POST /api/v1/auth/register`

**Registers a person with their first organization and signs them in**

Creates the person's account and a new organization that they own, with its starter chart of accounts; open invitations of their e-mail address become memberships too. Then it signs the person in: it opens a session, sets its cookie and a new CSRF cookie, and ends any session the request carried. Nothing is sent to the e-mail address to confirm it. Answers 201 with the person and every organization they belong to.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| none; no credential | not read | none |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `displayName` | string, required | The person's name, as the panel shows it; at most 120 characters, kept without the spaces around it. |
| `email` | string (email), required | The e-mail address the person will sign in with; at most 254 characters, kept trimmed and in lower case. No other account may have it. |
| `organizationName` | string, required | The name of the person's first organization, which they will own; at most 120 characters, kept without the spaces around it. |
| `password` | string, required | The password, from 15 to 128 characters with the server's defaults, counted as Unicode code points; `GET /api/v1/auth/settings` answers the limits. Refused when, ignoring case and the spaces around it, it is a common password, one piece written again and again (a common password or up to four characters), the e-mail address or its part before the @, the name given, or `payments-ledger` or `paymentsledger`. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `organizations` | object[] | The organizations the person belongs to, by name, each with their role and the permissions it grants; empty when they belong to none. |
| `organizations[].createdAt` | string (date-time) | When the organization was created. |
| `organizations[].id` | string (uuid) | The organization's identifier; send it in the `Organization-Id` header to act on the organization. |
| `organizations[].name` | string | The organization's name. |
| `organizations[].permissions` | string[] | What the caller may do in the organization: for a person, every permission their role grants; for an API token, its scopes that its creator's role grants, never one only a person holds. The codes come in the order listed here. `organization.view`: see the organization; `organization.rename`: change its name; `members.view`: see the members and their roles; `members.manage`: invite members, cancel invitations, change roles and remove members; `ownership.manage`: grant the owner role, or change or remove an owner; `accounts.view`: see the chart of accounts and the currencies; `accounts.manage`: create, rename, close and reopen the organization's own accounts; `wallets.view`: see wallets and their holders; `wallets.manage`: create, close and reopen wallets; `personal.data.view`: see a merchant's identity document whole on the withholding summary; `entries.view`: see journal entries and balances; `entries.record`: record manual journal entries and reverse entries; `holds.view`: see holds; `holds.manage`: place, capture and release holds; `payments.view`: see incoming payments, their entries and their returns; `payments.return`: return an incoming payment to its payer; `payments.refund`: refund part or all of an incoming payment to its payer; `payouts.view`: see payouts, their batches and files, and the bank accounts wallets are paid out to; `payouts.request`: request and cancel payouts, and add and deactivate those bank accounts; `payout.batches.close`: close the payout batch before its scheduled cutoff and download batch files; `keys.view`: see the payment keys of wallets; `keys.manage`: register and cancel payment keys and generate their QR codes; `pricing.view`: see the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details, merchants' exceptions and their withholding summaries; `pricing.manage`: change the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details and merchants' exceptions; `webhooks.view`: see webhook destinations, never their secrets, and their deliveries with every attempt; `webhooks.manage`: create, pause, resume and disable webhook destinations, rotate their secrets and resend deliveries; `events.view`: see the system's health; `reconciliation.view`: see the reconciliation against the simulated instant-payment rail; `reconciliation.resolve`: propose the adjusting entry of a difference, withdraw one's own proposal, and read the rail's mailbox now; `reconciliation.approve`: approve or reject another member's proposed adjustment, which records its entry when approved; `tokens.view`: see the organization's API tokens; `tokens.manage`: create and revoke API tokens; `security.view`: read the security trail; `reports.view`: see and download the reports: statements, the trial balance and merchants' settlements; `seals.view`: see the ledger's seals; `seals.manage`: seal waiting entries now and verify the chain of seals; `invariants.view`: see the invariants' results and their failures; `invariants.evaluate`: evaluate the invariants now; `dashboard.view`: see the dashboard. |
| `organizations[].role` | string | The caller's role in the organization; for an API token, the role its creator holds now. `owner`: every permission; `admin`: every permission but `ownership.manage`; `operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every permission ending in `.view` but `personal.data.view`, `tokens.view` and `security.view`. |
| `user` | object | The signed-in person. |
| `user.displayName` | string | The person's name, as given at registration, without the spaces around it. |
| `user.email` | string | The e-mail address the person signs in with, trimmed and in lower case. |
| `user.id` | string (uuid) | The user's identifier. |

**Errors**

Of its own: [`email-already-registered`](../problems.md#email-already-registered) (409), [`password-too-long`](../problems.md#password-too-long) (400), [`password-too-short`](../problems.md#password-too-short) (400), [`password-too-common`](../problems.md#password-too-common) (400); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Body, JSON, Write.

**Example**

```sh
curl -s -X POST -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H 'Content-Type: application/json' "$API/auth/register" \
  --data-binary @- <<'JSON'
{
  "displayName": "Sebastián Arango",
  "email": "sebastian.arango@example.com",
  "organizationName": "Tienda Demo Robledo SAS",
  "password": "an example passphrase from Medellín"
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "user": {
    "id": "019ae000-0000-7000-8000-000000000161",
    "email": "sebastian.arango@example.com",
    "displayName": "Sebastián Arango"
  },
  "organizations": [
    {
      "id": "019ae000-0000-7000-8000-000000000162",
      "name": "Tienda Demo Robledo SAS",
      "role": "owner",
      "permissions": [
        "organization.view",
        "organization.rename",
        "members.view"
      ],
      "createdAt": "2026-12-02T15:10:20Z"
    }
  ]
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/session.json) has them whole.

## `GET /api/v1/auth/settings`

**Gives the password's limits and whether sample accounts may exist**

Answers what the panel shows before anyone signs in: the shortest and the longest a new password may be, and whether the API runs as a local stack, where the demo's sample accounts may exist. Registration and a change of password apply these limits.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| none; no credential | not read | none |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `passwordMaxLength` | integer (int32) | The most characters a new password may have, counted as Unicode code points: 128 with the server's defaults. |
| `passwordMinLength` | integer (int32) | The fewest characters a new password may have, counted as Unicode code points: 15 with the server's defaults. |
| `sampleAccounts` | boolean | True when the API runs as a local stack, where the demo's sample accounts, whose password is published, may exist; false otherwise. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API.

**Example**

```sh
curl -s -b jar -c jar "$API/auth/settings"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "passwordMinLength": 15,
  "passwordMaxLength": 128,
  "sampleAccounts": true
}
```

## `GET /api/v1/me`

**Describes the signed-in person and the organizations they belong to**

Answers the signed-in person and every organization they belong to, with their role and the permissions it grants in each. Open invitations of their e-mail address become memberships first, and the security trail keeps each acceptance.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| none; a session only | not read | none |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `organizations` | object[] | The organizations the person belongs to, by name, each with their role and the permissions it grants; empty when they belong to none. |
| `organizations[].createdAt` | string (date-time) | When the organization was created. |
| `organizations[].id` | string (uuid) | The organization's identifier; send it in the `Organization-Id` header to act on the organization. |
| `organizations[].name` | string | The organization's name. |
| `organizations[].permissions` | string[] | What the caller may do in the organization: for a person, every permission their role grants; for an API token, its scopes that its creator's role grants, never one only a person holds. The codes come in the order listed here. `organization.view`: see the organization; `organization.rename`: change its name; `members.view`: see the members and their roles; `members.manage`: invite members, cancel invitations, change roles and remove members; `ownership.manage`: grant the owner role, or change or remove an owner; `accounts.view`: see the chart of accounts and the currencies; `accounts.manage`: create, rename, close and reopen the organization's own accounts; `wallets.view`: see wallets and their holders; `wallets.manage`: create, close and reopen wallets; `personal.data.view`: see a merchant's identity document whole on the withholding summary; `entries.view`: see journal entries and balances; `entries.record`: record manual journal entries and reverse entries; `holds.view`: see holds; `holds.manage`: place, capture and release holds; `payments.view`: see incoming payments, their entries and their returns; `payments.return`: return an incoming payment to its payer; `payments.refund`: refund part or all of an incoming payment to its payer; `payouts.view`: see payouts, their batches and files, and the bank accounts wallets are paid out to; `payouts.request`: request and cancel payouts, and add and deactivate those bank accounts; `payout.batches.close`: close the payout batch before its scheduled cutoff and download batch files; `keys.view`: see the payment keys of wallets; `keys.manage`: register and cancel payment keys and generate their QR codes; `pricing.view`: see the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details, merchants' exceptions and their withholding summaries; `pricing.manage`: change the fee and its VAT, the withholding rules, the release schedule, the withholding agent's details and merchants' exceptions; `webhooks.view`: see webhook destinations, never their secrets, and their deliveries with every attempt; `webhooks.manage`: create, pause, resume and disable webhook destinations, rotate their secrets and resend deliveries; `events.view`: see the system's health; `reconciliation.view`: see the reconciliation against the simulated instant-payment rail; `reconciliation.resolve`: propose the adjusting entry of a difference, withdraw one's own proposal, and read the rail's mailbox now; `reconciliation.approve`: approve or reject another member's proposed adjustment, which records its entry when approved; `tokens.view`: see the organization's API tokens; `tokens.manage`: create and revoke API tokens; `security.view`: read the security trail; `reports.view`: see and download the reports: statements, the trial balance and merchants' settlements; `seals.view`: see the ledger's seals; `seals.manage`: seal waiting entries now and verify the chain of seals; `invariants.view`: see the invariants' results and their failures; `invariants.evaluate`: evaluate the invariants now; `dashboard.view`: see the dashboard. |
| `organizations[].role` | string | The caller's role in the organization; for an API token, the role its creator holds now. `owner`: every permission; `admin`: every permission but `ownership.manage`; `operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every permission ending in `.view` but `personal.data.view`, `tokens.view` and `security.view`. |
| `user` | object | The signed-in person. |
| `user.displayName` | string | The person's name, as given at registration, without the spaces around it. |
| `user.email` | string | The e-mail address the person signs in with, trimmed and in lower case. |
| `user.id` | string (uuid) | The user's identifier. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Person.

**Example**

```sh
curl -s -b jar -c jar "$API/me"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "user": {
    "id": "019ac7a0-0000-7000-8000-000000000101",
    "email": "demo@example.com",
    "displayName": "Valentina Restrepo"
  },
  "organizations": [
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

Its lists are cut here to their first 3 items; [the example's file](../examples/session.json) has them whole.

## `PUT /api/v1/me/password`

**Changes the signed-in person's own password**

Checks the signed-in person's current password, then replaces it with the new one, which follows the rules of a registration. Every other session of the person ends, and the one that made the change goes on. A wrong current password counts as a failed sign-in of the account and of the IP address it came from. The security trail keeps the change, or the failure. Answers 204.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| none; a session only | not read | none |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `currentPassword` | string, required | The person's current password; at most 1,024 characters. |
| `newPassword` | string, required | The new password, under the rules of a registration: from 15 to 128 characters with the server's defaults, counted as Unicode code points. Refused when, ignoring case and the spaces around it, it is a common password, one piece written again and again (a common password or up to four characters), the person's e-mail address or its part before the @, their name, or `payments-ledger` or `paymentsledger`. |

**Response** (`204`)

No body.

**Errors**

Of its own: [`sample-account`](../problems.md#sample-account) (403), [`current-password-incorrect`](../problems.md#current-password-incorrect) (403), [`password-too-long`](../problems.md#password-too-long) (400), [`password-too-short`](../problems.md#password-too-short) (400), [`password-too-common`](../problems.md#password-too-common) (400); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Body, JSON, Credential, Write, Person.

**Example**

```sh
curl -s -X PUT -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H 'Content-Type: application/json' "$API/me/password" \
  --data-binary @- <<'JSON'
{
  "currentPassword": "an example passphrase from Medellín",
  "newPassword": "another example passphrase from Laureles"
}
JSON
```

```http
HTTP/1.1 204
```
