# Members

[Español](../../es/api/reference/members.md)

The members of the organization, their roles, and the invitations that make them members.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/organization/invitations`](#get-apiv1organizationinvitations) | Lists the organization's open invitations |
| [`POST /api/v1/organization/invitations`](#post-apiv1organizationinvitations) | Invites an e-mail address to the organization with a role |
| [`DELETE /api/v1/organization/invitations/{invitationId}`](#delete-apiv1organizationinvitationsinvitationid) | Cancels an open invitation |
| [`GET /api/v1/organization/members`](#get-apiv1organizationmembers) | Lists the organization's members and their roles |
| [`PATCH /api/v1/organization/members/{userId}`](#patch-apiv1organizationmembersuserid) | Changes a member's role |
| [`DELETE /api/v1/organization/members/{userId}`](#delete-apiv1organizationmembersuserid) | Removes a member from the organization |

## `GET /api/v1/organization/invitations`

**Lists the organization's open invitations**

Answers the organization's open invitations, those neither accepted nor cancelled, newest first.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `members.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The items, in the order the operation's description gives. |
| `items[].email` | string | The e-mail address invited, trimmed and in lower case. |
| `items[].id` | string (uuid) | The invitation's identifier. |
| `items[].invitedAt` | string (date-time) | When the invitation was created. |
| `items[].invitedBy` | string (uuid) | The user identifier of the person who created the invitation. |
| `items[].role` | string | The role the person will hold once the invitation becomes a membership. `owner`: every permission; `admin`: every permission but `ownership.manage`; `operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every permission ending in `.view` but `personal.data.view`, `tokens.view` and `security.view`. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/organization/invitations"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000049",
      "email": "santiago.uribe@example.com",
      "role": "viewer",
      "invitedBy": "019ac7a0-0000-7000-8000-000000000101",
      "invitedAt": "2026-12-02T15:11:20Z"
    }
  ]
}
```

## `POST /api/v1/organization/invitations`

**Invites an e-mail address to the organization with a role**

Invites an e-mail address to the organization with a role. The invitation becomes a membership when the person with that address registers, signs in or calls GET /api/v1/me; nothing is sent to the address. The answer is the same whether or not anyone registered with it. The security trail keeps the invitation. Answers 201 with the invitation.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `members.manage`; a session only | optional | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |
| `Idempotency-Key` | header | string | A key of the client's choosing for this one operation (8 to 128 letters, digits, dots, underscores, colons or hyphens; a random UUID is usual), bare or as a Structured Field string. A key is kept for 24 hours, in the organization (or, when the request creates an organization, for the person): the same caller sending the same operation with the same body again is answered the first response, without a secret it showed once, and nothing is executed; any other request with the key, from another caller, to another operation or with another body, is answered 422 idempotency-key-reused. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `email` | string (email), required | The e-mail address to invite; at most 254 characters, kept trimmed and in lower case. |
| `role` | string, required | The role the person will hold once the invitation becomes a membership. `owner`: every permission; `admin`: every permission but `ownership.manage`; `operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every permission ending in `.view` but `personal.data.view`, `tokens.view` and `security.view`. |

**Response** (`201`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `email` | string | The e-mail address invited, trimmed and in lower case. |
| `id` | string (uuid) | The invitation's identifier. |
| `invitedAt` | string (date-time) | When the invitation was created. |
| `invitedBy` | string (uuid) | The user identifier of the person who created the invitation. |
| `role` | string | The role the person will hold once the invitation becomes a membership. `owner`: every permission; `admin`: every permission but `ownership.manage`; `operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every permission ending in `.view` but `personal.data.view`, `tokens.view` and `security.view`. |

**Errors**

Of its own: [`already-a-member`](../problems.md#already-a-member) (409), [`already-invited`](../problems.md#already-invited) (409); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Body, JSON, Credential, Write, Permission, Organization, Key optional.

**Example**

```sh
curl -s -X POST -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H "Organization-Id: $ORG" -H 'Content-Type: application/json' "$API/organization/invitations" \
  -d '{"email":"santiago.uribe@example.com","role":"viewer"}'
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000049",
  "email": "santiago.uribe@example.com",
  "role": "viewer",
  "invitedBy": "019ac7a0-0000-7000-8000-000000000101",
  "invitedAt": "2026-12-02T15:11:20Z"
}
```

## `DELETE /api/v1/organization/invitations/{invitationId}`

**Cancels an open invitation**

Cancels an open invitation, so that it never becomes a membership. The security trail keeps the cancellation. Answers 204.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `members.manage`; a session only | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `invitationId` | path | string (uuid), required | The invitation's identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`204`)

No body.

**Errors**

Of its own: [`invitation-not-found`](../problems.md#invitation-not-found) (404); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X DELETE -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H "Organization-Id: $ORG" "$API/organization/invitations/019ae000-0000-7000-8000-000000000049"
```

```http
HTTP/1.1 204
```

## `GET /api/v1/organization/members`

**Lists the organization's members and their roles**

Answers the organization's members with their roles, in the order they joined, the earliest first, then by e-mail address.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `members.view`; a session or an API token | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The items, in the order the operation's description gives. |
| `items[].displayName` | string | The member's name, as given at registration, without the spaces around it. |
| `items[].email` | string | The member's e-mail address, trimmed and in lower case. |
| `items[].joinedAt` | string (date-time) | When the person became a member: when they created the organization, or when their invitation became a membership. |
| `items[].role` | string | The member's role in the organization. `owner`: every permission; `admin`: every permission but `ownership.manage`; `operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every permission ending in `.view` but `personal.data.view`, `tokens.view` and `security.view`. |
| `items[].userId` | string (uuid) | The member's user identifier. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Credential, Permission, Organization.

**Example**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/organization/members"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "userId": "019ac7a0-0000-7000-8000-000000000101",
      "email": "demo@example.com",
      "displayName": "Valentina Restrepo",
      "role": "owner",
      "joinedAt": "2026-12-02T15:05:00Z"
    },
    {
      "userId": "019ac7a0-0000-7000-8000-000000000103",
      "email": "operator@example.com",
      "displayName": "Daniela Arango",
      "role": "operator",
      "joinedAt": "2026-12-02T15:05:00Z"
    },
    {
      "userId": "019ac7a0-0000-7000-8000-000000000102",
      "email": "admin@example.com",
      "displayName": "Santiago Ochoa",
      "role": "admin",
      "joinedAt": "2026-12-02T15:05:00Z"
    }
  ]
}
```

Its lists are cut here to their first 3 items; [the example's file](../examples/members.json) has them whole.

## `PATCH /api/v1/organization/members/{userId}`

**Changes a member's role**

Gives a member another role and answers the member. Giving the role they already hold changes nothing. The security trail keeps each change. The API tokens the member created keep their scopes, but from then on act within the new role.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `members.manage`; a session only | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `userId` | path | string (uuid), required | The member's user identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Request body** (`application/json`, required)

| Field | Type | Description |
| --- | --- | --- |
| `role` | string, required | The role the member will hold from now on. `owner`: every permission; `admin`: every permission but `ownership.manage`; `operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every permission ending in `.view` but `personal.data.view`, `tokens.view` and `security.view`. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `displayName` | string | The member's name, as given at registration, without the spaces around it. |
| `email` | string | The member's e-mail address, trimmed and in lower case. |
| `joinedAt` | string (date-time) | When the person became a member: when they created the organization, or when their invitation became a membership. |
| `role` | string | The member's role in the organization. `owner`: every permission; `admin`: every permission but `ownership.manage`; `operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every permission ending in `.view` but `personal.data.view`, `tokens.view` and `security.view`. |
| `userId` | string (uuid) | The member's user identifier. |

**Errors**

Of its own: [`member-not-found`](../problems.md#member-not-found) (404), [`last-owner`](../problems.md#last-owner) (409); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Body, JSON, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X PATCH -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H "Organization-Id: $ORG" -H 'Content-Type: application/json' "$API/organization/members/019ac7a0-0000-7000-8000-000000000104" \
  -d '{"role":"operator"}'
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "userId": "019ac7a0-0000-7000-8000-000000000104",
  "email": "viewer@example.com",
  "displayName": "Mateo Zuluaga",
  "role": "operator",
  "joinedAt": "2026-12-02T15:11:10Z"
}
```

## `DELETE /api/v1/organization/members/{userId}`

**Removes a member from the organization**

Removes a member from the organization and revokes every API token they created in it. The security trail keeps the removal and each token revoked. The person's account stays, and so do their other memberships. Answers 204.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `members.manage`; a session only | not read | none |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `userId` | path | string (uuid), required | The member's user identifier. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`204`)

No body.

**Errors**

Of its own: [`member-not-found`](../problems.md#member-not-found) (404), [`last-owner`](../problems.md#last-owner) (409); and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Write, Permission, Organization.

**Example**

```sh
curl -s -X DELETE -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H "Organization-Id: $ORG" "$API/organization/members/019ac7a0-0000-7000-8000-000000000104"
```

```http
HTTP/1.1 204
```
