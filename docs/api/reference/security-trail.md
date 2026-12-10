# Security trail

[Español](../../es/api/reference/security-trail.md)

Sign-ins, waits, sign-outs, tokens, invitations, roles and decisions: who, when, from where.

| Operation | Summary |
| --- | --- |
| [`GET /api/v1/organization/security-events`](#get-apiv1organizationsecurity-events) | Lists the organization's security events |

## `GET /api/v1/organization/security-events`

**Lists the organization's security events**

Answers the organization's security trail, newest first: sign-ins and their failures, the waits failures imposed, sign-outs, password changes and their failures, API tokens created and revoked, invitations, changes of role, removals and decisions on adjustments. An event about a person's own account appears in each organization they belong to at that moment. A failed sign-in with an e-mail address nobody registered, and a wait imposed on registrations, belong to no organization and never appear. No row of the trail ever changes or goes away.

| Permission | Idempotency-Key | Pages |
| --- | --- | --- |
| `security.view`; a session only | not read | by cursor |

**Parameters**

| Name | In | Type | Description |
| --- | --- | --- | --- |
| `cursor` | query | string | The `nextCursor` of the previous page; left out for the first page. |
| `limit` | query | integer (int32) | The page size, from 1 to 200; 50 when left out. |
| `Organization-Id` | header | string (uuid) | The organization the request acts on. Required with a session, whose member must belong to it; with an API token it may be left out, and any organization but the token's own is answered 404 organization-not-found. |

**Response** (`200`, `application/json`)

| Field | Type | Description |
| --- | --- | --- |
| `items` | object[] | The page's security events, newest first. |
| `items[].actorId` | string (uuid) | Who acted, of the kind `actorKind` names. Null on `sign_in_failed`, `sign_in_wait_imposed` and `registration_wait_imposed`. |
| `items[].actorKind` | string | The kind of actor `actorId` is; null when `actorId` is null. `person`: a person signed in with a session; `token`: an API token of the organization; `system`: the system itself, for what no person or token does. In this trail it is always `person` when set: only people do what the trail records. |
| `items[].address` | string | The IP address the request came from, as the API resolves it: an address a proxy forwards counts only when that proxy is trusted. Null for a row written outside a request. |
| `items[].id` | string (uuid) | The security event's identifier. |
| `items[].kind` | string | What happened. `signed_in`: a person signed in, a registration's first sign-in included; `sign_in_failed`: a sign-in with the e-mail address of the person in `userId` failed; `sign_in_wait_imposed`: a failed sign-in or a wrong current password imposed a wait on the account or on the IP address it came from; `registration_wait_imposed`: registrations from one IP address imposed a wait on it, a row of no organization that this trail never shows; `signed_out`: a person signed out; `password_changed`: a person changed their own password, and their other sessions ended; `password_change_failed`: a person gave a wrong current password, and their password did not change; `token_created`: a member created an API token; `token_revoked`: an API token was revoked, by a member or with its creator's removal; `member_invited`: a member invited an e-mail address with a role; `invitation_cancelled`: a member cancelled an open invitation; `invitation_accepted`: a person accepted an invitation and became a member; `role_changed`: a member's role changed; `member_removed`: a member was removed from the organization; `adjustment_approved`: a person approved a proposed adjustment, which recorded its entry; `adjustment_rejected`: a person rejected a proposed adjustment. |
| `items[].occurredAt` | string (date-time) | When the event happened, to the millisecond. |
| `items[].previousRole` | string | The role held before: on `role_changed` and `member_removed`; null on every other kind. `owner`: every permission; `admin`: every permission but `ownership.manage`; `operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every permission ending in `.view` but `personal.data.view`, `tokens.view` and `security.view`. |
| `items[].role` | string | The role given: the invitation's on `member_invited`, `invitation_cancelled` and `invitation_accepted`, the new one on `role_changed`; null on every other kind. `owner`: every permission; `admin`: every permission but `ownership.manage`; `operator`: a viewer's permissions, plus `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` and `reconciliation.resolve`; `viewer`: every permission ending in `.view` but `personal.data.view`, `tokens.view` and `security.view`. |
| `items[].subjectId` | string (uuid) | What the event is about besides a person: the API token on `token_created` and `token_revoked`, the invitation on `member_invited`, `invitation_cancelled` and `invitation_accepted`, the adjustment on `adjustment_approved` and `adjustment_rejected`; null on every other kind. |
| `items[].userId` | string (uuid) | The person whose account or membership the event is about; null on `token_created`, `token_revoked`, `member_invited`, `invitation_cancelled`, `adjustment_approved` and `adjustment_rejected`. |
| `items[].waitSeconds` | integer (int32) | The wait imposed, in whole seconds rounded up, at least 1. Null on every kind but `sign_in_wait_imposed` and `registration_wait_imposed`. |
| `nextCursor` | string | The cursor of the next page, passed back as `cursor`; null on the last page. |

**Errors**

None of its own; and [the common ones](README.md#errors-common-to-a-kind-of-operation) of its kinds: Any, API, Parameters, Credential, Permission, Organization.

**Example**

```sh
curl -s -b jar -c jar -H "Organization-Id: $ORG" "$API/organization/security-events?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000159",
      "kind": "member_removed",
      "occurredAt": "2026-12-02T15:11:40Z",
      "actorId": "019ac7a0-0000-7000-8000-000000000101",
      "actorKind": "person",
      "userId": "019ac7a0-0000-7000-8000-000000000104",
      "subjectId": null,
      "role": null,
      "previousRole": "operator",
      "waitSeconds": null,
      "address": "172.25.0.11"
    },
    {
      "id": "019ae000-0000-7000-8000-000000000160",
      "kind": "role_changed",
      "occurredAt": "2026-12-02T15:11:35Z",
      "actorId": "019ac7a0-0000-7000-8000-000000000101",
      "actorKind": "person",
      "userId": "019ac7a0-0000-7000-8000-000000000104",
      "subjectId": null,
      "role": "operator",
      "previousRole": "viewer",
      "waitSeconds": null,
      "address": "172.25.0.11"
    }
  ],
  "nextCursor": "EXAMPLE-cursor-9"
}
```
