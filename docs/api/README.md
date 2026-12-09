# API guide

Everything the panel does, but for its Simulator section, goes through this API, under `/api/v1`, and a system can do
the same with an API token of the organization and the scopes it needs, except what only a person does. There is one API: no second set of routes for
tokens. The OpenAPI document is served at `/api/v1/openapi`; it names, in each operation, the permission it asks for and
whether an API token may call it. The errors are listed in [problems.md](problems.md), the events in
[docs/events](../events/README.md).

The examples run against the local stack with the demo data (`make demo`), from a shell with `curl` and the usual text
tools (`awk`, `grep`, `sed`, `cut`), which pick a field out of an answer. Every organization, person and figure in them is
synthetic.

```sh
API=http://127.0.0.1:8700/api/v1
```

On the local cluster ([cluster](../operations/cluster.md)) the same examples run over HTTPS, with
`API=https://payments-ledger.localhost:8704/api/v1` and, from the repository's folder,
`export CURL_CA_BUNDLE=target/cluster/authority.crt`, so that curl trusts the certificate the cluster made for itself.

## Authentication

A request is authenticated by one of two credentials:

- **The panel's session**, a cookie set by `POST /api/v1/auth/login`. Every write with a session also sends the
  `X-XSRF-TOKEN` header with the value of the `XSRF-TOKEN` cookie (`GET /api/v1/auth/csrf` sets it), and only in that
  header: a token in the query or in a form does not count. Over HTTPS both cookies are Secure and carry the `__Host-`
  prefix: `__Host-ledger_session` and `__Host-XSRF-TOKEN`.
- **An API token**, in the `Authorization` header with the Bearer scheme. It is a bearer credential with scopes, of this
  product's own: it is not OAuth nor any other authorization standard. Whoever holds the secret can use it, so it is kept
  like a password. A request with a token needs no CSRF token, and no cookie: a request that carries a Bearer header is
  authenticated by the token alone.

An unknown, revoked or expired token is answered `401` with the problem `token-invalid`, the same for the three, on
purpose. A `401 token-invalid` or `authentication-required` carries `WWW-Authenticate: Bearer realm="payments-ledger"`.

A person signed in changes their own password with `PUT /api/v1/me/password`, giving the current one and the new one:
every other session of theirs ends, and this one goes on. A wrong current password counts as a failed sign-in. A
forgotten password has no way back through the API (ADR 185).

### Limits

Requests are counted per session, per API token, and per address of the client for a request with neither, a wrong
token included: a session or a token has 300 requests that come back at 20 a second, an address 60 that come back at one
a second, in each instance of the API. Failed sign-ins are counted per account and per address, and registrations per
address, by every instance at once; past a few, each attempt waits longer, up to a quarter of an hour for a sign-in.
Past any count the answer is `429 too-many-requests`, with the seconds to wait in `Retry-After` and in `retryAfter`.

A request body has at most 1 MiB (`413 request-too-large`), a JSON document nests at most 32 levels deep, and every list a
request takes has a most (ADR 162). An operation reads only the content type it declares
(`415` otherwise), and a method it does not take is answered `405`.

### Creating a token

Owners and admins create tokens in the panel (Tokens) or through the API, in person. The secret is `plt_` and 43
characters; it is shown once, in the answer that creates the token, and the server keeps only its SHA-256 and its first 12
characters. A repetition of the creation with the same `Idempotency-Key` answers the same token without its secret.

```sh
# Sign in as the demo owner, with the CSRF token that the session's writes echo.
curl -s -c jar -b jar -o /dev/null "$API/auth/csrf"
curl -s -c jar -b jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H 'Content-Type: application/json' \
  -d '{"email":"demo@example.com","password":"password"}' -o /dev/null "$API/auth/login"
ORG=$(curl -s -b jar "$API/organizations" | grep -o '"id":"[^"]*","name":"Demo Marketplace SAS"' | cut -d'"' -f4)

# A token that reads the organization, its wallets, payments, payouts, entries and reports, and places holds, for 30 days.
EXPIRES=$(date -u -d "@$(( $(date +%s) + 30 * 86400 ))" +%Y-%m-%dT%H:%M:%SZ)
curl -s -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H "Organization-Id: $ORG" \
  -H 'Content-Type: application/json' -H "Idempotency-Key: guide-token-$(date +%s)" \
  -d "{\"name\":\"guide-$(date +%s)\",\"scopes\":[\"organization.view\",\"wallets.view\",\"payments.view\",\"payouts.view\",\"entries.view\",\"reports.view\",\"holds.manage\"],\"expiresAt\":\"$EXPIRES\"}" \
  "$API/organization/tokens" | tee token.json
TOKEN=$(grep -o '"secret":"[^"]*"' token.json | cut -d'"' -f4) && rm token.json
```

A token:

- acts only within its own organization. The `Organization-Id` header may be left out; any organization but its own is
  answered `404 organization-not-found`, as for a person who is not a member;
- does at most what its scopes allow, and at most what the member who created it may do now: if that member's role loses a
  permission, the token loses it too, and if the member leaves the organization, their tokens are revoked;
- never holds what only a person does: managing members and the ownership of the organization, seeing and managing API
  tokens, reading the security trail, and approving or rejecting a reconciliation adjustment, whose dual approval is by
  two people. Asking for one of those scopes is answered `422 token-scope-people-only`, and for a scope the creator does
  not hold, `403 token-scope-not-held`. `GET /api/v1/organization/tokens/scopes` lists both sets. Three permission codes keep
  earlier names because tokens keep them as scopes: `keys.view` and `keys.manage` (a wallet's payment keys) and
  `events.view` (the system's health). A token may propose an adjustment; neither the token nor the person who created
  it approves that proposal;
- records what it does in its own name: the `recordedBy` of its entries, the `createdBy` of its holds and every field of
  that kind carry the token's identifier, and each comes with a `...Kind` field that says `person`, `token` or `system`.
  A token's identifier is a UUID version 8; a person's, a version 7; the system's, the nil UUID;
- remembers when it was last used, written at most once a minute; it is revoked (never deleted) with
  `POST /api/v1/organization/tokens/{tokenId}/revoke`.

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/organization"
curl -s -H "Authorization: Bearer $TOKEN" "$API/payments?limit=3"
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer plt_not-a-token" "$API/payments"   # 401
curl -s -H "Authorization: Bearer $TOKEN" "$API/organization/members"                              # permission-denied
```

### Roles and permissions

Each member of an organization has one role, and each role a fixed set of permissions. The last column says whether a
token may hold the permission as a scope. `make reference` writes this table from the code, and `make lint` fails when
the two differ ([ADR 278](../adr/0278-lists-that-come-from-the-code.md)).

<!-- list: permissions -->
| Permission | What it allows | `owner` | `admin` | `operator` | `viewer` | A token may hold it |
| --- | --- | --- | --- | --- | --- | --- |
| `organization.view` | See the organization and its settings. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `organization.rename` | Change the organization's name. | ✓ | ✓ |  |  | ✓ |
| `members.view` | See who belongs to the organization and with which role. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `members.manage` | Invite members, cancel their invitations, change their role and remove them. | ✓ | ✓ |  |  |  |
| `ownership.manage` | Grant the owner role, or change or remove a member who is an owner. | ✓ |  |  |  |  |
| `accounts.view` | See the chart of accounts and the currencies. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `accounts.manage` | Create, rename, close and reopen the organization's own accounts. | ✓ | ✓ |  |  | ✓ |
| `wallets.view` | See wallets and their holders. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `wallets.manage` | Create, close and reopen wallets. | ✓ | ✓ | ✓ |  | ✓ |
| `personal.data.view` | See a person's identity document whole where an answer must carry it whole: the merchant's document on the withholding certificate. Everywhere else documents and bank account numbers are masked, whoever asks (ADR 180). | ✓ | ✓ |  |  | ✓ |
| `entries.view` | See journal entries and the balances they produce. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `entries.record` | Record manual journal entries and reverse entries. | ✓ | ✓ |  |  | ✓ |
| `holds.view` | See holds: money set aside on an account until it is captured, released or expires. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `holds.manage` | Place holds, capture them and release them. | ✓ | ✓ |  |  | ✓ |
| `payments.view` | See incoming payments, their entries and their returns. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `payments.return` | Return an incoming payment to its payer through the rail. | ✓ | ✓ |  |  | ✓ |
| `payments.refund` | Refund part or all of an incoming payment to its payer through the rail. | ✓ | ✓ | ✓ |  | ✓ |
| `payouts.view` | See payouts, their batches and files, and the bank accounts wallets are paid out to. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `payouts.request` | Request and cancel payouts, and add and deactivate the bank accounts wallets are paid out to. | ✓ | ✓ | ✓ |  | ✓ |
| `payout.batches.close` | Close the payout batch at once, before the scheduled cutoff, and download batch files, which carry the holders' documents and bank account numbers. | ✓ | ✓ |  |  | ✓ |
| `keys.view` | See the payment keys of wallets. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `keys.manage` | Register and cancel the payment keys of wallets, and generate their QR codes. | ✓ | ✓ | ✓ |  | ✓ |
| `pricing.view` | See the fee on incoming payments, the VAT on it, the withholding rules, the release schedule, the withholding agent's details, merchants' exceptions and their withholding summaries. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `pricing.manage` | Change the fee, the VAT on it, the withholding rules, the release schedule, the agent's details and exceptions. | ✓ | ✓ |  |  | ✓ |
| `webhooks.view` | See the webhook destinations, never their secrets, and their deliveries with every attempt. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `webhooks.manage` | Create, pause, resume and disable webhook destinations, rotate their secrets and resend deliveries. | ✓ | ✓ |  |  | ✓ |
| `events.view` | See the system's health: what waits in the outbox, how far behind each consumer is, the projections and the background jobs, as counts and ages of the whole system, never another organization's data (ADR 116). | ✓ | ✓ | ✓ | ✓ | ✓ |
| `reconciliation.view` | See the reconciliation against the rail: the settlement files (and download them: they carry no personal data), their reconciliation, the differences with their history, and the proof that the clearing account balances. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `reconciliation.resolve` | Propose the adjusting entry of a difference, withdraw one's own proposal, and read the rail's mailbox now. | ✓ | ✓ | ✓ |  | ✓ |
| `reconciliation.approve` | Approve or reject another member's proposed adjustment; approving records its entry. | ✓ | ✓ |  |  |  |
| `tokens.view` | See the organization's API tokens: their names, scopes, status and last use, never their secrets. | ✓ | ✓ |  |  |  |
| `tokens.manage` | Create API tokens, whose secret is shown once, and revoke them. | ✓ | ✓ |  |  |  |
| `security.view` | See the organization's security trail: sign-ins and their failures, waits, sign-outs, tokens, invitations, roles, removals and decisions on adjustments, with who, when and from which address (ADR 181). | ✓ | ✓ |  |  |  |
| `reports.view` | See and download the reports: an account's or a wallet's statement, the trial balance and a merchant's settlement. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `seals.view` | See the seals of the ledger: what each covers, its fingerprints, and how many entries wait for one. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `seals.manage` | Seal now the entries that wait for a seal, and verify the organization's chain of seals. | ✓ | ✓ |  |  | ✓ |
| `invariants.view` | See the results of the organization's invariants, with their numbers, and the history of their failures. | ✓ | ✓ | ✓ | ✓ | ✓ |
| `invariants.evaluate` | Evaluate the organization's invariants now. | ✓ | ✓ |  |  | ✓ |
| `dashboard.view` | See the dashboard: the organization's balance by purpose, its accounting equation, the customer-funds indicator, its activity and what asks for attention (each item only to whoever may see what it is about). | ✓ | ✓ | ✓ | ✓ | ✓ |
<!-- /list -->

## The organization

Organization data is always scoped to one organization: with a session, the one in the `Organization-Id` header, of which
the person must be a member; with a token, the token's own. A person who is not a member of the organization gets the
same 404 as for one that does not exist. `GET /api/v1/organization` answers the active organization with what the caller
may do there (`permissions`).

Its owners and admins read its security trail, newest first and by pages, in person (a token never does):
`GET /api/v1/organization/security-events`. It keeps sign-ins and their failures, the waits those imposed, sign-outs,
password changes and their failures, tokens created and revoked, invitations, roles changed, members removed and
decisions on reconciliation adjustments: who, when and from which address (ADR 181, 205). No row of it ever changes or goes away.

## People's data

Identity documents and bank accounts leave masked, whoever asks: four asterisks, then the last characters, at most four
and never more than half of the value (`****0123`). That holds for a wallet's holder document, the value of a document
key (in the keys and in the payments to them; mobile and e-mail keys are shown as registered), a payer's account, and a
payout destination's account and its holder's document, in the destinations and in the payouts. A replayed answer is
masked too. The value is whole in three places only, where the work needs it whole: the merchant's document on its
withholding summary, with the permission `personal.data.view` (owners and admins, and a token granted it); the batch
file for the bank, with `payout.batches.close`; and a key's QR code, with `keys.manage` (ADR 180).

## Amounts, rates and dates

- Amounts are JSON integers of the currency's minor unit: centavos for COP (`150000` is COP 1,500.00) and cents for USD.
  Never a decimal: `10.5` where an integer is expected is refused. They go up to 999,999,999,999,999.
- Rates are JSON integers in thousandths of a percent: `1200` is 1.2 %.
- Instants are ISO 8601 in UTC; a query parameter takes one such as `2026-11-26T05:00:00Z`. A period is `[from, to)`: `from` included, `to` excluded. Colombia's time is UTC−5 (no daylight saving),
  so a day of Medellín starts at 05:00 UTC.

## Idempotency

An `Idempotency-Key` header is 8 to 128 letters, digits, dots, underscores, colons or hyphens, bare or as a Structured
Field string, and a random UUID is usual; the OpenAPI document shows it on each operation that takes one. Writes that
record money movements require it, except a payout's cancellation, which answers a payout already cancelled as it is.
Sending the same request again with the same key answers the first response again, byte for byte but without a secret
shown once, with `Idempotent-Replayed: true`, and executes nothing; the same key with another request is `422 idempotency-key-reused`. Keys are compared within the organization and
for the caller (the member, or the API token), and honoured for 24 hours.

```sh
CAFE_ACCOUNT=$(curl -s -H "Authorization: Bearer $TOKEN" "$API/wallets?q=Manila" | grep -o '"account":{"id":"[^"]*"' | sed -n 1p | cut -d'"' -f6)
KEY=guide-hold-$(date +%s)
for attempt in 1 2; do
  curl -s -D - -o /dev/null -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -H "Idempotency-Key: $KEY" \
    -d "{\"accountId\":\"$CAFE_ACCOUNT\",\"amount\":100,\"currency\":\"COP\",\"expiresIn\":60,\"description\":\"Guide example\"}" \
    "$API/holds" | grep -iE '^HTTP|^Location|^Idempotent-Replayed'
done
```

The second answer repeats the first (the same `Location`) with `Idempotent-Replayed: true`: one hold of COP 1.00, which
expires a minute later.

## Pagination

Long lists are paged by cursor, newest first unless an operation says otherwise: `limit` sets the page size, from 1 to
200 (`400 invalid-parameter` otherwise), and an answer that has more carries `nextCursor`, passed back as `cursor` for the next
page; the last page has none. A statement is paged the same way, oldest movement first. Seals page by number, with
`nextBefore` passed back as `before`.

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payments?limit=2" | grep -o '"nextCursor":[^,}]*'
```

## Errors

Every error is an RFC 9457 problem (`application/problem+json`) whose `type` is `about:blank` or ends in `#` and an
identifier documented in [problems.md](problems.md); a client switches on that identifier, never on `title` or `detail`, which are plain English for
developers. Some problems add members, such as `permission` on `permission-denied` or `pointer` on a field error.

A request is checked in one order, with a session as with a token: without a credential, 401; not a member of the
organization (or a token of another), 404; without the permission the operation declares (its `x-permission` in the
OpenAPI document), 403, before anything of the request's content is read, so a body that is not valid is not answered 400
to whoever may not call the operation; only then the content, 400 when it is not valid. The service checks the permission
again, with what some requests ask for besides.

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reports/trial-balance?currency=COP"   # invalid-parameter: it needs from
```

## Reports

Three reports, in JSON to read and in CSV to download (`.csv` after the name of the report). They are management reports of
this product, made with its example chart of accounts: not financial statements, not certificates, and not reports for any
authority. A report covers at most 366 days and one answer at most 100,000 rows; past either, it is refused with a problem
that names the limit. A CSV leaves as an attachment named by the service; in it, a text that starts with `=`, `+`, `-`,
`@`, a tab or a carriage return starts with an apostrophe, so that a spreadsheet keeps it as text instead of running it as
a formula (ADR 166). Amounts are written as numbers, untouched.

- `GET /api/v1/reports/statement?accountId=…` (or `walletId=…`) `&from=…&to=…`: the statement of an account, from the
  movements projection. It says whether it is complete: only once the period has ended and the projection holds every
  line of it, and the CSV of a complete period gives the same bytes every time.
- `GET /api/v1/reports/trial-balance?currency=COP&from=…&to=…`: the trial balance, from the ledger, read in one snapshot,
  with its three equalities and their numbers.
- `GET /api/v1/reports/merchant-settlement?walletId=…&from=…&to=…`: a merchant's settlement, tied to the ledger by its
  opening balance, what it adds, what it subtracts and its closing balance.

A merchant's withholding summary for a year is a report of its own, with the permission `pricing.view`:
`GET /api/v1/reports/withholding-summary?walletId=…&year=2026`. It gathers what a certificate needs; it is not one.

```sh
FROM=$(date -u -d "$(date +%Y-%m-01) 05:00" +%Y-%m-%dT%H:%M:%SZ)
FLORES=$(curl -s -H "Authorization: Bearer $TOKEN" "$API/wallets?q=Flores" | grep -o '"items":\[{"id":"[^"]*"' | cut -d'"' -f6)
curl -s -H "Authorization: Bearer $TOKEN" "$API/reports/trial-balance?currency=COP&from=$FROM" | grep -o '"checks":.*'
curl -s -H "Authorization: Bearer $TOKEN" "$API/reports/merchant-settlement?walletId=$FLORES&from=$FROM" | grep -o '"checks":\[[^]]*\]'
curl -s -H "Authorization: Bearer $TOKEN" -o statement.csv "$API/reports/statement.csv?walletId=$FLORES&from=$FROM"
```

## The sealed ledger

Every entry ends in one seal of its organization, and only in one. `GET /api/v1/seals` lists them,
`GET /api/v1/seals/{number}` gives one with the identifiers of its entries, in order, and `GET /api/v1/seals/status`
says how many entries wait for one and since when; owners and admins (and tokens with
`seals.manage`) seal now with `POST /api/v1/seals` and verify the chain with `GET /api/v1/seals/verification`. Sealing
leaves evidence of alteration: it shows later that a sealed entry did not change. It does not prevent changing it, it is
not a digital signature, it carries no third party's timestamp nor any external anchor, and it does not detect someone who
controls the database, rewrites the whole chain and is not faced with a copy of the last fingerprint. Each seal also leaves
as an event of `ledger.seals.v1`, so that the last fingerprint is kept outside the database too.

## Entries and the trail of an operation

`GET /api/v1/entries` lists the entries newest first, filtered by `accountId`, `kind`, `from` and `to`, the operation an
entry comes from (`originType` and `originId`, such as `payout` and its identifier) and who recorded it (`recordedByKind`:
`person`, `token` or `system`; `recordedBy`: one actor). Each entry says the seal that holds it (`sealNumber`). An entry
read alone (`GET /api/v1/entries/{entryId}`) also comes as T accounts (`tAccounts`: one per account, its debits and credits,
their totals, the account's normal side and what the entry does to it) with the check of debits and credits per currency.

`GET /api/v1/entries/trail?origin=type:id&origin=type:id` gives the trail of an operation: every entry of those origins, in
the order they were recorded, each with its T accounts, and the net effect of them all on every account. A payment's trail
names the payment (`incoming_payment:…`), its return (`payment_return:…` and `hold:` of the return's hold) and the holds of
its refunds (`hold:…`); a payout's, the payout (`payout:…`); a hold's, the hold; a reconciliation adjustment's, the
adjustment (`reconciliation_resolution:…`). That origin type keeps an earlier name of the adjustment because sealed
entries carry it. The panel draws them as T accounts; every figure is an integer of the API.

```sh
PAYOUT=$(curl -s -H "Authorization: Bearer $TOKEN" "$API/payouts?limit=1" | grep -o '"id":"[^"]*"' | sed -n 1p | cut -d'"' -f4)
curl -s -H "Authorization: Bearer $TOKEN" "$API/entries/trail?origin=payout:$PAYOUT" | grep -o '"netEffect":.*'
```

## The dashboard

Three reads, with the permission `dashboard.view`, made for the panel's first page and useful to a back office:

- `GET /api/v1/balance`: the organization's balance by purpose of its chart, from the ledger in one snapshot, currency by
  currency (COP and USD are never added together): the position (money at the rail and at the bank, what is owed to
  customers' and merchants' wallets with what is held and available, payouts in transit, taxes and withholdings payable,
  what is to be returned, unidentified funds, equity, income and expenses), the accounting equation with its numbers
  (assets equal liabilities plus equity plus income minus expenses, from the balances the trial balance reads until now)
  and the customer-funds indicator (what is owed to customers against the money at the rail and at the bank: an indicator
  of this product, not a rule of any authority). A management view made with the example chart, not a financial statement.
- `GET /api/v1/movements/activity`: today, the last seven and the last thirty days, from the movements projection, in the
  time zone of the product's cutoffs (`timeZone`), with a series by hour and by day, and how far behind the projection is.
  Each figure has `count` and `amount`: payments received count what the rail brought (gross); `fees` are the fees the
  period charged, and `feesUndone` what returns undid of them. The result of a period is income minus expenses of the
  example chart: a management figure, not a tax one.
- `GET /api/v1/attention`: what asks for attention, each item only to whoever may see what it is about.

The balance comes from the ledger and the activity from the projection, so the two may stand at different cuts. Each
request reads afresh: nothing of the three is cached.

## Invariants and the system's health

The invariants are checks the product makes on its own data: rules the data of an organization must meet at every
moment, each with a stable name and a result with the numbers it compared: `holds`, `fails` (with some identifiers as
examples) or `not_evaluable` (with the reason: something it depends on is behind by design, which is not a failure). They
detect an inconsistency; they do not prevent it and they do not repair it. That they hold says the ledger is consistent
with itself; that it matches what happened outside is what the reconciliation says. `GET /api/v1/invariants`
(`invariants.view`) gives each rule's last result and the history of failures, each with the instant it began failing and
the one it recovered; `POST /api/v1/invariants/evaluations` (`invariants.evaluate`, owners and admins) evaluates now and
answers 200 with the results, or 202 when it takes longer than the wait or another evaluation is running.
[docs/invariants.md](../invariants.md) describes every rule.

`GET /api/v1/health` (`events.view`) says how the whole system is doing: the outbox, each consumer, each projection and
every background job, each with when it was measured and a state (`ok`, `attention` or `bad`) by thresholds that are
operating limits of the local stack. Those figures are counts and ages over every organization, never one organization's
data; the invariants beside them are the active organization's.

## Webhooks

The events of payments, returns, refunds, payouts and reconciliation can be delivered to an address of the organization's,
signed with a secret of that destination, at least once and in no particular order: a receiver is idempotent by the
event's `id`. [webhooks.md](../events/webhooks.md) tells how to verify a delivery, and `GET /api/v1/webhooks/event-types`
lists the types a destination may take.

## What changes within /api/v1

Within `/api/v1`, `make test-contracts` fails on an incompatible change of the OpenAPI document that
[declared-changes.md](declared-changes.md) does not declare (ADR 142). A compatible change may happen at any time: a new
operation, a new optional parameter or request field, a new field in an answer, a new problem type, a new header in an
answer. Clients ignore fields they do not know and handle problem types they do not know as
failures. An incompatible change is one an existing client would notice: removing or renaming an operation, a field, a
parameter or a value; changing a field's type, meaning or unit; making something optional required; changing what a
status code or a problem type means; or tightening what a token or a role may do without a new permission. Such a change
is declared in [declared-changes.md](declared-changes.md), with its date and its reason, before the first release or
with a new version of the API. Events follow their own rules, in
[docs/events](../events/README.md#versions-and-compatibility). The names changed once, to follow one vocabulary, as
[ADR 114](../adr/0114-the-names-of-the-api.md) records.

Clean up when done: revoke the token you created (panel, Tokens, or `POST /api/v1/organization/tokens/{tokenId}/revoke` with
the session) and remove the `jar` and `statement.csv` files.
