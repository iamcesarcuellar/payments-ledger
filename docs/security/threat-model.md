# Threat model

[Español](../es/security/threat-model.md)

What the product protects, from whom, through which doors, and, for each boundary, the threats, the control that answers
each one and what stays uncovered: for whoever reviews the product's security. It describes the product as this
repository builds and runs it: three Java services, the panel, PostgreSQL and Kafka on one compose network, with the
rail and the bank simulated. It is not a certification and claims conformance with no standard. A control that links to
[the controls](controls.md) is listed there with the test that fails when the control is removed and the decision that
explains it.

## What is protected

| Asset | Why it matters | Where it lives |
| --- | --- | --- |
| Money | Balances and their movements are the product: a peso created, lost or moved twice is the worst outcome. | `accounts` and `ledger` schemas: accounts, balances, entries and their lines; holds. |
| Integrity of the ledger | Entries are evidence: they must not change once written, and a change must be detectable. | Insert-only tables and their triggers; seals with chained fingerprints. |
| Credentials | Whoever holds one acts as its owner. | Password hashes, session and token hashes (identity); webhook signing secrets and each organization's key with the rail, sealed by the application; the passwords of the database's roles, the keys that seal and the worker's operations token, in the services' configuration. |
| Personal data | Names, identity documents, bank accounts, mobile numbers and e-mail addresses of holders, payers and members; the addresses people sign in from. | `identity`, `accounts`, `payments`, `payouts` and `common` schemas, batch files, the simulator's schemas ([data.md](data.md) lists every table). |
| Availability | A ledger that cannot write stops every payment. | Every service, the database and the broker. |

## Who may attack

| Actor | Starts with | Wants |
| --- | --- | --- |
| Outsider | Network access to the panel or the API, no account. | Guess or steal a credential, learn who is registered, exhaust a service. |
| Low-permission member | A session with the viewer or operator role in one organization. | Do what the role does not allow, see what it should not. |
| Stolen API token | A token's secret, copied from a client's configuration or logs. | Act as the token for as long as it works, beyond its scopes if it can. |
| Another organization | A legitimate account in a different organization. | Read or change data of an organization it does not belong to. |
| Client with a hostile webhook address | A member allowed to manage webhooks, in its own organization. | Make the product call internal addresses, learn about the internal network, or hold the worker busy. |
| Impostor of the rail or the bank | Network access to the endpoints the rail calls, or to the bank's answers to the ledger's calls. | Credit money that never arrived, replay or alter a message, crash the parser. |
| Foothold inside the network | A compromised container or service on the compose network. | Reach the database, the broker or management endpoints with what that container holds. |
| Supply chain | A compromised dependency, image or CI step. | Run code in the build or in the images. |

## Entry points

| Entry | Who uses it | Authentication |
| --- | --- | --- |
| Panel (`web`, nginx) | People, in a browser | Session cookie set by the API; CSRF token on writes |
| API `/api/v1` | The panel and systems | Session cookie, or bearer API token with scopes |
| Rail endpoints `/rail/v1` and the bank's answers | The simulated rail and bank | HMAC signature of each message with the participant's own key, within a time window |
| Outbound webhooks | The worker calls client addresses | Each delivery signed with the destination's secret |
| Kafka | The API's relay writes; the worker reads, and writes its retry and failed topics | None on the local stack (network only) |
| PostgreSQL | The three Java services and the two migration jobs | Each service with the password of a role of its own; the jobs with the administrator's |
| Management endpoints (`/actuator`) | Health checks and operators | Health is public; the worker's operations ask for its operations token |
| Simulator API | The panel's simulator screens, the demo loader | None: a local tool |
| CI and dependencies | Pull requests, Dependabot, the build | GitHub's permissions; pinned actions and images |

## Boundaries

Each boundary lists its threats, the control that answers each one and what is not covered.

### Browser to panel and API

| Threat | Control | Not covered |
| --- | --- | --- |
| Password guessing online | [Failed sign-ins, a wrong current password given to change it among them, wait longer each time, per account and per address; never a lock for good](controls.md#people-sign-in-and-sessions) | Guesses spread over many addresses wait only per account; anyone can make an account wait up to 15 minutes by failing on purpose; no second factor (roadmap) |
| A leaked password, or a session left open | [A person changes their own password only by giving the current one, and every other session of theirs ends](controls.md#people-sign-in-and-sessions); [the trail keeps each change and each failure](controls.md#the-security-trail) | A forgotten password has no way back (roadmap) |
| Learning who is registered | [Signing in and inviting answer alike for any e-mail address; registrations counted per address](controls.md#people-sign-in-and-sessions) | Registering tells whether an address is taken, because no e-mail confirms it (roadmap) |
| Weak passwords | [Long passwords, none of the commonest, hashed with Argon2id](controls.md#people-sign-in-and-sessions) | A password leaked elsewhere but not among the commonest is accepted |
| Session theft or fixation | A random token, [kept only as its SHA-256](controls.md#secrets-at-rest), and a new session at every sign-in; [sessions that end at their limits and at sign-out, on the server; the role and the membership read on every request; strict cookies, Secure and prefixed once TLS is on](controls.md#people-sign-in-and-sessions) | The local stack is plain HTTP, so its cookies are neither Secure nor prefixed; a person cannot list their sessions and end them one by one |
| Cross-site request forgery | [A double-submit CSRF token, read only from its header; SameSite=Strict cookies](controls.md#people-sign-in-and-sessions) | A script running in the panel's own origin can do whatever the person can: the content security policy is what keeps one out |
| Script injection in the panel | React escapes text; [no HTML, code or address made of data reaches the page, kept so by the panel's lint rules; a content security policy with no inline code and nothing from another origin](controls.md#the-panel) | The rules read the panel's code, not its libraries' |
| Framing, content sniffing and leaks through the referrer | Security headers from [the panel's server](controls.md#the-panel) and from [the API](controls.md#the-apis-edge) | Strict transport security needs TLS, which a real operator adds |
| Example secrets or sample accounts left in a deployment | [Outside the local stack, the services refuse to start with them](controls.md#people-sign-in-and-sessions) | A weak secret of the operator's own is not judged, but for the worker's operations token, refused under 16 characters |
| People's documents and accounts seen by whoever uses the panel or the API | [Masked in every answer and every replay, whoever asks, and whole only where the work needs them; masked in the simulator's console; no person written into the ledger's entries](controls.md#peoples-data) | Names, mobile numbers and e-mail keys are shown as registered; whoever reads the database or a backup reads every value whole (ADR 175) |
| Denying a change of access or a decision on an adjustment | [A security trail of access and of decisions, with who, when and from which address, in rows no service's role can change, read by owners and admins](controls.md#the-security-trail) | The database's administrator can still change it; it is not copied anywhere else, and nothing alerts on it |

### API clients and the API's edge

| Threat | Control | Not covered |
| --- | --- | --- |
| A token used beyond its scopes or its creator | [Scopes checked per operation, and the creator's role at every request](controls.md#organizations-and-api-tokens); an expiry | — |
| Exhausting the API with requests | [Counts per session, per API token and per address, answered `429`](controls.md#the-apis-edge) | Each instance counts alone, so n instances allow up to n times the rate; a flood from many addresses is for the network in front to stop |
| Oversized or deeply nested bodies | [A cap on the body, a larger declared length refused before the body is read; limits of shape in JSON and a most for every list; only the declared content types and methods](controls.md#the-apis-edge) | — |
| Errors that reveal internals | RFC 9457 problems with fixed sentences; [unexpected errors answered generically, and a health that says only up or down](controls.md#the-apis-edge) | — |
| Timing of secret comparisons | [Signatures, digests and secrets compared in constant time, kept so by an architecture rule](controls.md#the-apis-edge) | A secret compared as text would escape the rule |
| Injecting SQL | [Every SQL text made of the code's own pieces, every value a parameter](controls.md#what-the-product-reads-and-serves) | — |
| A report that runs when opened in a spreadsheet | [A text that starts as a formula written with an apostrophe before it; amounts kept as numbers](controls.md#what-the-product-reads-and-serves) | — |
| A download that names its own place or type | [Each file named and typed by the service, as an attachment caches do not keep, its name cut again by the panel](controls.md#what-the-product-reads-and-serves) | — |

### Organization against organization

| Threat | Control | Not covered |
| --- | --- | --- |
| Reading or changing another organization's data | [Every query carries the active organization; membership checked per request](controls.md#organizations-and-api-tokens) | No second line in the database (row-level security) |

### Rail and bank against the ledger

| Threat | Control | Not covered |
| --- | --- | --- |
| Forged or replayed messages | An HMAC signature with the participant's own key over method, path, timestamp and body, within a time window; [a participant the ledger does not know refused, and one effect for each message](controls.md#webhooks-and-the-rails-calls); [each organization's key its own, made by the ledger and given to the rail only in the enrollment, and an enrollment of the same reference with another key refused](controls.md#secrets-at-rest) | The enrollment, which carries the key, is a call of the simulator's own API, without authentication or TLS on the local stack |
| Hostile XML | [XML read with no document type, external entity, entity expansion or XInclude, within limits of depth and length](controls.md#what-the-product-reads-and-serves) | — |
| Large answers | [The rail's and the bank's answers read up to a limit, and no further](controls.md#what-the-product-reads-and-serves) | — |
| The simulator made to call inside the network | [It delivers only to the hosts its configuration names, checked when a participant enrolls and at each delivery](controls.md#webhooks-and-the-rails-calls) | Its API has no authentication: a local tool, published only on 127.0.0.1 |

### The ledger calling webhook destinations

| Threat | Control | Not covered |
| --- | --- | --- |
| Calls to internal addresses (request forgery) | [Only http and https, no user information; a host that resolves only to public addresses, checked when the destination is created and at each attempt; receivers inside named only on a local stack or in the tests](controls.md#webhooks-and-the-rails-calls) | Services of an operator's own on public addresses are not told apart: an egress policy of the network does that (infrastructure) |
| Holding the worker | [Each attempt, the lookup of its name included, keeps to its time and to the most of the answer it reads; no redirect followed](controls.md#webhooks-and-the-rails-calls) | — |
| Probing the network through errors | [An attempt without an answer shows `unreachable`, with no status, duration or reason](controls.md#webhooks-and-the-rails-calls); the reason stays in the worker's log | Whether a public address answers HTTP still shows, as a delivery's status must |
| Forged deliveries | [Each delivery signed, and checked within 5 minutes by the guide's example](controls.md#webhooks-and-the-rails-calls) | — |

### Services, Kafka and PostgreSQL

| Threat | Control | Not covered |
| --- | --- | --- |
| Changing the ledger's past | [Insert-only tables that refuse UPDATE, DELETE and TRUNCATE by trigger, and seals that detect a change](controls.md#the-ledgers-past), whose verification an invariant runs too; [a role of its own for each service, which owns nothing and cannot switch a trigger off, change or delete what the triggers keep, truncate, or become another role](controls.md#the-databases-roles), even with SQL slipped into it | The migration jobs log in as the administrator, who can do anything: whoever holds its password holds the past |
| One service reaching another's data | Module boundaries in code, kept by `ArchitectureTest`; [the simulator's role reaches nothing of the ledger's schemas and the ledger's roles nothing of the simulator's](controls.md#the-databases-roles) | The API's role and the worker's reach every module of the ledger their code uses: inside a service, the boundaries between modules are the code's |
| Reading secrets from the database or a backup | [The secrets the product reads back sealed under a key of the configuration, bound to their row, and refused unsealed by the database; passwords, tokens and sessions kept as hashes](controls.md#secrets-at-rest) | Whoever reads a service's configuration reads its key; personal data is not encrypted field by field ([ADR 175](../adr/0175-personal-data-is-not-encrypted-field-by-field.md)) |
| Eavesdropping or injecting events | [The broker is not published outside the compose network](controls.md#containers) | No TLS between the services and Kafka or PostgreSQL, and no authentication with Kafka, on the local stack |
| Secrets or personal data in logs | Structured logs without bodies or cookies; [the database's detail kept out of every exception and of the databases' logs; no query in the web server's access log; every service's log searched after the end-to-end tests for the values the run used](controls.md#logs) | A value no test used, or one shorter than eight characters or a plain word, is not looked for; where a real deployment keeps its logs, for how long and who reads them is the operator's |

### Containers and host

| Threat | Control | Not covered |
| --- | --- | --- |
| Escaping or abusing a container | [Every service of the product runs as a named unprivileged user, on a read-only file system, without capabilities, without gaining privileges and with at most 512 processes; no restart policy, no privileged container, no Docker socket](controls.md#containers) | The observability tool keeps its image's defaults; the containers use Docker's default system-call filter, not one of their own |
| Reaching data services from the host | Only the panel, the API, the simulator and Grafana are published, [on 127.0.0.1, and no service that keeps data publishes a port](controls.md#containers) | — |
| Management operations | [The worker's operations ask for its operations token, compared in constant time; only its health asks for nothing](controls.md#the-workers-operations) | Whoever holds the worker's configuration holds the token; it travels without TLS inside the network |

### CI and dependencies

| Threat | Control | Not covered |
| --- | --- | --- |
| Compromised action or image | [The bases of the images built here pinned by digest, as compose.yaml names them](controls.md#dependencies-images-and-the-running-stack) | Actions pinned by commit, other images pinned by tag and workflows with no write permission by default, without a test; only a version's images are signed ([ADR 194](../adr/0194-the-images-are-signed-and-attested-with-the-first-version.md)) |
| Vulnerable dependency | [A known vulnerability of high or critical severity breaks the audit; an exception says why and until when](controls.md#dependencies-images-and-the-running-stack) | Medium and low severities do not break it: GitHub lists them as Dependabot's alerts |
| Leaked secret | [Secret scanning of the whole history](controls.md#dependencies-images-and-the-running-stack) | — |
| A weakness only the running stack shows (a header lost, a cookie without its flags, a server telling its version, a vulnerable library in the panel's code) | [A passive scan of the stack under test after the browser's tests, which fails on any alert left](controls.md#dependencies-images-and-the-running-stack) | It does not sign in, and sends no attack; it reads the stack under test only, not a deployment |

## What a real operator must add

This repository runs on a laptop. Whoever runs it for real must add, at least: TLS on every connection (browser, API,
database, broker), with certificates they manage; custody of keys and secrets in a service of their own, out of
environment files, and their rotation, the keys that seal the secrets included; network policies between the
services, enforced by their cluster (the chart's are enforced on the local one,
[ADR 202](../adr/0202-the-network-policies-are-enforced-and-proven.md)); monitoring and alerts on the security events
the product records, and a watch over attacks; backups and their encryption at rest; and a review of this model
against their own deployment. Only the images that a version publishes are signed; those built from any other commit
are not ([ADR 194](../adr/0194-the-images-are-signed-and-attested-with-the-first-version.md)).

The [cloud environment](../operations/cloud.md) describes some of this as code for AWS: TLS from the browser to the
nodes, to the database and to Kafka, the secrets and the keys in AWS's services for them, and the database's
copies, encrypted. It has never been applied. It leaves out the watch over attacks, a web firewall and TLS between the
pods, and what belongs to the account ([ADR 255](../adr/0255-what-belongs-to-the-account.md)).
