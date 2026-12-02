# Threat model

What the product protects, from whom, through which doors, and, for each boundary, the threats, the control that answers
each one, the test that covers the control and what stays uncovered. It describes the product as this repository builds
and runs it: three Java services, the panel, PostgreSQL and Kafka on one compose network, with the rail and the bank
simulated. It is not a certification and claims conformance with no standard. Where a control is listed, the test
named next to it fails when the control is removed.

## What is protected

| Asset | Why it matters | Where it lives |
| --- | --- | --- |
| Money | Balances and their movements are the product: a peso created, lost or moved twice is the worst outcome. | `ledger` schema: accounts, balances, entries and their lines; holds. |
| Integrity of the ledger | Entries are evidence: they must not change once written, and a change must be detectable. | Insert-only tables and their triggers; seals with chained fingerprints. |
| Credentials | Whoever holds one acts as its owner. | Password hashes, session and token hashes (identity); webhook signing secrets; the keys shared with the rail and the bank; database passwords and configuration secrets. |
| Personal data | Names, identity documents, bank accounts, mobile numbers and e-mail addresses of holders, payers and members. | `identity`, `accounts`, `payments` and `payouts` schemas, batch files, logs. |
| Availability | A ledger that cannot write stops every payment. | Every service, the database and the broker. |

## Who may attack

| Actor | Starts with | Wants |
| --- | --- | --- |
| Outsider | Network access to the panel or the API, no account. | Guess or steal a credential, learn who is registered, exhaust a service. |
| Low-permission member | A session with the viewer or operator role in one organization. | Do what the role does not allow, see what it should not. |
| Stolen API token | A token's secret, copied from a client's configuration or logs. | Act as the token for as long as it works, beyond its scopes if it can. |
| Another organization | A legitimate account in a different organization. | Read or change data of an organization it does not belong to. |
| Client with a hostile webhook address | A member allowed to manage webhooks, in its own organization. | Make the product call internal addresses, learn about the internal network, or hold the worker busy. |
| Impostor of the rail or the bank | Network access to the endpoints the rail and the bank call. | Credit money that never arrived, replay or alter a message, crash the parser. |
| Foothold inside the network | A compromised container or service on the compose network. | Reach the database, the broker or management endpoints with what that container holds. |
| Supply chain | A compromised dependency, image or CI step. | Run code in the build or in the images. |

## Entry points

| Entry | Who uses it | Authentication |
| --- | --- | --- |
| Panel (`web`, nginx) | People, in a browser | Session cookie set by the API; CSRF token on writes |
| API `/api/v1` | The panel and systems | Session cookie, or bearer API token with scopes |
| Rail endpoints `/rail/v1` and the bank's answers | The simulated rail and bank | HMAC signature of each message with the participant's secret, within a time window |
| Outbound webhooks | The worker calls client addresses | Each delivery signed with the destination's secret |
| Kafka | The API's relay writes, the worker reads | None on the local stack (network only) |
| PostgreSQL | The three Java services | Password of one database role |
| Management endpoints (`/actuator`) | Health checks and operators | Health is public; the worker's operations rely on the network |
| Simulator API | The panel's simulator screens, the demo loader | None: a local tool |
| CI and dependencies | Pull requests, Dependabot, the build | GitHub's permissions; pinned actions and images |

## Boundaries

Each boundary lists its threats with the control that exists, the test that covers it and what is not covered.

### Browser to panel and API

| Threat | Control | Test | Not covered |
| --- | --- | --- | --- |
| Password guessing online | Failed sign-ins wait longer each time, per account and per address, counted in the database for every instance; never a lock for good | `SignInLimitsTest` | Guesses spread over many addresses wait only per account; anyone can make an account wait up to 15 minutes by failing on purpose; no second factor (roadmap) |
| Learning who is registered | Signing in and inviting answer alike for any address; registrations counted per address | `SignInLimitsTest`, `InvitationsTest` | Registering tells whether an address is taken, because no e-mail confirms it (roadmap) |
| Weak passwords | 15 to 128 characters, the commonest refused, no rule of composition; Argon2id, bcrypt hashes replaced at sign-in | `PasswordsTest` | A password leaked elsewhere but not among the commonest is accepted |
| Session theft or fixation | Random session token, only its SHA-256 stored; a new session at every sign-in; idle and absolute expiry; sign-out ends it on the server; role and membership read on every request; HttpOnly and SameSite=Strict, and with TLS Secure and the `__Host-` prefix | `SessionsTest`, `RacesAtTheEdgesTest` | The local stack is plain HTTP, so its cookies are neither Secure nor prefixed; a person cannot list their sessions and end them one by one |
| Cross-site request forgery | Double-submit token, read only from its header; SameSite=Strict cookies | `SessionsTest`, `RacesAtTheEdgesTest` | A script running in the panel's own origin can do whatever the person can: the content security policy is what keeps one out |
| Script injection in the panel | React escapes text; no HTML, code or address made of data reaches the page, kept so by the panel's lint rules; a content security policy with no inline code and nothing from another origin, which the browser check runs under | `make lint` (ESLint), `web/e2e/security.spec.ts`, `web/e2e/layout.spec.ts` | The rules read the panel's code, not its libraries' |
| Framing, content sniffing and leaks through the referrer | Security headers from the panel's server and from the API | `web/e2e/security.spec.ts`, `ApiEdgeTest` | Strict transport security needs TLS, which a real operator adds |
| Example secrets or sample accounts left in a deployment | Outside the local stack, the services refuse to start with them | `ExampleSecretsTest`, `PasswordsTest` | A weak secret of the operator's own is not judged |

### API clients and the API's edge

| Threat | Control | Test | Not covered |
| --- | --- | --- | --- |
| A token used beyond its scopes or its creator | Scopes checked per operation; creator's role checked on every request; expiry | `PermissionsTest` | — |
| Exhausting the API with requests | Counts per session, per API token and per address, answered `429` | `RequestLimitsTest`, `ApiEdgeTest` | Each instance counts alone, so n instances allow up to n times the rate; a flood from many addresses is for the network in front to stop |
| Oversized or deeply nested bodies | A body cap of the API's own, read before anything else; limits of depth, names and numbers in JSON; a most for every list; only the declared content type; only the declared methods | `ApiEdgeTest` | — |
| Errors that reveal internals | RFC 9457 problems with fixed sentences; unexpected errors answered generically; health says only up or down | `ApiEdgeTest`, `ProblemCatalogTest` | — |
| Timing of secret comparisons | Signatures, digests and secrets compared in constant time, kept so by an architecture rule | `ArchitectureTest` | A secret compared as text would escape the rule |
| Injecting SQL | Every SQL text made of the code's own pieces, every value a parameter, kept so by a check of the sources | `SqlTextTest` | — |
| A report that runs when opened in a spreadsheet | A text that starts as a formula is written with an apostrophe before it; amounts stay numbers | `DownloadsTest` | — |
| A download that names its own place or type | Each file named by the service from its own values, cut to plain characters; a fixed content type, `nosniff`, as an attachment that caches do not keep; the panel cuts the name again | `DownloadsTest`, `web/src/lib/file-name.test.ts` | — |

### Organization against organization

| Threat | Control | Test | Not covered |
| --- | --- | --- | --- |
| Reading or changing another organization's data | Every query carries the active organization; membership checked per request | `IsolationTest` walks every operation with another organization's identifiers | No second line in the database (row-level security) |

### Rail and bank against the ledger

| Threat | Control | Test | Not covered |
| --- | --- | --- | --- |
| Forged or replayed messages | HMAC signature per participant over method, path, timestamp and body; time window; each message has one effect | `DocumentedProblemsTest`, `OutOfOrderTest` | The participants' keys derive from one root secret shared with the simulator |
| Hostile XML | No DTD, no external entities, no XInclude, no entity expansion; at most 32 levels deep and 32 MiB long | `XmlAttacksTest`, `RailMessagesPropertyTest` | — |
| Large answers | The rail's and the bank's answers read up to 1 MiB for a message and 32 MiB for a file, and no further | `XmlAttacksTest` | — |
| The simulator made to call inside the network | It delivers only to the hosts its configuration names, checked when a participant enrolls and at each delivery | `SimulatorDeliveriesTest` | Its API has no authentication: a local tool, published only on 127.0.0.1 |

### The ledger calling webhook destinations

| Threat | Control | Test | Not covered |
| --- | --- | --- | --- |
| Calls to internal addresses (request forgery) | Only http and https, no user information; the host must resolve only to public addresses, checked when the destination is created and again at each attempt, which connects only to the addresses checked then; receivers inside named only on a local stack | `WebhookDestinationsTest`, `WebhookAndReconciliationAnswersTest` | Services of an operator's own on public addresses are not told apart: an egress policy of the network does that (infrastructure) |
| Holding the worker | The whole attempt within 5 seconds, the name's lookup included; at most 64 KiB of an answer read; redirects not followed | `WebhookDestinationsTest`, `WebhookDeliveriesTest` | — |
| Probing the network through errors | An attempt without an answer shows `unreachable`, with no status, duration or reason; the reason only in the worker's log | `WebhookDestinationsTest`, `TimeoutsTest` | Whether a public address answers HTTP still shows, as a delivery's status must |
| Forged deliveries | HMAC signature over the event, its timestamp and the body; the guide's example refuses more than 5 minutes of difference either way | `WebhookSignaturesTest`, `WebhookSignaturePropertyTest` | Secrets stored as they are |

### Services, Kafka and PostgreSQL

| Threat | Control | Test | Not covered |
| --- | --- | --- | --- |
| Changing the ledger's past | Insert-only tables refuse UPDATE, DELETE and TRUNCATE by trigger; seals detect a change | Guarantee cases, seal properties, `make invariants` | The services connect as the role that owns the tables, which could disable the triggers |
| One service reaching another's data | Module boundaries in code | `ArchitectureTest` | One database role for every service, the simulator included |
| Eavesdropping or injecting events | The broker is not published outside the compose network | — | No TLS and no authentication between the services and Kafka or PostgreSQL on the local stack |
| Secrets or personal data in logs | Structured logs without bodies, cookies or query strings | — | Nothing checks the logs |

### Containers and host

| Threat | Control | Test | Not covered |
| --- | --- | --- | --- |
| Escaping or abusing a container | Java services and the panel run as unprivileged users; memory limits; no restart policy | — | Writable file systems, default capabilities, no process limit |
| Reaching data services from the host | Only the panel, the API, the simulator and Grafana are published, on 127.0.0.1 | — | — |
| Management operations | The worker's operations answer only inside the network | — | No authentication inside the network |

### CI and dependencies

| Threat | Control | Test | Not covered |
| --- | --- | --- | --- |
| Compromised action or image | Actions pinned by commit; images pinned by tag; workflows with no permission by default | `make lint` (actionlint) | Images are not signed (infrastructure) |
| Vulnerable dependency | Known vulnerabilities of high or critical severity with a fix break the audit | `make audit` | Findings without a fix are not listed with a review date |
| Leaked secret | Secret scanning of the whole history | `make audit` (gitleaks) | — |

## What a real operator must add

This repository runs on a laptop. Whoever runs it for real must add, at least: TLS on every connection (browser, API,
database, broker), with certificates they manage; custody of keys and secrets in a service of their own, out of
environment files; network policies between the services; monitoring and alerts on the security events the product
records; backups and their encryption at rest; and a review of this model against their own deployment.
