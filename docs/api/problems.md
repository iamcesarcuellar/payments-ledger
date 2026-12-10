# Problem types

[Español](../es/api/problems.md)

The catalogue of the API's errors: every type of problem the API and its simulators can answer, with its HTTP status, its
title and what it means, and then, type by type, when it comes and what a client does about it. It is for whoever
writes a system against the API and has to tell one error from another. The [API reference](reference/README.md) lists
the types each operation can answer, and the [API guide](README.md#errors) says in what order a request is checked.

Every error of the API is an RFC 9457 problem (`application/problem+json`). The `type` member is
this page's address followed by `#` and one of the identifiers below; clients should switch on that
identifier, never on `title` or `detail`. Errors without a documented type use `about:blank` and are
described by their HTTP status alone. Some types add members of their own, described below; a `pointer`
member is a JSON Pointer into the request body, such as `#/lines/1/amount`.

<!-- list: problems -->
| Identifier | Status | Title | Meaning |
| --- | --- | --- | --- |
| [invalid-request](#invalid-request) | 400 | The request is not valid | One or more fields are not valid |
| [malformed-request](#malformed-request) | 400 | The request body could not be read | The body is missing, is not valid JSON, or has a value of the wrong type |
| [invalid-parameter](#invalid-parameter) | 400 | Invalid parameter | A query or path parameter is missing or not valid |
| [password-too-long](#password-too-long) | 400 | Password too long | The password is longer than the longest allowed |
| [password-too-short](#password-too-short) | 400 | Password too short | The password is shorter than the shortest allowed |
| [password-too-common](#password-too-common) | 400 | Password too common | The password is one of the commonest, a repetition, or the person's own address or name |
| [organization-required](#organization-required) | 400 | Organization required | The `Organization-Id` header is missing |
| [statement-account-required](#statement-account-required) | 400 | Account required | A statement names one account or one wallet, not both |
| [idempotency-key-required](#idempotency-key-required) | 400 | Idempotency key required | The operation requires an `Idempotency-Key`, and the request has none |
| [idempotency-key-invalid](#idempotency-key-invalid) | 400 | Invalid idempotency key | The `Idempotency-Key` header does not have the documented shape |
| [rail-message-invalid](#rail-message-invalid) | 400 | Message not valid | A message to the rail endpoints is not the expected ISO 20022 or JSON message |
| [bank-file-invalid](#bank-file-invalid) | 400 | File not valid | Simulator: the body is not a batch file the simulated bank reads |
| [authentication-required](#authentication-required) | 401 | Authentication required | The request has no valid session and no API token |
| [token-invalid](#token-invalid) | 401 | Invalid API token | The API token is unknown, revoked or expired (the answer never says which) |
| [invalid-credentials](#invalid-credentials) | 401 | Invalid credentials | Wrong email or password |
| [rail-signature-invalid](#rail-signature-invalid) | 401 | Signature not valid | A rail message carries no valid, recent signature of a participant |
| [csrf-token-invalid](#csrf-token-invalid) | 403 | Invalid CSRF token | The CSRF token is missing or wrong |
| [access-denied](#access-denied) | 403 | Access denied | The security filters' fallback refusal, which no rule of the API answers today |
| [permission-denied](#permission-denied) | 403 | Permission denied | The caller's role, or an API token's scopes, do not grant the action |
| [person-required](#person-required) | 403 | A person is required | Only a person signed in does this; an API token cannot |
| [token-scope-not-held](#token-scope-not-held) | 403 | Scope not held | The creator of a token asks for a permission their role does not grant |
| [own-proposal](#own-proposal) | 403 | Own proposal | Whoever proposed an adjustment, or created the token that did, does not approve or reject it |
| [not-the-proposer](#not-the-proposer) | 403 | Not the proposer | Only whoever proposed an adjustment withdraws it |
| [current-password-incorrect](#current-password-incorrect) | 403 | Current password incorrect | The current password given to change it is wrong |
| [sample-account](#sample-account) | 403 | Sample account | A sample account of the local stack keeps the demo's password |
| [organization-not-found](#organization-not-found) | 404 | Organization not found | No such organization is available to the caller |
| [member-not-found](#member-not-found) | 404 | Member not found | The user is not a member of the organization |
| [invitation-not-found](#invitation-not-found) | 404 | Invitation not found | No such open invitation in the organization |
| [account-not-found](#account-not-found) | 404 | Account not found | No such account in the organization |
| [wallet-not-found](#wallet-not-found) | 404 | Wallet not found | No such wallet in the organization |
| [entry-not-found](#entry-not-found) | 404 | Entry not found | No such journal entry in the organization |
| [hold-not-found](#hold-not-found) | 404 | Hold not found | No such hold in the organization |
| [payment-not-found](#payment-not-found) | 404 | Payment not found | No such payment in the organization |
| [key-not-found](#key-not-found) | 404 | Key not found | No such payment key on the wallet |
| [withholding-rule-not-found](#withholding-rule-not-found) | 404 | Withholding rule not found | No such withholding rule in the organization |
| [refund-not-found](#refund-not-found) | 404 | Refund not found | No such refund of the payment |
| [payout-not-found](#payout-not-found) | 404 | Payout not found | No such payout in the organization |
| [payout-destination-not-found](#payout-destination-not-found) | 404 | Destination not found | No such bank account among the wallet's destinations |
| [payout-batch-not-found](#payout-batch-not-found) | 404 | Batch not found | No such payout batch in the organization |
| [webhook-not-found](#webhook-not-found) | 404 | Webhook not found | No such webhook destination in the organization |
| [webhook-delivery-not-found](#webhook-delivery-not-found) | 404 | Delivery not found | The webhook destination has no such delivery |
| [rail-participant-not-found](#rail-participant-not-found) | 404 | Participant not found | Simulator: no such participant |
| [rail-key-not-resolved](#rail-key-not-resolved) | 404 | Key not resolved | Simulator: no active key of the directory has that type and value |
| [rail-transfer-not-found](#rail-transfer-not-found) | 404 | Transfer not found | Simulator: no such transfer |
| [rail-fault-not-found](#rail-fault-not-found) | 404 | Fault not found | Simulator: no fault of that kind |
| [bank-account-not-found](#bank-account-not-found) | 404 | Account not found | Simulator: the participant has no account at the simulated bank |
| [bank-file-not-found](#bank-file-not-found) | 404 | File not found | Simulator: no such file of the simulated bank |
| [bank-batch-not-found](#bank-batch-not-found) | 404 | Batch not found | Simulator: the simulated bank received no such batch |
| [bank-fault-not-found](#bank-fault-not-found) | 404 | Fault not found | Simulator: the simulated bank has no fault of that kind |
| [webhook-receiver-not-found](#webhook-receiver-not-found) | 404 | Webhook receiver not found | Simulator: no webhook test receiver of that name |
| [settlement-file-not-found](#settlement-file-not-found) | 404 | Settlement file not found | No such settlement file in the organization |
| [difference-not-found](#difference-not-found) | 404 | Difference not found | No such difference in the organization's reconciliation |
| [adjustment-not-found](#adjustment-not-found) | 404 | Adjustment not found | No such proposed adjustment in the organization's reconciliation |
| [token-not-found](#token-not-found) | 404 | API token not found | No such API token in the organization |
| [seal-not-found](#seal-not-found) | 404 | Seal not found | No seal of that number in the organization |
| [rail-file-not-found](#rail-file-not-found) | 404 | Settlement file not found | Simulator: no such settlement file of the simulated rail for the participant |
| [rail-mailbox-fault-not-found](#rail-mailbox-fault-not-found) | 404 | Fault not found | Simulator: the rail's mailbox has no fault of that kind |
| [email-already-registered](#email-already-registered) | 409 | Email already registered | A user with that email exists |
| [already-a-member](#already-a-member) | 409 | Already a member | The user already belongs to the organization |
| [already-invited](#already-invited) | 409 | Already invited | The address has an open invitation to the organization |
| [last-owner](#last-owner) | 409 | Last owner | The change would leave the organization without an owner |
| [account-code-taken](#account-code-taken) | 409 | Account code taken | Another account of the organization uses that code |
| [parent-account-closed](#parent-account-closed) | 409 | Parent account closed | The parent group is closed |
| [account-has-active-children](#account-has-active-children) | 409 | Account has active children | A group closes only after every account inside it |
| [system-account-locked](#system-account-locked) | 409 | System account | System accounts are not renamed, closed or reopened |
| [wallet-account-locked](#wallet-account-locked) | 409 | Wallet account | Wallet accounts change only through their wallet |
| [wallet-already-exists](#wallet-already-exists) | 409 | Wallet already exists | The holder already has a wallet in that currency |
| [holder-kind-mismatch](#holder-kind-mismatch) | 409 | Holder kind mismatch | The external reference belongs to a holder of the other kind |
| [account-has-balance](#account-has-balance) | 409 | Account has a balance | A posting account or a wallet closes only at a zero balance |
| [entry-already-reversed](#entry-already-reversed) | 409 | Entry already reversed | The entry has been reversed already |
| [reversal-not-reversible](#reversal-not-reversible) | 409 | Reversals are not reversed | A reversal is never reversed |
| [hold-not-active](#hold-not-active) | 409 | Hold not active | The hold was captured, released or expired already |
| [hold-expired](#hold-expired) | 409 | Hold expired | The hold's expiry has come: it can no longer be captured |
| [holder-document-taken](#holder-document-taken) | 409 | Document taken | Another holder of the organization has that document |
| [holder-document-already-set](#holder-document-already-set) | 409 | Document already set | The holder's document was given already |
| [payment-not-returnable](#payment-not-returnable) | 409 | Payment not returnable | Only a completed or an unapplied payment is returned |
| [payment-already-returned](#payment-already-returned) | 409 | Payment already returned | The payment was returned already |
| [payment-return-in-progress](#payment-return-in-progress) | 409 | Return in progress | A return of the payment waits for the rail |
| [payment-has-refunds](#payment-has-refunds) | 409 | Payment has refunds | A payment with refunds pending or completed is not returned whole |
| [payment-not-refundable](#payment-not-refundable) | 409 | Payment not refundable | Only a completed payment, not returned and with no return pending, is refunded |
| [refund-exceeds-payment](#refund-exceeds-payment) | 409 | Refund exceeds the payment | The payment's refunds would add up to more than its amount |
| [payout-destination-already-exists](#payout-destination-already-exists) | 409 | Destination already exists | The bank account is an active destination of the wallet already |
| [payout-not-cancellable](#payout-not-cancellable) | 409 | Payout not cancellable | A payout is cancelled only before a batch takes it |
| [key-already-registered](#key-already-registered) | 409 | Key already registered | The key is in use on a wallet of the organization or by another account of the directory |
| [key-registration-in-progress](#key-registration-in-progress) | 409 | Registration in progress | A registration of that key on the wallet is still pending |
| [key-not-active](#key-not-active) | 409 | Key not active | Only an active key is cancelled or shown in a QR code, and a refused key is not activated |
| [rail-message-rejected](#rail-message-rejected) | 409 | Message rejected | A settlement notice the ledger refuses |
| [hold-from-operation](#hold-from-operation) | 409 | Hold resolved by its operation | A hold that comes from an operation is resolved only by that operation or by its expiry |
| [entry-from-operation](#entry-from-operation) | 409 | Entry undone by its operation | An entry an operation recorded is undone only by that operation |
| [webhook-not-active](#webhook-not-active) | 409 | Webhook not active | The webhook destination is paused or disabled for this action |
| [not-a-rail-participant](#not-a-rail-participant) | 409 | Not a participant of the rail | The organization is no participant of the rail yet: it has no settlement file |
| [difference-not-open](#difference-not-open) | 409 | Difference closed | Only an open difference takes a proposed adjustment |
| [adjustment-pending](#adjustment-pending) | 409 | Adjustment already proposed | The difference has a proposed adjustment waiting for its decision |
| [adjustment-not-pending](#adjustment-not-pending) | 409 | Adjustment decided | The proposed adjustment was decided or cancelled already |
| [token-name-taken](#token-name-taken) | 409 | Name taken | Another API token of the organization that is not revoked has that name |
| [rail-end-to-end-id-reused](#rail-end-to-end-id-reused) | 409 | End-to-end identifier reused | Simulator: an end-to-end identifier used again with other content |
| [rail-key-taken](#rail-key-taken) | 409 | Key taken | Simulator: the key belongs to another account of the directory |
| [bank-file-conflict](#bank-file-conflict) | 409 | Message used with other content | Simulator: the simulated bank has a file with that message and other content |
| [bank-deposit-reference-reused](#bank-deposit-reference-reused) | 409 | Deposit reference used | Simulator: a deposit reference used again with another amount |
| [request-too-large](#request-too-large) | 413 | Request too large | The body is larger than a request may carry |
| [currency-not-supported](#currency-not-supported) | 422 | Currency not supported | The currency is not one of the supported currencies |
| [parent-account-not-found](#parent-account-not-found) | 422 | Parent account not found | The parent account does not exist in the organization |
| [parent-not-a-group](#parent-not-a-group) | 422 | Parent is not a group | Only groups have children |
| [parent-reserved-for-wallets](#parent-reserved-for-wallets) | 422 | Parent reserved for wallets | Wallet groups hold only wallet accounts |
| [idempotency-key-reused](#idempotency-key-reused) | 422 | Idempotency key reused | The key was used for a different request |
| [too-few-lines](#too-few-lines) | 422 | Too few lines | An entry has at least two lines |
| [too-many-lines](#too-many-lines) | 422 | Too many lines | An entry has at most 100 lines |
| [entry-unbalanced](#entry-unbalanced) | 422 | Entry does not balance | Debits and credits differ in a currency |
| [unknown-account](#unknown-account) | 422 | Unknown account | A line, a hold or a capture's destination names an account that does not exist in the organization |
| [not-a-posting-account](#not-a-posting-account) | 422 | Not a posting account | A line names a group |
| [account-closed](#account-closed) | 422 | Account closed | A line names a closed account |
| [currency-mismatch](#currency-mismatch) | 422 | Currency mismatch | A line or a hold is not in its account's currency |
| [amount-out-of-range](#amount-out-of-range) | 422 | Amount out of range | An amount or a total is outside the documented limits |
| [insufficient-funds](#insufficient-funds) | 422 | Insufficient funds | An entry would take an account's available balance below zero |
| [account-takes-no-holds](#account-takes-no-holds) | 422 | Account takes no holds | Holds go only on active posting accounts that may not go negative |
| [insufficient-available-funds](#insufficient-available-funds) | 422 | Insufficient available funds | The hold asks for more than the account has available |
| [capture-exceeds-hold](#capture-exceeds-hold) | 422 | Capture exceeds the hold | A capture takes all of a hold or less |
| [capture-destinations-mismatch](#capture-destinations-mismatch) | 422 | Destinations do not add up to the capture | The destinations do not add up to the captured amount |
| [hold-expiry-out-of-range](#hold-expiry-out-of-range) | 422 | Expiry out of range | A hold lasts from 1 minute to 30 days |
| [document-invalid](#document-invalid) | 422 | Document not valid | A document number does not have its type's shape, or a NIT's check digit is wrong |
| [payment-amount-out-of-range](#payment-amount-out-of-range) | 422 | Amount out of range | A QR code's amount is from 1 minor unit to COP 12,110,000 by default |
| [wallet-takes-no-keys](#wallet-takes-no-keys) | 422 | Wallet takes no keys | Only active wallets in COP take payment keys |
| [key-type-not-allowed](#key-type-not-allowed) | 422 | Key type not allowed | The kind of key does not suit the wallet |
| [key-value-invalid](#key-value-invalid) | 422 | Key value not valid | A mobile or email key's value is not valid |
| [withholding-agent-required](#withholding-agent-required) | 422 | Withholding agent details required | A rule is switched on, and a summary made, only with the withholding agent's details |
| [withholding-rates-exceed-total](#withholding-rates-exceed-total) | 422 | Withholdings exceed the total | The rates of the withholding rules that are on would add up to more than 100 % |
| [too-many-withholding-rules](#too-many-withholding-rules) | 422 | Too many withholding rules | At most ten withholding rules are on at once |
| [release-delay-out-of-range](#release-delay-out-of-range) | 422 | Release delay out of range | A release delay is 0 or from 1 minute to 30 days |
| [wallet-not-a-merchant](#wallet-not-a-merchant) | 422 | Not a merchant's wallet | Exceptions, release delays, withholding summaries and settlements are for merchants' wallets |
| [merchant-document-required](#merchant-document-required) | 422 | Merchant's document required | A withholding summary needs the merchant's identity document |
| [wallet-takes-no-payouts](#wallet-takes-no-payouts) | 422 | Wallet takes no payouts | Only active wallets in COP add destinations and request payouts |
| [payout-destination-document-required](#payout-destination-document-required) | 422 | Holder's document required | A destination needs the holder's identity document |
| [payout-destination-inactive](#payout-destination-inactive) | 422 | Destination deactivated | The destination was deactivated |
| [payout-amount-out-of-range](#payout-amount-out-of-range) | 422 | Amount out of range | A payout is from COP 1,000 to COP 50,000,000 |
| [webhook-url-invalid](#webhook-url-invalid) | 422 | Invalid webhook URL | A webhook destination is an absolute http or https URL |
| [webhook-url-not-allowed](#webhook-url-not-allowed) | 422 | Webhook URL not allowed | A webhook destination's host resolves, and only to public addresses |
| [webhook-event-type-not-offered](#webhook-event-type-not-offered) | 422 | Event type not offered | Webhooks take the events of payments, returns, refunds, payouts and reconciliation only |
| [token-scope-people-only](#token-scope-people-only) | 422 | Scope only for people | A token asks for a permission only a person may hold |
| [token-expiry-out-of-range](#token-expiry-out-of-range) | 422 | Expiry out of range | A token expires from 1 minute to 366 days from now, or never |
| [report-period-too-long](#report-period-too-long) | 422 | Period too long | A report covers at most the longest period |
| [report-too-many-rows](#report-too-many-rows) | 422 | Too many rows | A report would carry more rows than one answer carries |
| [rail-qr-code-invalid](#rail-qr-code-invalid) | 422 | QR code not valid | Simulator: the content is not a payable QR code of the simulated rail |
| [too-many-requests](#too-many-requests) | 429 | Too many requests | Too many requests, failed sign-ins or registrations in a short time; the answer says how long to wait |
| [internal-error](#internal-error) | 500 | Internal error | An unexpected failure, logged on the server |
| [rail-unavailable](#rail-unavailable) | 503 | Rail unavailable | The rail did not answer; the ledger settles a pending operation with it on its own |
| [bank-unavailable](#bank-unavailable) | 503 | Bank unavailable | The bank gave no usable answer; no destination was added |
<!-- /list -->

### invalid-request

The body was read but some fields break their constraints. The `errors` member lists each one:
`pointer` (a JSON Pointer to the field), `code` (the constraint, such as `NotBlank`, `Email` or
`Size`) and `detail`. Rules that involve more than one field use codes of their own: `ParentPrefix`
(an account code must be its parent's code, a dot and 1 to 12 letters or digits), `NotNull` on
`currency` (a posting account needs one) and `Null` on `currency` or `balanceConstraint` (a group
has neither). The destinations of a capture add `NotHeldAccount` (captured money goes to another account
than the held one) and `Unique` (each destination account appears once). Prices add `NotNull` on `rate`
and `fixedAmount` (a fee that is on has both) and on `delaySeconds` (a release delay that is on has one),
`NotAboveMaximum` on `minimumAmount` (a fee's minimum above its maximum) and `AssertTrue` on `enabled` (a
release delay switched off for the organization as a whole). A token's scope that is no permission of the
product is refused with `Known` at its pointer. The simulators' own API has codes of its own: `Enrollment` (an
enrollment it cannot take, or a reference enrolled with another key), `Deposit`, `Faults` and `Request` (a body it
cannot take) and `Fault` (a fault's mode that is not `off`, `next` or `on`). Any text that carries the character U+0000,
which the database cannot keep, is refused with the code `Characters` at its pointer, before anything runs.

### malformed-request

The body is empty, is not JSON, or has a value of the wrong type (an unknown role, for instance).

### invalid-parameter

A query or path parameter is missing, has the wrong type (an identifier that is not a UUID), is out
of range (a `limit` above 200) or is not one of its documented codes. The `parameter` member names it.
A list cursor that was not returned by the API is refused the same way, and so is a query parameter whose
name or value carries the character U+0000. Every list and report that takes a period refuses one whose `from`
is not before its `to` with this problem on `to`.

### idempotency-key-required

Twelve operations require the `Idempotency-Key` header: recording an entry and reversing one, placing a hold
and capturing one, refunding a payment and returning one, requesting a payout, registering a payment key, and
proposing, approving, rejecting and withdrawing an adjustment. The key is of the client's choosing, new for each
operation and the same on every retry of it; the [API reference](reference/README.md) says, operation by
operation, whether the key is required, optional or not read. Nothing was executed. Releasing a hold is
idempotent by nature and takes none.

### idempotency-key-invalid

A key has 8 to 128 letters, digits, dots, underscores, colons or hyphens, such as a UUID. It may be sent
bare or as a Structured Field string (`Idempotency-Key: "8e03978e-40d5-43e8-bc93-6894a57f9324"`).

### password-too-long

A password has at most 128 characters, counted as Unicode code points, unless the server is configured otherwise; the
`maxLength` member gives the limit. A password of more than 1,024 characters is refused as `invalid-request` before
this check. `GET /api/v1/auth/settings` gives the limits of a password, so that a form can say them before it is sent.

### password-too-short

A password has at least 15 characters, counted as Unicode code points, unless the server is configured otherwise; the
`minLength` member gives the limit. Any characters count: there is no rule of upper case, digits or symbols, and a
phrase of a few words is a good password.

### password-too-common

The password is one of the passwords people use most (the list ships with the product), a repetition of a piece of up
to four characters or of a common password, or, ignoring case and the spaces around it, the person's own email address,
its part before the @, their name or the product's name (`payments-ledger` or `paymentsledger`). Choose another.

### organization-required

The endpoint acts on one organization, and a request with a session did not say which one: send its identifier in the
`Organization-Id` header. An API token acts on its own organization and may leave the header out.

### authentication-required

There is no session (or it has expired or been revoked) and no API token. Sign in again, or send an API token in
the `Authorization` header. This answer, `invalid-credentials` and `token-invalid` carry
`WWW-Authenticate: Bearer realm="payments-ledger"`. The worker's operations, which are not part of the API, answer the
same type without their operations token, with `realm="payments-ledger-worker"`.

### invalid-credentials

The email or the password is wrong. The answer does not say which, and it is the same whether or not anybody
registered with that address.

### csrf-token-invalid

Every write that carries no API token, signing in and registering included, must echo the CSRF cookie in the
`X-XSRF-TOKEN` header, and only there: a token sent as a parameter of the query or of a form is not read. A request
with an API token is not asked for one. The cookie is `XSRF-TOKEN` on plain HTTP and `__Host-XSRF-TOKEN`
when cookies are Secure. Fetch `GET /api/v1/auth/csrf` to obtain it. The token stays the same until the next sign-in
or registration, which sets a new one, or sign-out, which clears it; a session that expires leaves it as it is.

### access-denied

A refusal of the security filters that no other type explains, kept as their fallback. No rule of the API answers it
today: a role or a scope that does not grant an action is `permission-denied`, a write without its CSRF token is
`csrf-token-invalid`, and a request without a credential is `authentication-required`.

### permission-denied

The caller belongs to the organization, but their role does not grant the action; or an API token lacks the scope,
its creator's role no longer grants it, or only a person may hold it. The `detail` says which, and the
`permission` member names the missing permission.

### current-password-incorrect

`PUT /api/v1/me/password` was given a current password that is not the account's, and nothing changed. The session
goes on. Each one counts as a failed sign-in of the account and of the address, so past a few the next attempt waits
(`too-many-requests`), whether it is a sign-in or another change.

### sample-account

The demo's sample accounts, which exist only on a local stack, keep the password the demo publishes: the demo's data
and its rehearsals sign in with it. An account of one's own can change its password.

### organization-not-found

The organization does not exist, or the caller is not a member: both cases look the same, so that
nobody learns about organizations they do not belong to.

### member-not-found

The user is not a member of the active organization.

### invitation-not-found

The active organization has no open invitation with that identifier: it never existed, belongs to another
organization, or was accepted or cancelled already.

### account-not-found

No account with that identifier exists in the active organization.

### wallet-not-found

No wallet with that identifier exists in the active organization.

### entry-not-found

No journal entry with that identifier exists in the active organization.

### hold-not-found

No hold with that identifier exists in the active organization.

### email-already-registered

A user with that email address already exists. Registering is the one operation that tells it, since no e-mail confirms
an address; registrations are counted per address of the client (see [too-many-requests](#too-many-requests)).

### already-a-member

The address is a member's of the active organization already: there is nobody to invite.

### already-invited

The active organization has an open invitation for that address already. Cancel it to invite the address with
another role.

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
purpose: they are never renamed, closed or reopened through the API.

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

### account-has-balance

Closing a posting account or a wallet that holds money would hide it. Move the balance to another account
with an entry, then close it. The `accountId`, `currency` and `balance` members (minor units, on the
account's normal side) describe what it holds.

### entry-already-reversed

An entry is reversed once, by one entry that mirrors it. The `reversalId` member names that reversal
(it is null when two reversals of the same entry arrived at the same moment).

### reversal-not-reversible

A reversal undoes a mistake; reversing it would hide both. Record a new entry instead.

### hold-not-active

A hold is resolved once: captured, released or expired, and then it never changes. The capture asked for
was refused because the hold is resolved already, or the release because it was captured or expired (a
released hold is simply answered as it is). The `holdId` and `holdStatus` members name the hold and say
how it was resolved: `captured`, `released` or `expired`.

### hold-from-operation

The hold comes from an operation: a payment's release schedule (origin type `incoming_payment`), a return
(`payment_return`) or a refund (`payment_refund`). Only the module that placed it captures or releases it, so that the
ledger and the rail never disagree on what is set apart; at its expiry the worker still expires it, and its amount is
available again. Capturing or releasing it by hand is refused. The `holdId`, `originType` and `originId` members name the hold and the operation.

### entry-from-operation

The entry was recorded by an operation: an incoming payment (`incoming_payment`), a return (`payment_return`), a
step of a payout (`payout`), an approved reconciliation adjustment (`reconciliation_resolution`), or the capture of a
hold that comes from an operation, a return's or a refund's. Reversing it by hand would move money without telling the
rail or the bank; only its own module undoes it (a payment is undone by its return, a payout by the bank's answers).
Manual entries, and captures of holds placed by hand, are reversed through the API. The `entryId` member names the
entry, and `originType` and `originId` the operation (for a capture, the operation its hold comes from).

### hold-expired

The hold's expiry has come, so it can no longer be captured, whether or not the worker has marked it
expired yet: what it holds becomes available again when the worker marks it expired, which the worker looks
for every 5 seconds unless configured otherwise. The `holdId` and `expiresAt` members name the hold and its
expiry.

### request-too-large

The body is larger than a request may carry: 1 MiB at the API, 32 MiB at the simulator. A body that declares its
length is refused before it is read, and one sent without it is cut off where it passes the limit. The `maxBytes`
member gives the limit. A JSON body also nests at most 32 levels deep, and each list a request takes has a maximum of
its own; a body past those is a `malformed-request` or an `invalid-request`.

### currency-not-supported

The currency is not one of those listed by `GET /api/v1/currencies`.

### parent-account-not-found

The `parentId` of the new account does not exist in the active organization.

### parent-not-a-group

Only group accounts have children; the parent is a posting account.

### parent-reserved-for-wallets

The customer and merchant wallet groups hold only the wallet accounts that wallets create. Create a
wallet with `POST /api/v1/wallets` instead.

### idempotency-key-reused

The key was already used, in the last 24 hours and in the same organization (or, to create one, by the same
person), by a request with another caller, operation or body (compared by a fingerprint of the canonical JSON).
Nothing was executed. A request that only retries the first one, with the same key and the same body, is answered
with the first response instead, marked with the `Idempotent-Replayed: true` header.

### too-few-lines

A journal entry has at least two lines. The `minimum` member says how many.

### too-many-lines

A journal entry has at most 100 lines. The `maximum` member says how many.

### entry-unbalanced

In each currency of an entry, the debit lines add up to the credit lines. The `currency` member names the
currency that does not balance; `debits`, `credits` and `difference` (debits minus credits) are in its
minor unit.

### unknown-account

A line, a hold or a capture's destination names an account that does not exist in the active organization. The
`pointer` member points to that `accountId`, and `accountId` repeats it.

### not-a-posting-account

Only posting accounts receive entries; groups gather other accounts and hold none of their own. The
`pointer` and `accountId` members name the line and the account.

### account-closed

The account is closed and receives no entry until it is reopened. The `pointer` and `accountId` members
name the line and the account.

### currency-mismatch

Each line and each hold is in its account's currency, and so is each destination of a capture. The `pointer` member
points to the line's or the hold's `currency`, or to the destination's `accountId`; `accountId` names the account and
`accountCurrency` the currency it holds.

### amount-out-of-range

Amounts are JSON integers of the currency's minor unit (centavos for COP): from 1 to
999,999,999,999,999 per line, and an entry's total in each currency within the same limit. A decimal
number where an integer is expected is a `malformed-request`. The `pointer`, `minimum` and `maximum`
members locate the amount and the limits. Holds, captures and their destinations obey the same limits
and answer the same type. It also answers an entry that would take an account's total of debits or
credits past 9,007,199,254,740,991, the largest integer a JSON number carries exactly; then the problem
has no `pointer` and no `minimum`: `accountId` names the account and `maximum` is 9,007,199,254,740,991.
That holds for every account, the ones that may go negative included, and an account whose pending
movements could not be folded within that limit takes no more entries (ADR 132).

### insufficient-funds

The account may not go negative (wallets, for instance), and the entry would take its available balance
below zero: its balance minus what its holds set aside. Held money cannot be spent by an entry until its
hold is captured, released or expired. The database refused it and nothing was recorded. The `accountId` and
`currency` members name the account and the currency. A payout answers it when the wallet does not have its amount
available: money set apart by the release schedule or by any other hold does not leave.

### account-takes-no-holds

Holds are placed only on posting accounts that may not go negative (wallets, for instance) and are
active. The `reason` member says why this one takes none: `group` (groups hold no money of their own),
`closed` (reopen it first) or `no_balance_constraint` (the account may go negative, so nothing could be
kept apart on it). The `pointer` and `accountId` members name the field and the account. An account that
does not exist answers `unknown-account`, and one in another currency `currency-mismatch`.

### insufficient-available-funds

The hold asks for more than the account has available: its balance minus what its other holds already
set aside. The database refused it and nothing was held. The `accountId`, `currency` and `amount` members
(minor units) name the account and what was asked for. A return and a refund answer it when the wallet does not
have available what they take back, with nothing sent to the rail.

### capture-exceeds-hold

A capture takes all of a hold or less, never more. The `pointer` member is `#/amount`; `amount` is what the
capture asked for and `held` what the hold sets aside, both in minor units.

### capture-destinations-mismatch

The destinations of a capture receive exactly what it takes from the held account. The `pointer` member is
`#/destinations`; `captured` and `destinations` are the two totals in minor units, and `difference` is destinations
minus captured.

### hold-expiry-out-of-range

`expiresIn` is a number of seconds from 60 (1 minute) to 2,592,000 (30 days); without it a hold lasts
604,800 seconds (7 days). The `pointer` member is `#/expiresIn`, and `minimum` and `maximum` repeat the limits.

### document-invalid

A holder's document number must have the shape of its type: a CC or a CE is 3 to 10 digits without a leading
zero; a NIT is 5 to 15 digits followed by its check digit (with or without a hyphen before it), which must be the
one the NIT's check-digit algorithm gives for that number; a PP is 5 to 20 letters and digits. Dots and spaces are
left out. The `reason` member is `format` or `check_digit`; `documentType` names the type, and `pointer` says where
the request carried the number: `#/number` for a holder's document, `#/holder/document/number` when a wallet is
created with it (`POST /api/v1/wallets`), and `#/nit` for the withholding agent's details
(`POST /api/v1/pricing/agent`).

### holder-document-taken

A type and a number belong to one holder of an organization at most, and another holder already has them.

### holder-document-already-set

A holder's document is given once and then does not change. Giving the same document again answers the wallet as
it is; this one differs. The `documentType` member names the type the holder has.

### payment-not-found

No incoming payment with that identifier exists in this organization.

### payment-not-returnable

Only a completed payment (its money is in the wallet) or an unapplied one (its money waits in account 2600) is
returned. The `paymentId` and `paymentStatus` members name the payment and say where it stands.

### payment-already-returned

A payment is returned once, whole, and this one was. The `paymentId` member names it.

### payment-return-in-progress

A return of this payment was sent and waits for the rail's answer; its money stays apart meanwhile. The
`returnId` member names the return, and `paymentId` the payment. Ask for the payment again in a moment.

### payment-amount-out-of-range

A QR code's `amount` is from 1 minor unit to COP 12,110,000 (1,211,000,000 minor units) unless the server is
configured with another maximum. The `minimum` and `maximum` members repeat the limits in minor units, and `parameter`
is `amount`, the query parameter that carried it. A transfer the rail delivers above the maximum is not refused with this type: the ledger rejects it to the
rail with the reason AM02.

### withholding-rule-not-found

No withholding rule with that identifier exists in this organization.

### withholding-agent-required

A withholding rule is switched on, and a merchant's withholding summary is made, only once the organization has given
its details as withholding agent (legal name, NIT with its check digit, address and city) with
`POST /api/v1/pricing/agent`.

### withholding-rates-exceed-total

The rates of the withholding rules that are on, each as its version in force says, would add up to more than 100 %
(100000 thousandths of a percent). The `total` member gives what the rates would add up to and `maximum` the limit,
both in thousandths of a percent, and `pointer` is `#/rate`.

### too-many-withholding-rules

At most ten withholding rules are on at once, so that a payment's entry, with a pair of lines per charge, stays well
within the 100 lines an entry may have. Switch another rule off first. The `maximum` member repeats the limit, and
`pointer` is `#/enabled`.

### release-delay-out-of-range

A release delay is 0 seconds (the money is available as soon as the payment is credited) or from 60 seconds (1 minute)
to 2592000 seconds (30 days), the shortest and the longest life of a hold. The `minimum` and `maximum` members repeat
the range in seconds, and `pointer` is `#/delaySeconds`.

### wallet-not-a-merchant

Only merchants pay fees, have their money released on a schedule, receive withholding summaries and have a settlement
report: exceptions to the
organization's fee or release delay, and summaries, are asked for a merchant's wallet. The `walletId` member names the
wallet.

### merchant-document-required

A withholding summary names the merchant by its identity document, and the wallet's holder has none yet. Give it with
`PUT /api/v1/wallets/{walletId}/holder/document`. The `walletId` member names the wallet.

### key-not-found

No payment key with that identifier exists on the wallet.

### wallet-takes-no-keys

Payment keys go only on active wallets in COP, the only currency of the simulated instant-payment rail. The
`walletId` member names the wallet, and `reason` is `closed` or `currency` (`currency` when both apply).

### key-type-not-allowed

A `document` key takes the holder's document number, so the holder needs a document first (`reason`:
`no_document`); a `merchant_code` belongs to merchants only (`reason`: `not_a_merchant`). The `keyType` member names
the kind of key, and `pointer` is `#/type`.

### key-value-invalid

A `mobile` key is a Colombian mobile number, 10 digits that start with 3 (spaces, parentheses, hyphens and a
leading +57 are left out); an `email` key is an address with one @ and a dot after it, at most 64 characters once the
spaces around it are dropped, kept in lowercase. The `keyType` member names the kind of key, and `pointer` is
`#/value`. The ledger writes the value of the other kinds itself, and a request that gives one is `invalid-request`.

### key-already-registered

The key is already in use: on a wallet of this organization, this one included when the key is active or being
cancelled there (then `walletId` names that wallet), or by another account of the rail's directory (then there is no
`walletId`). The `keyType` member names the kind of key. A key belongs to one account at a time. A registration sent
again with the same Idempotency-Key that finds the key its first sending activated on this wallet is answered with that
key instead.

### key-registration-in-progress

A registration of that key on this wallet is pending and waits for the rail: another request's, or this request's own
when it is sent again with the same Idempotency-Key more than 60 seconds after the first time. The `keyId` member names
the key. Try again in a minute or two: the ledger settles a registration the rail did not finish once it is two minutes
old, by default.

### key-not-active

Only an active key is cancelled or shown in a QR code. A QR code is refused for a key that is pending, cancelling,
cancelled or refused, and a cancellation for one that is pending or refused; cancelling a cancelled key answers it as it
is. A registration gets it when its key was refused before the request could activate it, by another request with the
same Idempotency-Key or by the ledger's worker. The `keyId` member names the key, and `keyStatus` says where it stands.

### rail-unavailable

The instant-payment rail did not answer in time. Nothing was left half-done: a key the rail may have registered is
taken out of its directory, and an operation it may have settled is asked about and completed by the ledger on its
own. Try again in a moment. Reading the mailbox now (`POST /api/v1/reconciliation/mailbox/read`) answers it too when the
rail does not answer; the worker reads every mailbox again on its own. Listing the banks, adding a payout destination
and cutting a batch of payouts answer it when the organization's enrolment at the simulated rail fails: nothing is
settled later then, and the request is sent again.

### rail-signature-invalid

On the rail's endpoints (`/rail/v1`, on the ledger and on the simulator) and the simulated bank's (`/bank/v1`): the message
carries no valid signature of a participant, its signature was made more than 30 seconds away from the receiver's
clock, or it is signed for a participant the receiver does not know. The panel's session counts for nothing there. The
answer carries `WWW-Authenticate: Rail-Signature realm="rail"`. See ADR 42 for the headers and what they sign.

### rail-message-invalid

On the rail's endpoints: the body is not the message expected there (a pacs.008, pacs.002, pacs.004 or pacs.028
with the structure the simulated rail uses, or a JSON key registration), or it is addressed to another participant. A
settlement notice to the ledger whose TxSts is neither ACSC nor RJCT is refused too. On
the simulated bank's endpoints: a JSON request of the outbox or of a batch's state that cannot be read.

### rail-message-rejected

On the ledger's rail endpoints: a settlement notice the ledger does not apply. The `reason` member says why:
`unknown_payment` (no payment has that transaction), `not_accepted` (the payment was rejected or never accepted) or
`contradicts_outcome` (it says the opposite of how the payment already ended). Such notices are counted.

### rail-participant-not-found

The simulated rail's own API: no participant has that identifier.

### rail-key-not-resolved

The simulated rail's own API: no active key of the directory has that type and value. Cancelled keys never resolve.

### rail-transfer-not-found

The simulated rail's own API: no transfer has that identifier.

### rail-qr-code-invalid

The simulated rail's own API: the content cannot be paid. The `reason` member is `format` (it does not split into
data objects), `crc` (its CRC-16 does not match), `not_simulated_rail` (no merchant account template with the
simulator's identifier), `amount` (a dynamic code without a valid amount) or `amount_mismatch` (a payment of a
dynamic code with another amount).

### rail-end-to-end-id-reused

The simulated rail's own API: the external participant already sent an order with that end-to-end identifier and
other content (AM05, Duplication). The same identifier with the same content answers the same transfer.

### rail-fault-not-found

The simulated rail's own API: the faults are `reject`, `slow_delivery`, `slow_confirmation`, `duplicate`,
`drop_response` and `drop_confirmation`.

### rail-key-taken

On the simulator's directory endpoint: the key belongs to another account in the directory.

### refund-not-found

No refund with that identifier belongs to the payment.

### payment-not-refundable

Only a completed payment is refunded: its money reached a wallet, it was not returned whole, and no whole return of it
waits for the rail. The `reason` member is `returned`, `return_in_progress` or `not_completed` (an unapplied payment's
money waits in 2600 and goes back by a return); `paymentId` names the payment.

### refund-exceeds-payment

What a payment's refunds pending and completed add up to never exceeds its amount, and this refund would take them
beyond it. The `refundable` member says how much is left to refund, in minor units; `paymentId` names the payment,
and `pointer` is `#/amount`.

### payment-has-refunds

A payment is either refunded in parts or returned whole: this one has refunds pending or completed, so it is not
returned. The `paymentId` member names it.

### payout-not-found

No payout with that identifier exists in this organization.

### payout-destination-not-found

No bank account with that identifier is a destination of the wallet: it does not exist, or it belongs to another wallet.

### payout-batch-not-found

No payout batch with that identifier exists in this organization.

### wallet-takes-no-payouts

Destinations are added, and payouts requested, only for active wallets in COP. The `reason` member is `closed` or
`currency`; `walletId` names the wallet.

### payout-destination-document-required

A destination copies the name and the identity document of the wallet's holder, and the holder has no document yet.
Give it with `PUT /api/v1/wallets/{walletId}/holder/document`. The `walletId` member names the wallet.

### payout-destination-inactive

The destination was deactivated and takes no more payouts. The `destinationId` member names it, and `pointer` is
`#/destinationId`.

### payout-destination-already-exists

That bank account (the same bank and number) is an active destination of the wallet already. The `destinationId`
member names it.

### payout-amount-out-of-range

A payout is from COP 1,000 to COP 50,000,000 (100,000 to 5,000,000,000 minor units), rules of this product set by
properties. The `minimum` and `maximum` members repeat the limits in minor units, and `pointer` is `#/amount`.

### payout-not-cancellable

A payout is cancelled only while no batch has taken it. The `payoutStatus` member says where it stands; `payoutId`
names it. Cancelling a cancelled payout answers it as it is.

### bank-unavailable

The simulated bank gave no usable directory when it was asked for one: no answer in time, an error, an answer without a
valid signature, or a body the ledger could not read. No destination was added, though the organization may have become
a participant of the simulated rail. Try again in a moment.

### bank-file-invalid

On the simulated bank's endpoints (`/bank/v1`): the body is not a pain.001.001.09 the bank reads. It needs one or more
transactions in COP, each with a creditor bank, an account, a name and an end-to-end identifier of its own, and a
number of transactions and a control sum that match them.

### bank-file-conflict

On the simulated bank's endpoints: the bank received a file with that message identifier and other content. The same
message with the same bytes answers the same receipt. The `messageId` member names the message.

### bank-deposit-reference-reused

The simulated bank's own API: the account has a deposit with that reference and another amount. A reference is used
once per account; the same reference and amount answer the same deposit.

### bank-account-not-found

The simulated bank's own API: the participant is no client of the bank. Only the ledger's participants of the
simulator are, and their account opens with their first deposit or batch.

### bank-file-not-found

The simulated bank's own API, or its endpoints: no file has that identifier, or it is not a published file of the
caller's outbox. The bank's own API serves only the files it published: a batch it received carries holders' documents
and accounts, and is whole in the ledger alone (ADR 180).

### bank-batch-not-found

On the simulated bank's endpoints: the bank received no batch with that message identifier from the caller.

### bank-fault-not-found

The simulated bank's own API: its faults are `late_report`, `duplicate_report`, `lost_report` and `return_paid`.

### webhook-not-found

No webhook destination with that identifier exists in the organization.

### webhook-delivery-not-found

The webhook destination has no delivery with that identifier.

### webhook-not-active

The webhook destination is paused or disabled, so the action does not apply: a disabled destination is not paused, and
a delivery is resent only to an active destination; pausing a paused destination answers it as it is. Resume it first. The `webhookId` member names the
destination and `webhookStatus` says how it stands (`paused` or `disabled`).

### webhook-url-invalid

A webhook destination is an absolute `http` or `https` URL of at most 2000 characters once the spaces around it are
dropped, with a host, and without user information, a fragment or whitespace; an empty `url` gets this answer too, and a
missing one is `invalid-request`, as a missing `description` or `eventTypes` is. Where the address may point is the next check:
[webhook-url-not-allowed](#webhook-url-not-allowed).

### webhook-url-not-allowed

A webhook destination's host must resolve, and only to public addresses: an address inside a network (private,
loopback, link-local, shared, reserved, multicast or for documentation), or a name that resolves to one, is refused,
and so is a name that does not resolve, with the same answer. Each attempt checks the host again, on the addresses it
resolves to then, and connects only to those (ADR 170). A local stack names the receivers inside it that it calls, and
only a local stack may. Nothing was created.

### webhook-event-type-not-offered

A destination takes the events of payments, their returns, refunds, payouts and reconciliation
(`GET /api/v1/webhooks/event-types` lists them); movements, holds and seals are not offered, and a type that is not in
the catalogue of events is refused. The
`eventTypes` member lists the types that were refused. Nothing was created.

### webhook-receiver-not-found

The simulator's own API: no webhook test receiver has that name. Giving a receiver its secret
(`PUT /api/v1/webhook-receivers/<name>`) creates it.

### settlement-file-not-found

No settlement file of the organization has that identifier: the reconciliation's files are those taken from the
organization's mailbox at the rail.

### difference-not-found

No difference of the organization's reconciliation has that identifier.

### adjustment-not-found

No proposed adjustment of the organization's reconciliation has that identifier.

### own-proposal

Whoever proposed an adjustment, or created the API token that proposed it, never approves or rejects it: another
member with `reconciliation.approve` decides it, and the database refuses an adjustment decided by its proposer too. The `adjustmentId` member names it. An organization with a
single member cannot approve anything. Nothing changed.

### not-the-proposer

Only whoever proposed an adjustment withdraws it, while it is pending: the member or the API token that proposed it,
and not the member who created that token. The `adjustmentId` member names it.

### not-a-rail-participant

`POST /api/v1/reconciliation/mailbox/read`: the organization is not a participant of the simulated rail yet, so the rail
has no mailbox and no settlement file for it. It becomes one the first time the ledger needs the simulator for it:
when it registers a payment key, lists the banks payouts go to, adds a payout destination or cuts a batch with payouts
in it, whichever comes first.

### difference-not-open

Only an open difference takes a proposed adjustment. The `differenceId` member names it and `closedHow` says how it
closed: `adjusted`, `late` or `reversed`. Nothing was proposed.

### adjustment-pending

The difference has a proposed adjustment waiting for another member's decision; it takes another once that one is
rejected or withdrawn. The `differenceId` and `adjustmentId` members name them. Nothing was proposed.

### adjustment-not-pending

The proposed adjustment was approved, rejected, withdrawn, or cancelled because its difference closed on its own (late or
reversed). The `adjustmentStatus` member says which; `adjustmentId` names it. Nothing changed.

### rail-file-not-found

The simulator: no settlement file of the simulated rail has that identifier, for the participant that asks (its mailbox
lists its own files) or in the simulator's own API.

### rail-mailbox-fault-not-found

The simulator's own API: the rail's mailbox has one fault, `repeated_file`.

### token-invalid

The request carries an `Authorization: Bearer` header whose API token is not valid: unknown, revoked, expired, not of
the product's shape, or its creator is no longer a member of the organization. The answer is the same for every reason,
on purpose. A request with a Bearer header is authenticated by the token alone: a session cookie that comes with it is
never used instead.

### person-required

The operation is something a person does for themselves (their profile at `GET /api/v1/me`, their own password, the
organizations they belong to, creating an organization), and an API token called it. Tokens act only within their
organization.

### token-scope-not-held

A token never does more than the member who creates it: the request asks for scopes the creator's role does not grant.
The `scopes` member lists them. Nothing was created.

### token-scope-people-only

The request asks for scopes that only a person may hold: managing members and the ownership of the organization, seeing
and managing API tokens, reading the security trail, and approving or rejecting reconciliation adjustments (ADR 102).
The `scopes` member lists
them. Nothing was created. `GET /api/v1/organization/tokens/scopes` lists what a token may and may not have.

### token-expiry-out-of-range

A token expires at least a minute after it is created and at most 366 days after unless the server is configured
otherwise, or never (leave `expiresAt` out or null). The
`minimumSeconds` and `maximumDays` members repeat the range.

### token-name-taken

Two tokens of an organization that are not revoked never share a name. The `name` member repeats it. Revoke the other
one, or choose another name.

### token-not-found

No API token of the active organization has that identifier.

### statement-account-required

A statement is of one posting account (`accountId`) or of one wallet (`walletId`, its account): send exactly one of the
two.

### report-period-too-long

A report covers at most the longest period the server allows (366 days unless configured otherwise). The `maxDays`
member says it. Ask for a shorter period.

### report-too-many-rows

One answer of a report, JSON or CSV, carries at most a number of rows the server allows (100,000 unless configured
otherwise). The `rows` member says how many it would carry and `maxRows` the limit. Ask for a shorter period. Nothing was
written: a CSV is refused before its first byte.

### seal-not-found

No seal of the active organization has that number.

### too-many-requests

Too many requests in a short time, counted per session, per API token and, without either, per address; or too many
failed sign-ins of one account or from one address; or too many registrations from one address. Nothing was done. The
`Retry-After` header and the `retryAfter` member give the seconds to wait. Failed sign-ins wait longer each time, up to
a quarter of an hour unless the server is configured otherwise, and never lock an account for good; registrations from
one address wait longer each time too, up to an hour.

### internal-error

An unexpected failure. Nothing about its cause is returned; the server logs it with the trace
identifier of the request.
