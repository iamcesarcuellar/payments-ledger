# API reference

[Español](../../es/api/reference/README.md)

What each operation of the API does, who may call it, what it reads and what it answers, field by field, the errors of its own, and an example of a call that a stack with the demo data answered. It is for whoever writes a client of the API. The [guide](../README.md) says how to authenticate, choose the organization, retry safely and page, and runs its examples against the local stack.

Every page is written from the OpenAPI document, [openapi.json](../openapi.json), which the API serves at `/api/v1/openapi`, and from the examples in [examples](../examples): `make api-reference` writes them, and `make lint` fails when a page is not what the document and the examples give. The same command writes the document in Spanish, `docs/es/api/openapi.json`.

## Conventions

- Every path is under `/api/v1`, but the two that the simulated rail calls, under `/rail/v1`. A body is JSON, and so is an answer, but where an operation says otherwise.
- Amounts are JSON integers of the currency's minor unit: centavos for COP and cents for USD. Rates are JSON integers in thousandths of a percent: `1200` is 1.2 %.
- Instants are ISO 8601 in UTC. A period is `[from, to)`: `from` included, `to` excluded.
- An answer writes a member that has no value as `null`: it does not leave it out.
- Every error is an RFC 9457 problem, `application/problem+json`, whose `type` ends in `#` and its identifier: the [catalogue](../problems.md) says each one.

## Resources

| Resource | Operations | What it covers |
| --- | --- | --- |
| [Accounts](accounts.md) | 7 | The chart of accounts and the currencies it keeps. |
| [API tokens](api-tokens.md) | 5 | The organization's API tokens: created in person, shown once, revoked. |
| [Balance](balance.md) | 1 | The organization's balance, by purpose of its chart and by currency. |
| [Dashboard](dashboard.md) | 2 | What asks for attention, and the activity of recent periods. |
| [Entries](entries.md) | 5 | Journal entries: recorded, read and reversed. |
| [Health](health.md) | 1 | The system's health: the outbox, the consumers, the projections and the jobs. |
| [Holds](holds.md) | 5 | Holds that set money apart: placed, captured, released or expired. |
| [Invariants](invariants.md) | 2 | The ledger's own rules, evaluated, with their results and failures. |
| [Members](members.md) | 6 | The members of the organization, their roles, and the invitations that make them members. |
| [Movements](movements.md) | 2 | Each line that moved an account, read from the movements projection. |
| [Organization](organization.md) | 4 | The person's organizations and the active one. |
| [Payment keys](payment-keys.md) | 4 | A wallet's keys at the simulated instant-payment rail, and its QR codes. |
| [Payments](payments.md) | 6 | Incoming payments through the simulated rail, their returns and their refunds. |
| [Payouts](payouts.md) | 12 | Payouts to bank accounts, their destinations and the batches they travel in. |
| [Pricing](pricing.md) | 10 | Fees, VAT, withholdings and the release schedule, the organization's and each merchant's. |
| [Rail](rail.md) | 2 | Called by the simulated instant-payment rail, each message signed by a participant. |
| [Reconciliation](reconciliation.md) | 12 | Settlement files, their differences and adjustments, and the proof of balance. |
| [Reports](reports.md) | 7 | The statement, the trial balance, a merchant's settlement and withholding summary. |
| [Seals](seals.md) | 5 | The sealed ledger: what waits for a seal, the chain and its check. |
| [Security trail](security-trail.md) | 1 | Sign-ins, waits, sign-outs, tokens, invitations, roles and decisions: who, when, from where. |
| [Session](session.md) | 7 | Registering, signing in and out of the panel, and its CSRF token. |
| [Wallets](wallets.md) | 6 | Customer and merchant wallets, their holders and documents. |
| [Webhooks](webhooks.md) | 11 | Destinations of webhooks, their secrets and deliveries. |

## Errors common to a kind of operation

Besides the errors of its own, which its page lists, an operation can answer those of its kind:

| Kind | When | Errors |
| --- | --- | --- |
| **Any** | Every operation | [`internal-error`](../problems.md#internal-error) (500) |
| **API** | Every operation under `/api/v1` | [`too-many-requests`](../problems.md#too-many-requests) (429) |
| **Parameters** | It has parameters in its path or its query | [`invalid-parameter`](../problems.md#invalid-parameter) (400) |
| **Body** | It reads a body | [`request-too-large`](../problems.md#request-too-large) (413) |
| **JSON** | It reads a JSON body | [`malformed-request`](../problems.md#malformed-request) (400), [`invalid-request`](../problems.md#invalid-request) (400) |
| **Credential** | It asks for a session or an API token | [`authentication-required`](../problems.md#authentication-required) (401), [`token-invalid`](../problems.md#token-invalid) (401) |
| **Write** | A write under `/api/v1`, sent with a session or with no credential | [`csrf-token-invalid`](../problems.md#csrf-token-invalid) (403) |
| **Permission** | It asks for a permission | [`permission-denied`](../problems.md#permission-denied) (403) |
| **Person** | A person does it for themselves, with a session | [`person-required`](../problems.md#person-required) (403) |
| **Organization** | It acts on an organization, the one of `Organization-Id` | [`organization-required`](../problems.md#organization-required) (400), [`organization-not-found`](../problems.md#organization-not-found) (404) |
| **Key required** | It requires an `Idempotency-Key` | [`idempotency-key-required`](../problems.md#idempotency-key-required) (400), [`idempotency-key-invalid`](../problems.md#idempotency-key-invalid) (400), [`idempotency-key-reused`](../problems.md#idempotency-key-reused) (422) |
| **Key optional** | It reads an `Idempotency-Key` if one is sent | [`idempotency-key-invalid`](../problems.md#idempotency-key-invalid) (400), [`idempotency-key-reused`](../problems.md#idempotency-key-reused) (422) |

## Examples

- Each example is a call that the stack under test answered, with the demo data loaded: synthetic data, set in Medellín. `make examples` records them again.
- Identifiers and instants are replaced by fixed ones, in the order they first appear, so that two recordings write the same files; the people of the demo keep theirs. Secrets and signatures are fakes, and say so.
- The commands use the variables of the guide: `API` (`http://127.0.0.1:8700/api/v1`), `TOKEN`, an API token of the organization, and `jar` with `ORG` for what only a person signed in may do.
