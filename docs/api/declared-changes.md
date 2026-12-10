# Incompatible changes declared on purpose

[Español](../es/api/declared-changes.md)

The changes of `/api/v1` that an existing client would notice, for whoever writes a client against the API.
`make test-contracts` compares the OpenAPI document of a branch with main's and fails on one that is not declared here
(ADR 142); the guide's [What changes within /api/v1](README.md#what-changes-within-apiv1) says which changes are
incompatible and which are not. Declaring one here is a decision taken on purpose, with its date and its reason, before
the first release or with a new version of the API: each line below names the operations and the change, in oasdiff's
words where oasdiff reports it.

### 2026-12-10

- POST /api/v1/webhooks a body without `url`, `description` or `eventTypes` is refused `400 invalid-request`, with
  the field's pointer

  The operation checks its body as the document declares it (ADR 295). A missing `url` was `422 webhook-url-invalid`
  before; an empty one still is.

- GET /api/v1/wallets/{walletId}/payment-keys/{keyId}/qr-code `payment-amount-out-of-range` names the parameter
  (`parameter: amount`) instead of pointing into a body (`pointer: #/amount`)

- POST /api/v1/wallets `document-invalid` points at `#/holder/document/number`, where the request carries the number,
  instead of `#/number`

- GET /api/v1/accounts/{accountId}/movements/summary with `from` and no `to`, a start at or after the present is
  refused naming `from`, the parameter the request sent, instead of `to`

- GET /api/v1/reconciliation/proof before the organization's first reconciled file answers the balance of its clearing
  account as in transit, also before the ledger first reads its mailbox at the rail; it answered zeros then

- GET /api/v1/reports/merchant-settlement and its CSV: a payout cancelled within the period after its wallet closed
  shows the step `payout_cancelled`, credited to `payouts_to_return`, where its money went

  oasdiff sees none of these, since no shape changes; each is declared because a client could notice (ADR 295). Every
  `401 invalid-credentials` now carries `WWW-Authenticate: Bearer realm="payments-ledger"`, as the other `401` answers
  of the API do.

### 2026-12-09

- Five records had another record's members in the document, in every operation that reads or answers them, one line
  per change as oasdiff names it:
  - GET /api/v1/accounts/{accountId}/movements removed the optional property `projection/generation` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements removed the optional property `projection/measuredAt` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements removed the optional property `projection/name` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements removed the optional property `projection/rebuildFinishedAt` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements removed the optional property `projection/rebuildStartedAt` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements removed the optional property `projection/state` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements/summary removed the optional property `projection/generation` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements/summary removed the optional property `projection/measuredAt` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements/summary removed the optional property `projection/name` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements/summary removed the optional property `projection/rebuildFinishedAt` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements/summary removed the optional property `projection/rebuildStartedAt` from the response with the `200` status
  - GET /api/v1/accounts/{accountId}/movements/summary removed the optional property `projection/state` from the response with the `200` status
  - GET /api/v1/entries removed the optional property `items/items/totals/items/available` from the response with the `200` status
  - GET /api/v1/entries removed the optional property `items/items/totals/items/balance` from the response with the `200` status
  - GET /api/v1/entries removed the optional property `items/items/totals/items/held` from the response with the `200` status
  - POST /api/v1/entries removed the optional property `totals/items/available` from the response with the `200` status
  - POST /api/v1/entries removed the optional property `totals/items/balance` from the response with the `200` status
  - POST /api/v1/entries removed the optional property `totals/items/held` from the response with the `200` status
  - GET /api/v1/entries/trail removed the optional property `entries/items/totals/items/available` from the response with the `200` status
  - GET /api/v1/entries/trail removed the optional property `entries/items/totals/items/balance` from the response with the `200` status
  - GET /api/v1/entries/trail removed the optional property `entries/items/totals/items/held` from the response with the `200` status
  - GET /api/v1/entries/{entryId} removed the optional property `totals/items/available` from the response with the `200` status
  - GET /api/v1/entries/{entryId} removed the optional property `totals/items/balance` from the response with the `200` status
  - GET /api/v1/entries/{entryId} removed the optional property `totals/items/held` from the response with the `200` status
  - POST /api/v1/entries/{entryId}/reverse removed the optional property `totals/items/available` from the response with the `200` status
  - POST /api/v1/entries/{entryId}/reverse removed the optional property `totals/items/balance` from the response with the `200` status
  - POST /api/v1/entries/{entryId}/reverse removed the optional property `totals/items/held` from the response with the `200` status
  - GET /api/v1/health removed the optional property `invariants/evaluation` from the response with the `200` status
  - GET /api/v1/health removed the optional property `invariants/failures` from the response with the `200` status
  - GET /api/v1/health the `invariants/rules` response's property `type/format` changed from `array<object>` to `integer/int32` for status `200`
  - POST /api/v1/holds/{holdId}/capture added the new required request property `destinations/items/accountId`
  - POST /api/v1/holds/{holdId}/capture added the new required request property `destinations/items/amount`
  - POST /api/v1/holds/{holdId}/capture removed the request property `destinations/items/accountNumber`
  - POST /api/v1/holds/{holdId}/capture removed the request property `destinations/items/accountType`
  - POST /api/v1/holds/{holdId}/capture removed the request property `destinations/items/bankCode`
  - GET /api/v1/payouts removed the optional property `items/items/destination/holder/document` from the response with the `200` status
  - GET /api/v1/payouts removed the optional property `items/items/destination/holder/externalReference` from the response with the `200` status
  - GET /api/v1/payouts removed the optional property `items/items/destination/holder/id` from the response with the `200` status
  - GET /api/v1/payouts removed the optional property `items/items/destination/holder/kind` from the response with the `200` status
  - POST /api/v1/payouts removed the optional property `destination/holder/document` from the response with the `200` status
  - POST /api/v1/payouts removed the optional property `destination/holder/externalReference` from the response with the `200` status
  - POST /api/v1/payouts removed the optional property `destination/holder/id` from the response with the `200` status
  - POST /api/v1/payouts removed the optional property `destination/holder/kind` from the response with the `200` status
  - GET /api/v1/payouts/batches/{batchId} removed the optional property `payouts/items/destination/holder/document` from the response with the `200` status
  - GET /api/v1/payouts/batches/{batchId} removed the optional property `payouts/items/destination/holder/externalReference` from the response with the `200` status
  - GET /api/v1/payouts/batches/{batchId} removed the optional property `payouts/items/destination/holder/id` from the response with the `200` status
  - GET /api/v1/payouts/batches/{batchId} removed the optional property `payouts/items/destination/holder/kind` from the response with the `200` status
  - GET /api/v1/payouts/{payoutId} removed the optional property `destination/holder/document` from the response with the `200` status
  - GET /api/v1/payouts/{payoutId} removed the optional property `destination/holder/externalReference` from the response with the `200` status
  - GET /api/v1/payouts/{payoutId} removed the optional property `destination/holder/id` from the response with the `200` status
  - GET /api/v1/payouts/{payoutId} removed the optional property `destination/holder/kind` from the response with the `200` status
  - POST /api/v1/payouts/{payoutId}/cancel removed the optional property `destination/holder/document` from the response with the `200` status
  - POST /api/v1/payouts/{payoutId}/cancel removed the optional property `destination/holder/externalReference` from the response with the `200` status
  - POST /api/v1/payouts/{payoutId}/cancel removed the optional property `destination/holder/id` from the response with the `200` status
  - POST /api/v1/payouts/{payoutId}/cancel removed the optional property `destination/holder/kind` from the response with the `200` status
  - GET /api/v1/wallets/{walletId}/payout-destinations removed the optional property `items/items/holder/document` from the response with the `200` status
  - GET /api/v1/wallets/{walletId}/payout-destinations removed the optional property `items/items/holder/externalReference` from the response with the `200` status
  - GET /api/v1/wallets/{walletId}/payout-destinations removed the optional property `items/items/holder/id` from the response with the `200` status
  - GET /api/v1/wallets/{walletId}/payout-destinations removed the optional property `items/items/holder/kind` from the response with the `200` status
  - POST /api/v1/wallets/{walletId}/payout-destinations removed the optional property `holder/document` from the response with the `200` status
  - POST /api/v1/wallets/{walletId}/payout-destinations removed the optional property `holder/externalReference` from the response with the `200` status
  - POST /api/v1/wallets/{walletId}/payout-destinations removed the optional property `holder/id` from the response with the `200` status
  - POST /api/v1/wallets/{walletId}/payout-destinations removed the optional property `holder/kind` from the response with the `200` status
  - POST /api/v1/wallets/{walletId}/payout-destinations/{destinationId}/deactivate removed the optional property `holder/document` from the response with the `200` status
  - POST /api/v1/wallets/{walletId}/payout-destinations/{destinationId}/deactivate removed the optional property `holder/externalReference` from the response with the `200` status
  - POST /api/v1/wallets/{walletId}/payout-destinations/{destinationId}/deactivate removed the optional property `holder/id` from the response with the `200` status
  - POST /api/v1/wallets/{walletId}/payout-destinations/{destinationId}/deactivate removed the optional property `holder/kind` from the response with the `200` status

  The document kept one schema for each simple name of a record, and five pairs of records with the same name and other
  members shared one: a payout destination's holder was described with a wallet's holder's members, the destinations of
  a hold's capture with a payout destination's, an entry's totals with an account's, the movements' projection with the
  system health's, and the health's invariants with the invariants' own answer. The API read and answered the members of
  each record all along; the document now names each record apart and says its members (ADR 286). A client generated
  from the document before met members that never came, and would have sent a capture's destinations that the API
  refuses: nothing the API does changed.

- GET /api/v1/auth/csrf deleted the `query` request parameter `token`

  The document showed, as a required parameter of the query, the CSRF token that Spring Security gives the operation's
  method: the API never read one from the query (ADR 286).

### 2026-12-04

- GET /api/v1/organization/security-events added the new `password_changed` enum value to the `items/items/kind` response property for the response status `200`
- GET /api/v1/organization/security-events added the new `password_change_failed` enum value to the `items/items/kind` response property for the response status `200`

  A person now changes their own password (`PUT /api/v1/me/password`, ADR 205), and the security trail keeps each change
  and each wrong current password, as it keeps sign-ins. A client that switches on every kind it knows meets two more.

- Every operation that writes: a refusal of the database by a rule the operation does not expect is answered
  `500 internal-error`

  Registration, a token's creation, an account's creation, a holder's creation and document, and an entry's reversal
  answered their own `409` for any refusal of the database of the same kind, whichever rule had refused. They answer it
  now only when the rule that refused is the one the case is about; any other is an error of the server, logged and
  counted (ADR 206). oasdiff does not see it, since no shape changes; it is declared because a client could notice.

### 2026-12-02

- POST /api/v1/organization/members API removed without deprecation

  A member was added by the e-mail address of a registered account, and the answer told whether anybody had registered
  that address. People join through an invitation instead, `/api/v1/organization/invitations`, which answers the same
  whether or not anybody registered the e-mail address (ADR 156).

- POST /api/v1/organization/tokens the `scopes` request property's maxItems was set to `64`

  Every list a request takes has a most (ADR 162). There are 39 permissions, so a token that names each once stays well
  within it.

- components `DocumentResponse` `number`, `PaymentKeyResponse` and `KeyResponse` `value` of a document key,
  `PayerResponse` `account`, and `DestinationResponse` `accountNumber` and its holder's `documentNumber` are masked, in
  every operation that answers them

  Identity documents and bank accounts leave masked whoever asks, as `****` and their last characters (ADR 180): in the
  wallets and their holders, the payment keys, the payments, the payout destinations and the payouts, replayed answers
  included. The batch file for the bank and a key's QR code carry them whole, as before. oasdiff does not see it, since
  no shape changes; it is declared because a client that reads the values would notice.

- GET /api/v1/reports/withholding-summary the merchant's `document.number` is masked unless the reader holds
  `personal.data.view`

  The summary is where a merchant's document is needed whole, for its certificate; it is whole for owners and admins and
  for a token granted the new permission (ADR 180).

- The permissions' enum added the values `personal.data.view` and `security.view`, in every answer that lists
  permissions, one line per answer as oasdiff names it:
  - POST /api/v1/auth/login added the new `personal.data.view` enum value to the `organizations/items/permissions/items` response property for the response status `200`
  - POST /api/v1/auth/login added the new `security.view` enum value to the `organizations/items/permissions/items` response property for the response status `200`
  - POST /api/v1/auth/register added the new `personal.data.view` enum value to the `organizations/items/permissions/items` response property for the response status `200`
  - POST /api/v1/auth/register added the new `security.view` enum value to the `organizations/items/permissions/items` response property for the response status `200`
  - GET /api/v1/me added the new `personal.data.view` enum value to the `organizations/items/permissions/items` response property for the response status `200`
  - GET /api/v1/me added the new `security.view` enum value to the `organizations/items/permissions/items` response property for the response status `200`
  - GET /api/v1/organization added the new `personal.data.view` enum value to the `permissions/items` response property for the response status `200`
  - GET /api/v1/organization added the new `security.view` enum value to the `permissions/items` response property for the response status `200`
  - PATCH /api/v1/organization added the new `personal.data.view` enum value to the `permissions/items` response property for the response status `200`
  - PATCH /api/v1/organization added the new `security.view` enum value to the `permissions/items` response property for the response status `200`
  - GET /api/v1/organization/tokens/scopes added the new `personal.data.view` enum value to the `grantable/items` response property for the response status `200`
  - GET /api/v1/organization/tokens/scopes added the new `personal.data.view` enum value to the `peopleOnly/items` response property for the response status `200`
  - GET /api/v1/organization/tokens/scopes added the new `security.view` enum value to the `grantable/items` response property for the response status `200`
  - GET /api/v1/organization/tokens/scopes added the new `security.view` enum value to the `peopleOnly/items` response property for the response status `200`
  - GET /api/v1/organizations added the new `personal.data.view` enum value to the `items/items/permissions/items` response property for the response status `200`
  - GET /api/v1/organizations added the new `security.view` enum value to the `items/items/permissions/items` response property for the response status `200`
  - POST /api/v1/organizations added the new `personal.data.view` enum value to the `permissions/items` response property for the response status `200`
  - POST /api/v1/organizations added the new `security.view` enum value to the `permissions/items` response property for the response status `200`

  Two permissions: to see a merchant's document whole on its withholding summary, which a token may be granted, and to
  read the security trail, which only a person holds (ADR 180, 181). A client that lists permissions meets two new
  values; the document lists every permission in each list, so `security.view` shows among the values of `grantable`
  too, though no token is ever granted it.

- GET /api/v1/entries and the other operations that answer an entry's or a hold's `description`: the entries and holds
  recorded for payments, refunds, returns and payouts name the payment by the rail's identifier and the destination by
  its bank, no longer by the payer's or the holder's name

  An entry never changes, so a person's name in it could never be corrected or erased (ADR 180). Entries recorded before
  keep their descriptions. The `movement.recorded` event carries no description.

- GET /api/v1/webhooks/{webhookId}/deliveries/{deliveryId} an attempt's `outcome` value `unreachable` replaced the
  values `timeout` and `connection_error`, and its `durationMs` and `error` are null then

  An attempt that did not reach its destination told why and how long it waited: enough to map what listens where
  inside a network (ADR 172). It now says only that it was not reached, also for attempts made before the change.
  oasdiff does not see it, since the document lists no values of `outcome`; it is declared because a client that reads
  them would notice.

- POST /api/v1/webhooks a destination whose host resolves inside a network, or does not resolve, is refused with
  `webhook-url-not-allowed`

  Outside a local stack or the tests, webhooks are sent only to public addresses (ADR 170). A destination of that kind was accepted before; one created
  then keeps its record, and its attempts are refused before they connect, shown `unreachable`.

- GET /api/v1/reports/statement.csv, GET /api/v1/reports/trial-balance.csv and GET
  /api/v1/reports/merchant-settlement.csv a text that starts with `=`, `+`, `-`, `@`, a tab or a carriage return starts
  with an apostrophe

  So that a spreadsheet does not run it as a formula (ADR 166). Amounts and the other numbers do not change.
