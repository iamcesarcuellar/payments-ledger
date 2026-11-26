# Problem types

Every error of the API is an RFC 9457 problem (`application/problem+json`). The `type` member is
this page's address followed by `#` and one of the identifiers below; clients should switch on that
identifier, never on `title` or `detail`. Errors without a documented type use `about:blank` and are
described by their HTTP status alone.

| Identifier | Status | Meaning |
| --- | --- | --- |
| [invalid-request](#invalid-request) | 400 | One or more fields are not valid |
| [malformed-request](#malformed-request) | 400 | The body is missing or is not valid JSON |
| [invalid-parameter](#invalid-parameter) | 400 | A query or path parameter is missing or not valid |
| [password-too-long](#password-too-long) | 400 | The password exceeds 72 bytes in UTF-8 |
| [organization-required](#organization-required) | 400 | The `Organization-Id` header is missing |
| [authentication-required](#authentication-required) | 401 | The request has no valid session |
| [invalid-credentials](#invalid-credentials) | 401 | Wrong email or password |
| [csrf-token-invalid](#csrf-token-invalid) | 403 | The CSRF token is missing or wrong |
| [access-denied](#access-denied) | 403 | The request is not allowed |
| [permission-denied](#permission-denied) | 403 | The caller's role does not grant the action |
| [organization-not-found](#organization-not-found) | 404 | No such organization is available to the caller |
| [member-not-found](#member-not-found) | 404 | The user is not a member of the organization |
| [account-not-found](#account-not-found) | 404 | No such account in the organization |
| [wallet-not-found](#wallet-not-found) | 404 | No such wallet in the organization |
| [email-already-registered](#email-already-registered) | 409 | A user with that email exists |
| [already-a-member](#already-a-member) | 409 | The user already belongs to the organization |
| [last-owner](#last-owner) | 409 | The change would leave the organization without an owner |
| [account-code-taken](#account-code-taken) | 409 | Another account of the organization uses that code |
| [parent-account-closed](#parent-account-closed) | 409 | The parent group is closed |
| [account-has-active-children](#account-has-active-children) | 409 | A group closes only after every account inside it |
| [system-account-locked](#system-account-locked) | 409 | System accounts are not renamed or closed |
| [wallet-account-locked](#wallet-account-locked) | 409 | Wallet accounts change only through their wallet |
| [wallet-already-exists](#wallet-already-exists) | 409 | The holder already has a wallet in that currency |
| [holder-kind-mismatch](#holder-kind-mismatch) | 409 | The external reference belongs to a holder of the other kind |
| [user-not-registered](#user-not-registered) | 422 | Only registered users can be added as members |
| [currency-not-supported](#currency-not-supported) | 422 | The currency is not one of the supported currencies |
| [parent-account-not-found](#parent-account-not-found) | 422 | The parent account does not exist in the organization |
| [parent-not-a-group](#parent-not-a-group) | 422 | Only groups have children |
| [parent-reserved-for-wallets](#parent-reserved-for-wallets) | 422 | Wallet groups hold only wallet accounts |
| [internal-error](#internal-error) | 500 | An unexpected failure, logged on the server |

### invalid-request

The body was read but some fields break their constraints. The `errors` member lists each one:
`pointer` (a JSON Pointer to the field), `code` (the constraint, such as `NotBlank`, `Email` or
`Size`) and `detail`. Rules that involve more than one field use codes of their own: `ParentPrefix`
(an account code must be its parent's code, a dot and 1 to 12 letters or digits), `NotNull` on
`currency` (a posting account needs one) and `Null` on `currency` or `balanceConstraint` (a group
has neither).

### malformed-request

The body is empty, is not JSON, or has a value of the wrong type (an unknown role, for instance).

### invalid-parameter

A query or path parameter is missing, has the wrong type (an identifier that is not a UUID), is out
of range (a `limit` above 200) or is not one of its documented codes. The `parameter` member names it.
A list cursor that was not returned by the API is refused the same way.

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

### account-not-found

No account with that identifier exists in the active organization.

### wallet-not-found

No wallet with that identifier exists in the active organization.

### email-already-registered

A user with that email address already exists.

### already-a-member

The user already belongs to the active organization.

### last-owner

An organization always keeps at least one owner: the last owner can be neither demoted nor removed.

### account-code-taken

Codes are unique inside an organization, and another account already uses that one.

### parent-account-closed

Accounts are created and reopened only inside an active group. Reopen the parent first.

### account-has-active-children

A group closes only once every account inside it is closed.

### system-account-locked

System accounts belong to the starter chart, and other parts of the ledger find them by their
purpose: they are never renamed or closed through the API.

### wallet-account-locked

The account belongs to a wallet and changes only through it, with `/api/v1/wallets/{id}`. The
`walletId` member names the wallet.

### wallet-already-exists

A holder has at most one wallet per currency, and the request asked for that one again: same holder
(found by its external reference) and same currency. Nothing was created; the `walletId` member
names the existing wallet.

### holder-kind-mismatch

The external reference belongs to a holder of the other kind (a customer when a merchant was asked
for, or the other way round). The `holderKind` member says which kind it is.

### user-not-registered

Members are added by the email of an existing account; there is no account with that email.

### currency-not-supported

The currency is not one of those listed by `GET /api/v1/currencies`.

### parent-account-not-found

The `parentId` of the new account does not exist in the active organization.

### parent-not-a-group

Only group accounts have children; the parent is a posting account.

### parent-reserved-for-wallets

The customer and merchant wallet groups hold only the wallet accounts that wallets create. Create a
wallet with `POST /api/v1/wallets` instead.

### internal-error

An unexpected failure. Nothing about its cause is returned; the server logs it with the trace
identifier of the request.
