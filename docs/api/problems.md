# Problem types

Every error of the API is an RFC 9457 problem (`application/problem+json`). The `type` member is
this page's address followed by `#` and one of the identifiers below; clients should switch on that
identifier, never on `title` or `detail`. Errors without a documented type use `about:blank` and are
described by their HTTP status alone.

| Identifier | Status | Meaning |
| --- | --- | --- |
| [invalid-request](#invalid-request) | 400 | One or more fields are not valid |
| [malformed-request](#malformed-request) | 400 | The body is missing or is not valid JSON |
| [password-too-long](#password-too-long) | 400 | The password exceeds 72 bytes in UTF-8 |
| [organization-required](#organization-required) | 400 | The `Organization-Id` header is missing |
| [authentication-required](#authentication-required) | 401 | The request has no valid session |
| [invalid-credentials](#invalid-credentials) | 401 | Wrong email or password |
| [csrf-token-invalid](#csrf-token-invalid) | 403 | The CSRF token is missing or wrong |
| [access-denied](#access-denied) | 403 | The request is not allowed |
| [permission-denied](#permission-denied) | 403 | The caller's role does not grant the action |
| [organization-not-found](#organization-not-found) | 404 | No such organization is available to the caller |
| [member-not-found](#member-not-found) | 404 | The user is not a member of the organization |
| [email-already-registered](#email-already-registered) | 409 | A user with that email exists |
| [already-a-member](#already-a-member) | 409 | The user already belongs to the organization |
| [last-owner](#last-owner) | 409 | The change would leave the organization without an owner |
| [user-not-registered](#user-not-registered) | 422 | Only registered users can be added as members |
| [internal-error](#internal-error) | 500 | An unexpected failure, logged on the server |

### invalid-request

The body was read but some fields break their constraints. The `errors` member lists each one:
`pointer` (a JSON Pointer to the field), `code` (the constraint, such as `NotBlank`, `Email` or
`Size`) and `detail`.

### malformed-request

The body is empty, is not JSON, or has a value of the wrong type (an unknown role, for instance).

### password-too-long

Passwords are hashed with bcrypt, which reads at most 72 bytes. Longer passwords are refused
instead of being silently truncated.

### organization-required

The endpoint acts on one organization, and the request did not say which one. Send its identifier
in the `Organization-Id` header.

### authentication-required

There is no session, or it has expired or been revoked. Sign in again.

### invalid-credentials

The email or the password is wrong. The answer does not say which.

### csrf-token-invalid

Writes from a browser must echo the `XSRF-TOKEN` cookie in the `X-XSRF-TOKEN` header. Fetch
`GET /api/v1/auth/csrf` to obtain the cookie.

### access-denied

The request is not allowed for the caller.

### permission-denied

The caller belongs to the organization, but their role does not grant the action. The `detail`
names the missing permission.

### organization-not-found

The organization does not exist, or the caller is not a member: both cases look the same, so that
nobody learns about organizations they do not belong to.

### member-not-found

The user is not a member of the active organization.

### email-already-registered

A user with that email address already exists.

### already-a-member

The user already belongs to the active organization.

### last-owner

An organization always keeps at least one owner: the last owner can be neither demoted nor removed.

### user-not-registered

Members are added by the email of an existing account; there is no account with that email.

### internal-error

An unexpected failure. Nothing about its cause is returned; the server logs it with the trace
identifier of the request.
