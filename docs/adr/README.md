# Architecture decision records

[Español](../es/adr/README.md)

Every decision taken while the product was built, with its context, the options considered, the decision and its
consequences, in the short MADR format. For whoever wants to know why the code is as it is.

Records are history and are never rewritten: a decision that changes gets a new record, whose status says which record it
amends or supersedes, and the older record's status says it back. [Twenty decisions to read first](read-first.md) are a
way in; below, every record by topic and by number. `make reference` writes both lists from the records, but for the
topic of each, and `make lint` fails when the numbering, a status or a list is not in order
([ADR 279](0279-the-register-of-decisions-is-checked.md)).

## By topic

<!-- decisions: by topic -->
### The repository and its architecture

- [1](0001-one-repository-three-services.md) One repository, three Java services and a separate panel
- [2](0002-module-boundaries.md) Module boundaries: Maven modules now, architecture tests on top
- [3](0003-virtual-threads.md) Virtual threads for request handling
- [5](0005-identifiers.md) Identifiers: UUID version 7, assigned by the application
- [6](0006-plain-sql-migrations.md) Database migrations in plain SQL, run by the API at start-up
- [13](0013-explicit-sql-on-the-money-path.md) Explicit SQL on the money path, Spring Data JPA for administrative data
- [26](0026-accounts-and-ledger-seams.md) Accounts and the ledger meet through what accounts declares
- [27](0027-worker-runs-module-jobs.md) The worker runs the modules' background jobs and serves no API
- [32](0032-migration-history-in-public.md) The migration history stays in the public schema
- [45](0045-worker-assembles-modules.md) The worker assembles the modules whose entry points its jobs use
- [135](0135-where-the-ledger-takes-its-time-from.md) Where the ledger takes its time from
- [152](0152-postgresql-19-waits-until-after-the-first-version.md) PostgreSQL 19 waits until after the first version
- [204](0204-the-java-services-stay-on-javas-long-term-support-release.md) The Java services stay on Java's long-term-support release
- [293](0293-identifiers-of-one-millisecond-keep-their-order.md) Identifiers of one millisecond keep the order they were made in

### Organizations, people and access

- [4](0004-panel-session-same-origin-cookie.md) Panel sessions: a same-origin cookie, not tokens in the browser
- [8](0008-active-organization.md) One active organization per request, chosen by header
- [101](0101-api-tokens-with-a-fingerprint-and-scopes.md) API tokens: a secret kept as its SHA-256, with scopes, not an authorization standard
- [102](0102-what-only-a-person-does.md) What only a person does
- [103](0103-the-actor-of-what-a-token-does.md) What a token does is recorded in its name, and the kind travels in the identifier
- [112](0112-the-permission-of-each-operation.md) The permission of each operation, told by an annotation and shown in the OpenAPI document
- [113](0113-the-permission-before-the-content.md) The permission an operation declares is checked before its content is read
- [136](0136-old-sessions-are-deleted.md) Sessions are deleted a week after they end
- [139](0139-the-csrf-token-lasts-as-long-as-its-session.md) The CSRF token lasts as long as its session
- [155](0155-failed-sign-ins-wait-longer-each-time.md) Failed sign-ins wait longer each time, per account and per address
- [156](0156-people-join-through-invitations.md) People join through invitations, and registrations are counted per address
- [157](0157-passwords-long-not-common-and-argon2id.md) Passwords: long, not among the commonest, hashed with Argon2id
- [158](0158-host-prefixed-cookies-over-tls.md) Over TLS, both cookies are Secure and carry the __Host- prefix
- [159](0159-the-csrf-token-is-read-only-from-its-header.md) The CSRF token is read only from its header
- [161](0161-requests-are-counted-per-credential-and-per-address.md) Requests are counted per credential and per address, in each instance
- [185](0185-a-second-factor-other-providers-and-password-recovery-wait.md) A second factor, other providers and password recovery wait
- [186](0186-the-systems-health-stays-in-sight-of-every-role.md) The system's health stays in sight of every role
- [205](0205-a-person-changes-their-own-password.md) A person changes their own password

### The API's conventions

- [7](0007-api-errors-problem-types.md) API errors as RFC 9457 problems with documented types
- [18](0018-cursor-pagination.md) Cursor pagination and trigram search for long lists
- [24](0024-idempotency-by-header-and-fingerprint.md) Idempotency by header and fingerprint, stored with the effect
- [86](0086-replays-without-the-secret.md) An idempotent replay leaves out a secret shown once
- [114](0114-the-names-of-the-api.md) The names of the API follow one vocabulary
- [133](0133-text-the-database-cannot-keep.md) Text the database cannot keep is refused at the door
- [141](0141-a-period-that-does-not-start-before-it-ends-is-refused.md) A period that does not start before it ends is refused
- [162](0162-requests-have-limits-of-size-and-shape.md) Requests have limits of size and shape
- [206](0206-a-refusal-of-the-database-is-answered-for-the-rule-that-refused-it.md) A refusal of the database is answered for the rule that refused it
- [286](0286-each-record-of-the-api-has-a-schema-of-its-own.md) Each record the API reads or answers has a schema of its own in the OpenAPI document
- [287](0287-the-api-is-described-beside-its-code.md) The API is described beside its code, and every operation ends with the same four paragraphs
- [290](0290-the-catalogue-of-errors-and-the-simulators-routes-come-from-the-code.md) The catalog of errors and the simulators' routes come from the code
- [295](0295-every-answer-says-what-happened.md) Every answer says what happened, the same on every path
- [297](0297-the-document-declares-what-the-api-answers.md) The API's document declares what the API answers and what it refuses

### Accounts and wallets

- [14](0014-chart-of-accounts-model.md) Chart of accounts: five classes, groups and posting accounts, system purposes, reserved codes
- [15](0015-wallets-are-ledger-accounts.md) Wallets are ledger accounts: one per holder and currency, numbered by a per-organization counter
- [16](0016-starter-chart-with-the-organization.md) The starter chart is written with the organization, and a versioned catalog upgrades old charts
- [19](0019-starter-chart-codes-follow-no-official-catalogue.md) The starter chart's codes follow no official catalog
- [236](0236-the-chart-upgrader-runs-every-minute.md) The charts' upgrade runs every minute, not only when the API starts

### Entries, balances and holds

- [21](0021-journal-entry-model.md) Journal entries: balanced, numbered lines that the database checks and never lets change
- [22](0022-balances-and-hot-accounts.md) Balances: updated in place where they may not go negative, folded from deltas everywhere else
- [25](0025-money-in-integers.md) Money in integers of the minor unit, with limits that fit a JSON number
- [28](0028-holds-set-aside-in-the-balance.md) Holds set money aside in the balance; they are not entries
- [29](0029-single-partial-capture.md) A hold is captured once, all of it or less, by an entry that names it
- [30](0030-hold-expiry.md) Holds expire at their date for captures; the worker returns the money
- [33](0033-capture-by-the-side-that-lowers.md) A capture takes money out of the held account on the side that lowers it
- [48](0048-system-actor.md) What no person does is recorded by the system actor
- [57](0057-operations-resolve-their-own-holds-and-entries.md) Holds and entries that come from an operation are resolved and undone only by their own module
- [132](0132-the-turnover-limit-of-accounts-moved-by-deltas.md) The turnover limit of the accounts moved by deltas
- [134](0134-rules-the-database-takes-over.md) Rules the database takes over, and rules that stay in the services
- [138](0138-the-workers-jobs-take-one-item-at-a-time.md) The worker's jobs take what waits one item at a time

### The lock order

- [23](0023-lock-order.md) One lock order for entries, closing and reopening
- [31](0031-lock-order-with-holds.md) One lock order for entries, holds, closing and reopening
- [44](0044-lock-order-with-payments.md) One lock order for payments, returns, entries, holds, closing and reopening
- [58](0058-lock-order-with-prices-and-charges.md) One lock order for payments, prices, charges, returns, entries, holds, closing and reopening
- [66](0066-lock-order-with-payouts-and-refunds.md) One lock order for payouts, batches, refunds, payments, prices, charges, returns, entries, holds, closing and reopening
- [84](0084-lock-order-with-events-and-webhooks.md) One lock order with the outbox, the inbox and webhooks
- [99](0099-lock-order-with-reconciliation.md) One lock order with reconciliation
- [111](0111-lock-order-with-tokens-and-seals.md) One lock order with tokens and seals
- [280](0280-reconciliation-locks-in-the-order-each-path-takes.md) Reconciliation's rows are locked in the order each path takes, behind the organization's row

### Incoming payments and the rail

- [34](0034-the-simulated-rail.md) The instant-payment rail is a simulator of this repository: what it is and what it is not
- [35](0035-accept-then-credit-on-settlement.md) Incoming payments: accept at once, credit only when the rail settles
- [36](0036-one-effect-per-rail-message.md) Each message of the rail has one effect
- [37](0037-unapplied-payments.md) Unapplied payments wait in account 2600 until they are returned
- [38](0038-returns-with-a-hold.md) A return sets the money apart with a hold until the rail answers
- [39](0039-rail-messages.md) Rail messages with the structure of ISO 20022, written by our own code, and no schema file in the repository
- [40](0040-payment-keys-and-holder-documents.md) Payment keys live in the ledger and in the rail's directory, or in neither; holders carry their document
- [41](0041-qr-codes.md) QR codes in merchant-presented structure with an identifier of the simulator's own
- [42](0042-signed-rail-messages.md) Every message between the rail and the ledger is signed with a secret shared per participant
- [43](0043-simulator-state.md) The simulator keeps its state in a schema of its own in the stack's PostgreSQL
- [46](0046-idempotent-writes-that-wait-for-the-rail.md) Idempotent writes that wait for the rail store their answer after the rail's answer
- [47](0047-panel-and-simulator.md) The panel reaches the simulator through its own origin and draws QR codes itself
- [69](0069-partial-returns-in-the-simulated-rail.md) The simulated rail settles several returns of a transfer up to what it settled
- [145](0145-the-official-iso-20022-schemas-are-downloaded-not-copied.md) The official ISO 20022 schemas are downloaded when the check runs, never copied
- [153](0153-the-official-iso-20022-schemas-are-checked-by-hand.md) The messages are checked against the official ISO 20022 schemas by hand
- [174](0174-each-participant-brings-its-own-key-to-the-rail.md) Each participant brings its own key to the rail
- [291](0291-a-retry-that-meets-its-twins-key-answers-it.md) A retry that meets the key its twin registered answers it

### Charges, taxes and the release delay

- [49](0049-prices-are-versions-in-force-from-an-instant.md) Prices are versions in force from an instant, ordered against payments by the organization's price lock
- [50](0050-charges-written-for-good.md) What a payment was charged is written once, with its base, rate and version, and never changes
- [51](0051-charges-in-integers-withholdings-first.md) Charges are computed in integers, each rounded half up, and withholdings come first when they do not fit
- [52](0052-charges-are-lines-of-the-payment-entry.md) A payment's charges are lines of its one entry
- [53](0053-one-account-for-every-withholding.md) Every withholding is credited to one account, 2500; its tax is told by the charge
- [54](0054-release-schedule-with-holds.md) The release delay keeps a payment's net apart with a hold that expires on its release date
- [55](0055-a-return-undoes-the-charges.md) A return gives the payer the whole amount and undoes the payment's charges
- [56](0056-the-withholding-summary.md) The withholding summary gathers what a certificate needs; it is not a certificate

### Payouts, refunds and the bank

- [59](0059-payout-leaves-the-wallet-when-requested.md) A payout's money leaves the wallet when it is requested, with an entry
- [60](0060-one-entry-per-payout-step.md) One entry per step of a payout, and account 2700 for what a closed wallet no longer takes
- [61](0061-batches-with-a-fixed-file-and-a-cutoff.md) Payout batches: a cutoff, a size, and a file built once
- [62](0062-files-through-an-outbox-and-a-status-query.md) Files through the bank's outbox, read by cursor, and a status query; not notices from the bank
- [63](0063-the-simulated-bank-day.md) The simulated bank's business day is closed by hand, and its results depend only on the data
- [64](0064-each-bank-answer-has-one-effect.md) Each answer of the bank has one effect: repeated, late, lost, contradictory, and the return before the payment
- [65](0065-refunds-are-partial-returns-that-keep-the-charges.md) A refund is a partial return through the rail that keeps the charges, and never mixes with a whole return
- [67](0067-the-simulated-bank.md) The simulated bank lives in the simulator, signed like the rail, behind the ledger's own bank interface
- [68](0068-payout-destinations-and-limits.md) Destinations copy the holder and never change; the bank decides on a code its directory does not list
- [72](0072-a-cut-batches-what-it-sees.md) A cut makes one batch of the payouts it sees when it begins
- [73](0073-batch-files-need-the-close-permission.md) A batch's file is downloaded with the permission that closes batches

### Events and webhooks

- [70](0070-transactional-outbox-by-polling.md) Every fact leaves through a transactional outbox, published by polling
- [71](0071-event-catalogue-topics-and-keys.md) One topic per kind of fact, keyed by account, and what order holds
- [74](0074-the-relay-keeps-the-order-of-each-key.md) The relay keeps each key's order: lanes held while published, the confirmed prefix marked
- [75](0075-the-api-does-not-depend-on-kafka.md) The API does not depend on Kafka
- [76](0076-consumers-with-an-inbox-and-manual-commits.md) Consumers apply each event once: an inbox in the effect's transaction, offsets committed by hand
- [77](0077-retry-topics-and-a-failed-topic.md) Retry topics with growing waits, a failed topic with the reason, and a reprocess operation
- [78](0078-fact-topics-never-expire-projections-rebuilt-by-replay.md) Topics of facts never expire, and projections are rebuilt by reading them again
- [79](0079-the-movements-projection.md) The movements projection: keyed rows, balances added up when read, freshness checked against the ledger, and a fingerprint
- [80](0080-event-schemas-in-the-repository.md) Event schemas are versioned JSON Schema files in the repository
- [81](0081-webhooks.md) Webhooks: one delivery per event and destination, retried, signed, rotated at once, disabled after failures
- [82](0082-webhook-test-receiver-in-the-simulator.md) The webhook test receiver lives in the simulator
- [83](0083-event-operations-on-the-worker.md) The operations of the events run on the worker's management endpoint, through make
- [85](0085-consumer-lag-measured-by-the-worker.md) The consumers' lag is measured by the worker and read by the API from the database
- [87](0087-the-relays-producer-never-gives-up-a-send-a-round-waits-for.md) The relay's producer never gives up a send while a round waits for it
- [131](0131-the-relays-producer-as-a-seam.md) The relay's producer is given to it, not built by it
- [137](0137-a-lane-stops-at-an-event-refused-for-good.md) A lane of the outbox stops at an event Kafka refuses for good
- [140](0140-the-events-say-adjustment.md) The events say adjustment before their contracts are frozen
- [144](0144-a-worker-may-run-some-consumers-only.md) A worker may run some of the consumers only
- [170](0170-webhook-destinations-never-point-inside-a-network.md) Webhook destinations never point inside a network
- [171](0171-a-webhook-signature-is-checked-within-five-minutes.md) A webhook's signature is checked within five minutes, either way
- [172](0172-an-unreachable-attempt-tells-nothing-of-why.md) An attempt that did not reach its destination tells nothing of why
- [260](0260-a-reads-events-are-applied-in-one-transaction.md) A read's events are applied in one transaction
- [267](0267-a-stopping-service-ends-what-it-began.md) A service that stops ends what it began with its events
- [270](0270-a-consumer-that-dies-gives-up-its-partitions-after-15-seconds.md) A consumer that dies gives up its partitions after 15 seconds
- [292](0292-the-relay-no-longer-counts-copies.md) The relay no longer counts the copies it sends

### Reconciliation

- [88](0088-the-rail-settlement-day-and-its-file.md) The rail's settlement day is closed by hand, and each close leaves every participant the file of its position
- [89](0089-reconcile-the-account-not-the-operations.md) Reconcile the rail clearing account, not a table of operations
- [90](0090-settlement-files-through-a-mailbox-one-effect-each.md) Settlement files through a mailbox read by cursor, each with one effect, validated whole before anything applies
- [91](0091-the-ledger-side-as-a-third-consumer.md) The ledger's side of reconciliation is a third consumer of the movements topic
- [92](0092-matching-as-a-function-of-two-sets.md) Matching is a function of two sets, by elements, and waits for the ledger's copy
- [93](0093-five-types-of-difference-and-how-each-closes.md) Five types of difference, and how each one closes
- [94](0094-the-adjusting-entry-and-its-two-accounts.md) The adjusting entry: fixed by the difference, on two accounts, and a surplus is not income
- [95](0095-two-people-for-every-adjustment.md) Two people for every adjustment, and the database refuses one
- [96](0096-the-proof-of-balance.md) The proof of balance, the photo of each file, and what nothing explains
- [97](0097-differences-the-simulator-puts-on-purpose.md) The differences the simulator puts in a file on purpose, chosen by the data alone
- [98](0098-the-events-of-reconciliation.md) The facts of reconciliation leave as events of a topic of their own, keyed by the clearing account
- [100](0100-demo-entries-on-the-clearing-account-put-right.md) The demo's manual entries on the rail clearing account are put right before its first settlement file
- [220](0220-a-run-that-leaves-a-mailbox-unread-is-a-failed-run.md) A run that leaves a mailbox unread is a failed run

### Reports, seals, invariants and health

- [104](0104-statement-from-the-projection-trial-balance-from-the-ledger.md) The statement from the projection; the trial balance from the ledger, in one snapshot
- [105](0105-the-merchant-settlement.md) The merchant settlement: built from the wallet's lines, tied to the ledger
- [106](0106-seals-by-membership-not-by-ranges.md) Seals by membership, not by ranges
- [107](0107-the-canonical-form-and-the-chain.md) A fixed canonical form, versioned, and one chain per organization
- [108](0108-the-seal-as-an-event.md) Each seal leaves as an event, keyed by its organization, in a topic that never expires
- [109](0109-what-the-verification-detects.md) What the verification detects, and what it does not
- [110](0110-the-limits-of-reports.md) The limits of reports
- [115](0115-invariants.md) Invariants: one list, checked by each module in a read-only snapshot, three outcomes
- [116](0116-the-health-of-the-system.md) The system's health: counts and ages of the whole system, measured by the worker, with states by thresholds
- [121](0121-what-the-invariants-detect.md) What the invariants detect, and what they do not
- [122](0122-the-customer-funds-indicator.md) The customer-funds indicator: what is owed to customers against the money at the rail and at the bank
- [218](0218-the-panel-and-the-dashboards-read-one-computation-of-health.md) The panel and the dashboards read one computation of health
- [223](0223-the-stack-under-test-takes-an-abandoned-evaluation-after-a-minute.md) The stack under test takes an abandoned evaluation of the invariants after a minute
- [229](0229-a-stopping-process-releases-its-claims.md) A process that stops releases the evaluations it claimed
- [294](0294-an-evaluation-releases-only-its-own-claim.md) An evaluation releases only its own claim, and a busy organization is not a failing one

### The panel

- [11](0011-panel-stack.md) Panel stack: React, Tailwind CSS with Radix primitives, TanStack Query and i18next
- [117](0117-the-dashboard.md) The dashboard: three reads, each figure from the ledger or its projection, days in the cutoffs' time zone
- [118](0118-t-accounts-and-the-trail.md) T accounts from the API, and the trail of an operation by the entries' origins
- [119](0119-the-menu-and-the-shared-components.md) One menu by groups, and shared components for every state, table, list and confirmation
- [120](0120-pages-loaded-by-route.md) Every page of the panel is loaded when it is first visited
- [283](0283-the-panel-speaks-its-readers-language.md) The panel speaks its reader's language, and says the API's English by its type or its shape

### Tests and the CI

- [123](0123-how-the-backend-is-tested.md) How the backend is tested, and what is tested later
- [124](0124-a-test-database-of-the-project.md) A test database of the project, not containers started by the tests
- [125](0125-properties-with-a-harness-of-our-own.md) Property tests with a small harness of our own
- [126](0126-what-a-concurrency-test-asserts.md) What a concurrency test asserts
- [127](0127-the-tests-point-of-failure.md) The tests' point of failure: a connection cut at a chosen step
- [128](0128-the-inventory-of-guarantees.md) The inventory of guarantees, and one test for each
- [129](0129-two-sizes-of-run-and-the-tests-clock.md) Two sizes of run, and the product's clock in the tests' hands
- [130](0130-one-test-application.md) One test application: the API and the worker's jobs, with doubles at the ports
- [142](0142-contracts-live-in-the-repository-and-are-compared-with-main.md) Contracts live in the repository and are compared with main
- [143](0143-the-full-stack-under-test-is-a-compose-profile.md) The full stack under test is a profile of the compose file
- [146](0146-the-panel-is-tested-in-a-browser-in-a-container.md) The panel is tested in a real browser, in a container, against the stack under test
- [147](0147-the-interface-is-checked-by-measuring-the-dom.md) The interface is checked by measuring the DOM, at four widths
- [148](0148-static-analysis-every-warning-is-an-error.md) Static analysis: every warning is an error, and a suppression says why
- [149](0149-coverage-is-measured-on-every-run-and-gates-the-money-core.md) Coverage is measured on every test run, and only the money core has thresholds
- [150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md) The CI runs the repository's make targets, and guards the way to main
- [151](0151-example-documents-and-mobiles-in-ranges-set-apart.md) Example documents and mobile numbers keep to ranges set apart from people's
- [222](0222-the-stack-job-pulls-the-observability-image.md) The stack's job pulls the observability image instead of keeping it
- [224](0224-only-mains-runs-write-the-ci-caches.md) Only main's runs write the CI's caches
- [237](0237-the-long-runs-note-the-runners-own-speed.md) The long runs note the runner's own speed
- [268](0268-what-the-ci-runs-of-the-measures.md) What the CI runs of the measures
- [271](0271-the-code-analysis-runs-on-every-branch.md) The code analysis runs on every branch
- [275](0275-the-code-analysis-compiles-the-java-it-reads.md) The code analysis compiles the Java it reads
- [281](0281-the-ci-keeps-each-long-jobs-summary-with-every-run.md) The CI keeps each long job's summary with every run
- [285](0285-each-language-is-checked-in-a-browser-of-its-own.md) The panel's mechanical check runs each language in a browser of its own, at once
- [299](0299-the-mechanical-check-resizes-the-window-for-every-width.md) The mechanical check opens each screen once and resizes the window for every width
- [302](0302-dependabot-proposes-version-updates-once-a-month.md) Dependabot proposes version updates once a month

### Security

- [154](0154-a-threat-model-and-a-test-for-every-control.md) A threat model in the repository, and a test for every control
- [160](0160-example-secrets-stop-the-start-outside-the-local-stack.md) Outside the local stack, example secrets and sample accounts stop the start
- [163](0163-security-headers-and-errors-that-tell-nothing-inside.md) Security headers, and errors that tell nothing of the inside
- [164](0164-secrets-and-digests-are-compared-in-constant-time.md) Secrets, digests and signatures are compared in constant time
- [165](0165-xml-and-answers-are-read-within-limits.md) The rail's and the bank's XML, and their answers, are read within limits
- [166](0166-a-csv-text-that-starts-as-a-formula-is-written-as-text.md) A CSV text that starts as a formula is written as text
- [167](0167-every-download-is-named-and-typed-in-one-place.md) Every download is named and typed in one place
- [168](0168-a-check-fails-on-sql-made-with-a-pasted-value.md) A check fails on SQL made with a pasted value
- [169](0169-the-panel-puts-no-html-made-of-data-into-the-page.md) The panel puts no HTML, code or address made of data into the page
- [173](0173-secrets-the-product-reads-back-are-sealed-by-the-application.md) The secrets the product reads back are sealed by the application
- [175](0175-personal-data-is-not-encrypted-field-by-field.md) Personal data is not encrypted field by field
- [176](0176-each-service-connects-with-a-role-of-its-own.md) Each service connects with a role of its own, and the migrations run apart
- [177](0177-containers-run-without-privileges-on-read-only-file-systems.md) The containers run without privileges, on read-only file systems
- [178](0178-the-workers-operations-ask-for-a-token.md) The worker's operations ask for a token
- [179](0179-no-log-carries-a-secret-or-a-persons-data.md) No log carries a secret or a person's data
- [180](0180-documents-and-accounts-leave-masked.md) Documents and accounts leave masked
- [181](0181-security-events-are-kept-in-a-trail-that-only-grows.md) Security events are kept in a trail that only grows
- [182](0182-what-a-finding-breaks-and-how-an-exception-is-kept.md) What a finding breaks, and how an exception is kept
- [183](0183-a-passive-scan-of-the-stack-under-test.md) A passive scan of the stack under test
- [184](0184-row-level-security-is-not-in-this-version.md) Row-level security is not in this version
- [239](0239-the-migrations-need-no-superuser.md) The migrations need no superuser

### Images, the chart and the local cluster

- [10](0010-container-images.md) Container images: pinned slim bases, layered builds, no BuildKit features
- [187](0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md) Image bases pinned by digest, patched by a new base
- [188](0188-what-each-image-carries-and-what-it-leaves-out.md) What each image carries, and what it leaves out
- [189](0189-an-inventory-of-components-checked-against-the-licences.md) An inventory of components, checked against the licenses
- [190](0190-the-charts-shape-and-what-it-leaves-outside.md) The chart's shape, and what it leaves outside
- [191](0191-the-migration-is-a-step-of-its-own-in-the-chart.md) The migration is a step of its own in the chart
- [192](0192-the-charts-secrets-by-reference-and-its-example-values-local-only.md) The chart's secrets by reference, and its example values local only
- [193](0193-the-chart-is-checked-without-a-cluster.md) The chart is checked without a cluster
- [194](0194-the-images-are-signed-and-attested-with-the-first-version.md) The images are signed and attested with the first version
- [195](0195-a-local-cluster-on-kind-with-one-node.md) A local cluster on kind, with one node
- [196](0196-the-clusters-tools-downloaded-pinned-and-checked.md) The cluster's tools, downloaded pinned and checked
- [197](0197-the-local-environment-described-in-terraform.md) The local environment described in Terraform
- [198](0198-the-local-state-and-the-example-secrets.md) The local state, and the example secrets
- [199](0199-one-postgresql-and-one-kafka-of-the-environments-own.md) One PostgreSQL and one Kafka of the environment's own
- [200](0200-the-clusters-images-are-loaded-never-pulled.md) The cluster's images are loaded, never pulled
- [201](0201-an-https-entrance-of-the-environments-own.md) An HTTPS entrance of the environment's own
- [202](0202-the-network-policies-are-enforced-and-proven.md) The network policies are enforced, and proven
- [203](0203-the-clusters-commands-and-the-deployment-rehearsal.md) The cluster's commands, and the deployment rehearsal
- [219](0219-a-node-of-four-processors-for-the-rehearsal.md) A node of four processors for the rehearsal
- [221](0221-a-services-heap-takes-half-of-its-containers-memory.md) A service's heap takes half of its container's memory
- [238](0238-kafka-over-tls-with-a-user-by-configuration.md) Kafka over TLS with a user, by configuration
- [265](0265-the-authority-of-kafkas-certificates.md) The authority of Kafka's certificates, by configuration
- [298](0298-ffmpegs-image-is-watched-and-hardened-as-the-others.md) FFmpeg's image is watched and hardened as the others are
- [301](0301-the-version-is-one-number-written-by-one-command.md) The version is one number, written by one command
- [303](0303-the-inventories-are-attested-by-actions-attest.md) The inventories are attested by actions/attest

### Changes of version

- [225](0225-versions-change-blue-green-not-by-percentages.md) Versions change blue-green, not by percentages
- [226](0226-argo-rollouts-as-the-controller-of-the-changes.md) Argo Rollouts as the controller of the changes of version
- [227](0227-every-migration-leaves-the-version-before-working.md) Every migration leaves the version before working, and a check requires it
- [228](0228-what-the-analyses-measure-and-their-thresholds.md) What the analyses of a change measure, with which traffic and which thresholds
- [230](0230-the-new-worker-consumes-from-birth.md) The new version's worker consumes from birth
- [231](0231-the-api-changes-first-then-the-panel.md) The API changes first; the panel, the worker and the simulator after it held
- [233](0233-the-rehearsals-fault-and-its-checks.md) The rehearsal of the changes of version, its broken versions and its bites
- [234](0234-the-commands-of-the-changes-of-version.md) The commands of the changes of version, and what Terraform declares
- [235](0235-the-ci-rehearses-the-changes-of-version.md) The CI rehearses the changes of version in a job of its own

### Observability

- [9](0009-telemetry.md) Telemetry with Spring Boot's OpenTelemetry support, exported only when a collector runs
- [207](0207-the-model-of-the-signals-names-units-labels-and-a-cap-on-series.md) The model of the signals: names, units, labels and a cap on series
- [208](0208-no-signal-by-organization.md) No signal by organization
- [209](0209-objectives-their-targets-and-their-windows.md) Objectives, their targets and their windows
- [210](0210-sampling-at-the-collector-and-nothing-spent-with-export-off.md) Sampling at the collector, and nothing spent with export off
- [211](0211-dashboards-as-code.md) Dashboards as code
- [212](0212-alerts-by-the-spending-of-the-budget-and-a-few-by-cause.md) Alerts by the spending of the budget, and a few by cause
- [213](0213-a-rehearsal-of-the-alerts-against-the-real-stack.md) A rehearsal of the alerts against the real stack
- [214](0214-a-local-test-receiver-for-the-notifications.md) A local test receiver for the notifications
- [215](0215-telemetry-without-personal-data.md) Telemetry without personal data
- [216](0216-the-observability-configured-from-the-repository-and-in-the-stack-under-test.md) The observability configured from the repository, and in the stack under test
- [217](0217-the-observability-inside-the-local-cluster.md) The observability inside the local cluster, on demand
- [232](0232-the-signals-name-the-version-that-emits-them.md) The signals name the version that emits them

### The cloud environment

- [240](0240-in-the-cloud-the-same-chart-on-managed-services.md) In the cloud, the same chart on managed services
- [241](0241-the-region-is-ohio.md) The region is Ohio
- [242](0242-a-network-with-one-way-in.md) A network with one way in
- [243](0243-postgresql-from-rds.md) PostgreSQL from RDS
- [244](0244-kafka-from-msk-at-an-older-version.md) Kafka from MSK, at an older version
- [245](0245-the-secrets-stay-out-of-the-code-and-the-state.md) The secrets stay out of the code and the state
- [246](0246-the-images-come-from-the-accounts-registry.md) The images come from the account's registry
- [247](0247-the-way-in-is-a-network-load-balancer.md) The way in is a network load balancer
- [248](0248-the-observability-in-the-cloud-is-the-same.md) The observability in the cloud is the same
- [249](0249-the-clouds-state-in-a-bucket-of-the-account.md) The cloud's state in a bucket of the account
- [250](0250-the-copies-and-the-goals-of-a-recovery.md) The copies, and the goals of a recovery
- [251](0251-two-sizes-by-their-values-alone.md) Two sizes, by their values alone
- [252](0252-each-identity-may-do-the-least-it-needs.md) Each identity may do the least it needs
- [253](0253-the-cloud-is-tested-without-an-account.md) The cloud is tested without an account
- [254](0254-the-cost-from-the-plan-and-public-prices.md) The cost, from the plan and public prices
- [255](0255-what-belongs-to-the-account.md) What belongs to the account
- [296](0296-in-the-cloud-a-restore-starts-with-no-worker.md) In the cloud, a restored database starts with no worker

### Measures and chaos

- [256](0256-load-with-k6-and-the-core-with-jmh.md) Load with k6, and the core with JMH
- [257](0257-the-loads-scenarios-and-the-objectives-as-their-thresholds.md) The load's scenarios, and the objectives as their thresholds
- [258](0258-the-figures-their-raw-data-and-the-machines-sheet.md) The figures, their raw data and the machine's sheet
- [259](0259-the-benchmarks-of-the-core.md) The benchmarks of the core
- [261](0261-a-services-heap-takes-35-percent-of-its-containers-memory.md) A service's heap takes 35 % of its container's memory
- [262](0262-three-brokers-and-the-copies-of-an-event.md) Three brokers, and the copies of an event
- [263](0263-strimzis-operator-runs-the-three-brokers.md) Strimzi's operator runs the three brokers
- [264](0264-three-nodes-on-request.md) Three nodes, on request
- [266](0266-the-chaos-experiments.md) The chaos experiments
- [269](0269-after-the-database-goes-back.md) What is done when the database goes back

### The demo data and the documents

- [12](0012-demo-data.md) Synthetic demo data loaded by an idempotent SQL script
- [17](0017-demo-data-through-the-api.md) Demo data: people by SQL, everything with ledger rules through the API
- [20](0020-demo-data-loader-in-a-container.md) Demo data loaded by a dependency-free script in a one-off container
- [272](0272-a-short-front-page-that-leads-to-its-proofs.md) A short front page that leads to its proofs
- [273](0273-diagrams-as-text-generated-where-they-can-be.md) Diagrams as text, generated where they can be
- [274](0274-the-documents-pictures-are-checked-in-the-tests-browser.md) The documents' pictures are checked in the tests' browser
- [276](0276-the-captures-come-from-a-script-that-drives-the-panel.md) The captures come from a script that drives the panel
- [277](0277-what-the-repository-keeps-of-the-captures.md) What the repository keeps of the captures
- [278](0278-lists-that-come-from-the-code.md) The documents' lists that come from the code are written by a command and checked
- [279](0279-the-register-of-decisions-is-checked.md) The register of the decision records is checked, and indexed by topic
- [282](0282-every-document-has-its-spanish-pair-and-make-lint-keeps-them-together.md) Every document has its Spanish pair, and make lint keeps the two together
- [284](0284-the-demo-data-and-the-captures-in-each-language.md) The demo data and the captures, in each language
- [288](0288-the-reference-examples-are-recorded-calls.md) The reference's examples are recorded calls
- [289](0289-the-api-reference-is-written-from-the-document.md) The API reference is written from the document, in each language
- [300](0300-the-english-is-written-in-american-spelling.md) The English is written in American spelling, with one name for each thing
- [304](0304-the-social-preview-is-drawn-by-a-command.md) The social preview is drawn by a command and checked by make lint
<!-- /decisions -->

## By number

<!-- decisions: by number -->
| No. | Decision | Status |
| --- | --- | --- |
| [1](0001-one-repository-three-services.md) | One repository, three Java services and a separate panel | Accepted |
| [2](0002-module-boundaries.md) | Module boundaries: Maven modules now, architecture tests on top | Accepted; amended by 67, 90 and 142 |
| [3](0003-virtual-threads.md) | Virtual threads for request handling | Accepted |
| [4](0004-panel-session-same-origin-cookie.md) | Panel sessions: a same-origin cookie, not tokens in the browser | Accepted; amended by 139 and 158 |
| [5](0005-identifiers.md) | Identifiers: UUID version 7, assigned by the application | Accepted; amended by 103 and 293 |
| [6](0006-plain-sql-migrations.md) | Database migrations in plain SQL, run by the API at start-up | Accepted; amended by 173, 176 and 191 |
| [7](0007-api-errors-problem-types.md) | API errors as RFC 9457 problems with documented types | Accepted; amended by 295 |
| [8](0008-active-organization.md) | One active organization per request, chosen by header | Accepted |
| [9](0009-telemetry.md) | Telemetry with Spring Boot's OpenTelemetry support, exported only when a collector runs | Accepted; amended by 210 |
| [10](0010-container-images.md) | Container images: pinned slim bases, layered builds, no BuildKit features | Accepted; amended by 187 and 188 |
| [11](0011-panel-stack.md) | Panel stack: React, Tailwind CSS with Radix primitives, TanStack Query and i18next | Accepted |
| [12](0012-demo-data.md) | Synthetic demo data loaded by an idempotent SQL script | Superseded by 17 |
| [13](0013-explicit-sql-on-the-money-path.md) | Explicit SQL on the money path, Spring Data JPA for administrative data | Accepted |
| [14](0014-chart-of-accounts-model.md) | Chart of accounts: five classes, groups and posting accounts, system purposes, reserved codes | Accepted |
| [15](0015-wallets-are-ledger-accounts.md) | Wallets are ledger accounts: one per holder and currency, numbered by a per-organization counter | Accepted; amended by 134 |
| [16](0016-starter-chart-with-the-organization.md) | The starter chart is written with the organization, and a versioned catalog upgrades old charts | Accepted; amended by 236 |
| [17](0017-demo-data-through-the-api.md) | Demo data: people by SQL, everything with ledger rules through the API | Superseded by 20; supersedes 12 |
| [18](0018-cursor-pagination.md) | Cursor pagination and trigram search for long lists | Accepted |
| [19](0019-starter-chart-codes-follow-no-official-catalogue.md) | The starter chart's codes follow no official catalog | Accepted |
| [20](0020-demo-data-loader-in-a-container.md) | Demo data loaded by a dependency-free script in a one-off container | Accepted; supersedes 17 |
| [21](0021-journal-entry-model.md) | Journal entries: balanced, numbered lines that the database checks and never lets change | Accepted; amended by 57 |
| [22](0022-balances-and-hot-accounts.md) | Balances: updated in place where they may not go negative, folded from deltas everywhere else | Accepted; amended by 28 and 132 |
| [23](0023-lock-order.md) | One lock order for entries, closing and reopening | Superseded by 31 |
| [24](0024-idempotency-by-header-and-fingerprint.md) | Idempotency by header and fingerprint, stored with the effect | Accepted; amended by 46, 86, 134 and 156 |
| [25](0025-money-in-integers.md) | Money in integers of the minor unit, with limits that fit a JSON number | Accepted; amended by 28 and 132 |
| [26](0026-accounts-and-ledger-seams.md) | Accounts and the ledger meet through what accounts declares | Accepted |
| [27](0027-worker-runs-module-jobs.md) | The worker runs the modules' background jobs and serves no API | Superseded by 45 |
| [28](0028-holds-set-aside-in-the-balance.md) | Holds set money aside in the balance; they are not entries | Accepted; amends 22 and 25; amended by 57 |
| [29](0029-single-partial-capture.md) | A hold is captured once, all of it or less, by an entry that names it | Accepted; amended by 30, 33 and 57 |
| [30](0030-hold-expiry.md) | Holds expire at their date for captures; the worker returns the money | Accepted; amends 29 |
| [31](0031-lock-order-with-holds.md) | One lock order for entries, holds, closing and reopening | Superseded by 44; supersedes 23 |
| [32](0032-migration-history-in-public.md) | The migration history stays in the public schema | Accepted; amended by 176 |
| [33](0033-capture-by-the-side-that-lowers.md) | A capture takes money out of the held account on the side that lowers it | Accepted; amends 29 |
| [34](0034-the-simulated-rail.md) | The instant-payment rail is a simulator of this repository: what it is and what it is not | Accepted; amended by 247 and 251 |
| [35](0035-accept-then-credit-on-settlement.md) | Incoming payments: accept at once, credit only when the rail settles | Accepted; amended by 50, 52 and 54 |
| [36](0036-one-effect-per-rail-message.md) | Each message of the rail has one effect | Accepted |
| [37](0037-unapplied-payments.md) | Unapplied payments wait in account 2600 until they are returned | Accepted |
| [38](0038-returns-with-a-hold.md) | A return sets the money apart with a hold until the rail answers | Accepted; amended by 55, 57 and 65 |
| [39](0039-rail-messages.md) | Rail messages with the structure of ISO 20022, written by our own code, and no schema file in the repository | Accepted |
| [40](0040-payment-keys-and-holder-documents.md) | Payment keys live in the ledger and in the rail's directory, or in neither; holders carry their document | Accepted; amended by 138 and 291 |
| [41](0041-qr-codes.md) | QR codes in merchant-presented structure with an identifier of the simulator's own | Accepted; amended by 114 |
| [42](0042-signed-rail-messages.md) | Every message between the rail and the ledger is signed with a secret shared per participant | Accepted; amended by 174 |
| [43](0043-simulator-state.md) | The simulator keeps its state in a schema of its own in the stack's PostgreSQL | Accepted; amended by 67, 69, 82 and 176 |
| [44](0044-lock-order-with-payments.md) | One lock order for payments, returns, entries, holds, closing and reopening | Superseded by 58; supersedes 31 |
| [45](0045-worker-assembles-modules.md) | The worker assembles the modules whose entry points its jobs use | Accepted; supersedes 27 |
| [46](0046-idempotent-writes-that-wait-for-the-rail.md) | Idempotent writes that wait for the rail store their answer after the rail's answer | Accepted; amends 24 |
| [47](0047-panel-and-simulator.md) | The panel reaches the simulator through its own origin and draws QR codes itself | Accepted; amended by 190 and 247 |
| [48](0048-system-actor.md) | What no person does is recorded by the system actor | Accepted; amended by 103 |
| [49](0049-prices-are-versions-in-force-from-an-instant.md) | Prices are versions in force from an instant, ordered against payments by the organization's price lock | Accepted |
| [50](0050-charges-written-for-good.md) | What a payment was charged is written once, with its base, rate and version, and never changes | Accepted; amends 35 |
| [51](0051-charges-in-integers-withholdings-first.md) | Charges are computed in integers, each rounded half up, and withholdings come first when they do not fit | Accepted |
| [52](0052-charges-are-lines-of-the-payment-entry.md) | A payment's charges are lines of its one entry | Accepted; amends 35 |
| [53](0053-one-account-for-every-withholding.md) | Every withholding is credited to one account, 2500; its tax is told by the charge | Accepted |
| [54](0054-release-schedule-with-holds.md) | The release delay keeps a payment's net apart with a hold that expires on its release date | Accepted; amends 35 |
| [55](0055-a-return-undoes-the-charges.md) | A return gives the payer the whole amount and undoes the payment's charges | Accepted; amends 38 |
| [56](0056-the-withholding-summary.md) | The withholding summary gathers what a certificate needs; it is not a certificate | Accepted; amended by 114 and 180 |
| [57](0057-operations-resolve-their-own-holds-and-entries.md) | Holds and entries that come from an operation are resolved and undone only by their own module | Accepted; amends 21, 28, 29 and 38 |
| [58](0058-lock-order-with-prices-and-charges.md) | One lock order for payments, prices, charges, returns, entries, holds, closing and reopening | Accepted; supersedes 44; amended by 66 |
| [59](0059-payout-leaves-the-wallet-when-requested.md) | A payout's money leaves the wallet when it is requested, with an entry | Accepted |
| [60](0060-one-entry-per-payout-step.md) | One entry per step of a payout, and account 2700 for what a closed wallet no longer takes | Accepted |
| [61](0061-batches-with-a-fixed-file-and-a-cutoff.md) | Payout batches: a cutoff, a size, and a file built once | Accepted; amended by 72 and 114 |
| [62](0062-files-through-an-outbox-and-a-status-query.md) | Files through the bank's outbox, read by cursor, and a status query; not notices from the bank | Accepted; amended by 138 |
| [63](0063-the-simulated-bank-day.md) | The simulated bank's business day is closed by hand, and its results depend only on the data | Accepted |
| [64](0064-each-bank-answer-has-one-effect.md) | Each answer of the bank has one effect: repeated, late, lost, contradictory, and the return before the payment | Accepted |
| [65](0065-refunds-are-partial-returns-that-keep-the-charges.md) | A refund is a partial return through the rail that keeps the charges, and never mixes with a whole return | Accepted; amends 38 |
| [66](0066-lock-order-with-payouts-and-refunds.md) | One lock order for payouts, batches, refunds, payments, prices, charges, returns, entries, holds, closing and reopening | Accepted; amends 58; amended by 84 |
| [67](0067-the-simulated-bank.md) | The simulated bank lives in the simulator, signed like the rail, behind the ledger's own bank interface | Accepted; amends 2 and 43; amended by 180 |
| [68](0068-payout-destinations-and-limits.md) | Destinations copy the holder and never change; the bank decides on a code its directory does not list | Accepted |
| [69](0069-partial-returns-in-the-simulated-rail.md) | The simulated rail settles several returns of a transfer up to what it settled | Accepted; amends 43 |
| [70](0070-transactional-outbox-by-polling.md) | Every fact leaves through a transactional outbox, published by polling | Accepted |
| [71](0071-event-catalogue-topics-and-keys.md) | One topic per kind of fact, keyed by account, and what order holds | Accepted; amended by 108 |
| [72](0072-a-cut-batches-what-it-sees.md) | A cut makes one batch of the payouts it sees when it begins | Accepted; amends 61 |
| [73](0073-batch-files-need-the-close-permission.md) | A batch's file is downloaded with the permission that closes batches | Accepted |
| [74](0074-the-relay-keeps-the-order-of-each-key.md) | The relay keeps each key's order: lanes held while published, the confirmed prefix marked | Accepted; amended by 87, 137, 267 and 292 |
| [75](0075-the-api-does-not-depend-on-kafka.md) | The API does not depend on Kafka | Accepted |
| [76](0076-consumers-with-an-inbox-and-manual-commits.md) | Consumers apply each event once: an inbox in the effect's transaction, offsets committed by hand | Accepted; amended by 260, 267 and 270 |
| [77](0077-retry-topics-and-a-failed-topic.md) | Retry topics with growing waits, a failed topic with the reason, and a reprocess operation | Accepted |
| [78](0078-fact-topics-never-expire-projections-rebuilt-by-replay.md) | Topics of facts never expire, and projections are rebuilt by reading them again | Accepted; amended by 108 |
| [79](0079-the-movements-projection.md) | The movements projection: keyed rows, balances added up when read, freshness checked against the ledger, and a fingerprint | Accepted |
| [80](0080-event-schemas-in-the-repository.md) | Event schemas are versioned JSON Schema files in the repository | Accepted; amended by 140 and 142 |
| [81](0081-webhooks.md) | Webhooks: one delivery per event and destination, retried, signed, rotated at once, disabled after failures | Accepted; amended by 98, 170 and 173 |
| [82](0082-webhook-test-receiver-in-the-simulator.md) | The webhook test receiver lives in the simulator | Accepted; amends 43 |
| [83](0083-event-operations-on-the-worker.md) | The operations of the events run on the worker's management endpoint, through make | Accepted; amended by 178 |
| [84](0084-lock-order-with-events-and-webhooks.md) | One lock order with the outbox, the inbox and webhooks | Accepted; amends 66; amended by 99 and 292 |
| [85](0085-consumer-lag-measured-by-the-worker.md) | The consumers' lag is measured by the worker and read by the API from the database | Accepted; amended by 114 and 116 |
| [86](0086-replays-without-the-secret.md) | An idempotent replay leaves out a secret shown once | Accepted; amends 24 |
| [87](0087-the-relays-producer-never-gives-up-a-send-a-round-waits-for.md) | The relay's producer never gives up a send while a round waits for it | Accepted; amends 74; amended by 137 |
| [88](0088-the-rail-settlement-day-and-its-file.md) | The rail's settlement day is closed by hand, and each close leaves every participant the file of its position | Accepted |
| [89](0089-reconcile-the-account-not-the-operations.md) | Reconcile the rail clearing account, not a table of operations | Accepted |
| [90](0090-settlement-files-through-a-mailbox-one-effect-each.md) | Settlement files through a mailbox read by cursor, each with one effect, validated whole before anything applies | Accepted; amends 2 |
| [91](0091-the-ledger-side-as-a-third-consumer.md) | The ledger's side of reconciliation is a third consumer of the movements topic | Accepted; amended by 114 and 116 |
| [92](0092-matching-as-a-function-of-two-sets.md) | Matching is a function of two sets, by elements, and waits for the ledger's copy | Accepted |
| [93](0093-five-types-of-difference-and-how-each-closes.md) | Five types of difference, and how each one closes | Accepted |
| [94](0094-the-adjusting-entry-and-its-two-accounts.md) | The adjusting entry: fixed by the difference, on two accounts, and a surplus is not income | Accepted |
| [95](0095-two-people-for-every-adjustment.md) | Two people for every adjustment, and the database refuses one | Accepted |
| [96](0096-the-proof-of-balance.md) | The proof of balance, the photo of each file, and what nothing explains | Accepted |
| [97](0097-differences-the-simulator-puts-on-purpose.md) | The differences the simulator puts in a file on purpose, chosen by the data alone | Accepted |
| [98](0098-the-events-of-reconciliation.md) | The facts of reconciliation leave as events of a topic of their own, keyed by the clearing account | Accepted; amends 81 |
| [99](0099-lock-order-with-reconciliation.md) | One lock order with reconciliation | Accepted; amends 84; amended by 111 and 280 |
| [100](0100-demo-entries-on-the-clearing-account-put-right.md) | The demo's manual entries on the rail clearing account are put right before its first settlement file | Accepted |
| [101](0101-api-tokens-with-a-fingerprint-and-scopes.md) | API tokens: a secret kept as its SHA-256, with scopes, not an authorization standard | Accepted; amended by 161 |
| [102](0102-what-only-a-person-does.md) | What only a person does | Accepted; amended by 181 |
| [103](0103-the-actor-of-what-a-token-does.md) | What a token does is recorded in its name, and the kind travels in the identifier | Accepted; amends 5 and 48 |
| [104](0104-statement-from-the-projection-trial-balance-from-the-ledger.md) | The statement from the projection; the trial balance from the ledger, in one snapshot | Accepted |
| [105](0105-the-merchant-settlement.md) | The merchant settlement: built from the wallet's lines, tied to the ledger | Accepted |
| [106](0106-seals-by-membership-not-by-ranges.md) | Seals by membership, not by ranges | Accepted |
| [107](0107-the-canonical-form-and-the-chain.md) | A fixed canonical form, versioned, and one chain per organization | Accepted |
| [108](0108-the-seal-as-an-event.md) | Each seal leaves as an event, keyed by its organization, in a topic that never expires | Accepted; amends 71 and 78 |
| [109](0109-what-the-verification-detects.md) | What the verification detects, and what it does not | Accepted |
| [110](0110-the-limits-of-reports.md) | The limits of reports | Accepted |
| [111](0111-lock-order-with-tokens-and-seals.md) | One lock order with tokens and seals | Accepted; amends 99; amended by 181 |
| [112](0112-the-permission-of-each-operation.md) | The permission of each operation, told by an annotation and shown in the OpenAPI document | Accepted; amended by 113 |
| [113](0113-the-permission-before-the-content.md) | The permission an operation declares is checked before its content is read | Accepted; amends 112 |
| [114](0114-the-names-of-the-api.md) | The names of the API follow one vocabulary | Accepted; amends 41, 56, 61, 85 and 91; amended by 140 |
| [115](0115-invariants.md) | Invariants: one list, checked by each module in a read-only snapshot, three outcomes | Accepted; amended by 223, 229 and 294 |
| [116](0116-the-health-of-the-system.md) | The system's health: counts and ages of the whole system, measured by the worker, with states by thresholds | Accepted; amends 85 and 91 |
| [117](0117-the-dashboard.md) | The dashboard: three reads, each figure from the ledger or its projection, days in the cutoffs' time zone | Accepted |
| [118](0118-t-accounts-and-the-trail.md) | T accounts from the API, and the trail of an operation by the entries' origins | Accepted |
| [119](0119-the-menu-and-the-shared-components.md) | One menu by groups, and shared components for every state, table, list and confirmation | Accepted; amended by 205 |
| [120](0120-pages-loaded-by-route.md) | Every page of the panel is loaded when it is first visited | Accepted |
| [121](0121-what-the-invariants-detect.md) | What the invariants detect, and what they do not | Accepted |
| [122](0122-the-customer-funds-indicator.md) | The customer-funds indicator: what is owed to customers against the money at the rail and at the bank | Accepted |
| [123](0123-how-the-backend-is-tested.md) | How the backend is tested, and what is tested later | Accepted |
| [124](0124-a-test-database-of-the-project.md) | A test database of the project, not containers started by the tests | Accepted |
| [125](0125-properties-with-a-harness-of-our-own.md) | Property tests with a small harness of our own | Accepted |
| [126](0126-what-a-concurrency-test-asserts.md) | What a concurrency test asserts | Accepted |
| [127](0127-the-tests-point-of-failure.md) | The tests' point of failure: a connection cut at a chosen step | Accepted |
| [128](0128-the-inventory-of-guarantees.md) | The inventory of guarantees, and one test for each | Accepted |
| [129](0129-two-sizes-of-run-and-the-tests-clock.md) | Two sizes of run, and the product's clock in the tests' hands | Accepted |
| [130](0130-one-test-application.md) | One test application: the API and the worker's jobs, with doubles at the ports | Accepted |
| [131](0131-the-relays-producer-as-a-seam.md) | The relay's producer is given to it, not built by it | Accepted |
| [132](0132-the-turnover-limit-of-accounts-moved-by-deltas.md) | The turnover limit of the accounts moved by deltas | Accepted; amends 22 and 25 |
| [133](0133-text-the-database-cannot-keep.md) | Text the database cannot keep is refused at the door | Accepted |
| [134](0134-rules-the-database-takes-over.md) | Rules the database takes over, and rules that stay in the services | Accepted; amends 15 and 24 |
| [135](0135-where-the-ledger-takes-its-time-from.md) | Where the ledger takes its time from | Accepted |
| [136](0136-old-sessions-are-deleted.md) | Sessions are deleted a week after they end | Accepted |
| [137](0137-a-lane-stops-at-an-event-refused-for-good.md) | A lane of the outbox stops at an event Kafka refuses for good | Accepted; amends 74 and 87 |
| [138](0138-the-workers-jobs-take-one-item-at-a-time.md) | The worker's jobs take what waits one item at a time | Accepted; amends 40 and 62 |
| [139](0139-the-csrf-token-lasts-as-long-as-its-session.md) | The CSRF token lasts as long as its session | Accepted; amends 4; amended by 159 |
| [140](0140-the-events-say-adjustment.md) | The events say adjustment before their contracts are frozen | Accepted; amends 80 and 114 |
| [141](0141-a-period-that-does-not-start-before-it-ends-is-refused.md) | A period that does not start before it ends is refused | Accepted |
| [142](0142-contracts-live-in-the-repository-and-are-compared-with-main.md) | Contracts live in the repository and are compared with main | Accepted; amends 2 and 80 |
| [143](0143-the-full-stack-under-test-is-a-compose-profile.md) | The full stack under test is a profile of the compose file | Accepted; amended by 176, 179, 207, 211, 212, 213, 215 and 216 |
| [144](0144-a-worker-may-run-some-consumers-only.md) | A worker may run some of the consumers only | Accepted |
| [145](0145-the-official-iso-20022-schemas-are-downloaded-not-copied.md) | The official ISO 20022 schemas are downloaded when the check runs, never copied | Accepted; amended by 153 |
| [146](0146-the-panel-is-tested-in-a-browser-in-a-container.md) | The panel is tested in a real browser, in a container, against the stack under test | Accepted |
| [147](0147-the-interface-is-checked-by-measuring-the-dom.md) | The interface is checked by measuring the DOM, at four widths | Accepted |
| [148](0148-static-analysis-every-warning-is-an-error.md) | Static analysis: every warning is an error, and a suppression says why | Accepted; amended by 187, 193, 197, 253, 254, 258, 259, 272, 273, 277, 278 and 279 |
| [149](0149-coverage-is-measured-on-every-run-and-gates-the-money-core.md) | Coverage is measured on every test run, and only the money core has thresholds | Accepted; amended by 272 |
| [150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md) | The CI runs the repository's make targets, and guards the way to main | Accepted; amended by 182, 187, 189, 203, 222, 224, 227, 235, 237, 271, 275, 281 and 302 |
| [151](0151-example-documents-and-mobiles-in-ranges-set-apart.md) | Example documents and mobile numbers keep to ranges set apart from people's | Accepted; amended by 272 |
| [152](0152-postgresql-19-waits-until-after-the-first-version.md) | PostgreSQL 19 waits until after the first version | Accepted |
| [153](0153-the-official-iso-20022-schemas-are-checked-by-hand.md) | The messages are checked against the official ISO 20022 schemas by hand | Accepted; amends 145; amended by 272 |
| [154](0154-a-threat-model-and-a-test-for-every-control.md) | A threat model in the repository, and a test for every control | Accepted |
| [155](0155-failed-sign-ins-wait-longer-each-time.md) | Failed sign-ins wait longer each time, per account and per address | Accepted |
| [156](0156-people-join-through-invitations.md) | People join through invitations, and registrations are counted per address | Accepted; amends 24 |
| [157](0157-passwords-long-not-common-and-argon2id.md) | Passwords: long, not among the commonest, hashed with Argon2id | Accepted |
| [158](0158-host-prefixed-cookies-over-tls.md) | Over TLS, both cookies are Secure and carry the __Host- prefix | Accepted; amends 4 |
| [159](0159-the-csrf-token-is-read-only-from-its-header.md) | The CSRF token is read only from its header | Accepted; amends 139 |
| [160](0160-example-secrets-stop-the-start-outside-the-local-stack.md) | Outside the local stack, example secrets and sample accounts stop the start | Accepted; amended by 173 and 178 |
| [161](0161-requests-are-counted-per-credential-and-per-address.md) | Requests are counted per credential and per address, in each instance | Accepted; amends 101 |
| [162](0162-requests-have-limits-of-size-and-shape.md) | Requests have limits of size and shape | Accepted |
| [163](0163-security-headers-and-errors-that-tell-nothing-inside.md) | Security headers, and errors that tell nothing of the inside | Accepted |
| [164](0164-secrets-and-digests-are-compared-in-constant-time.md) | Secrets, digests and signatures are compared in constant time | Accepted |
| [165](0165-xml-and-answers-are-read-within-limits.md) | The rail's and the bank's XML, and their answers, are read within limits | Accepted |
| [166](0166-a-csv-text-that-starts-as-a-formula-is-written-as-text.md) | A CSV text that starts as a formula is written as text | Accepted |
| [167](0167-every-download-is-named-and-typed-in-one-place.md) | Every download is named and typed in one place | Accepted |
| [168](0168-a-check-fails-on-sql-made-with-a-pasted-value.md) | A check fails on SQL made with a pasted value | Accepted |
| [169](0169-the-panel-puts-no-html-made-of-data-into-the-page.md) | The panel puts no HTML, code or address made of data into the page | Accepted |
| [170](0170-webhook-destinations-never-point-inside-a-network.md) | Webhook destinations never point inside a network | Accepted; amends 81 |
| [171](0171-a-webhook-signature-is-checked-within-five-minutes.md) | A webhook's signature is checked within five minutes, either way | Accepted |
| [172](0172-an-unreachable-attempt-tells-nothing-of-why.md) | An attempt that did not reach its destination tells nothing of why | Accepted |
| [173](0173-secrets-the-product-reads-back-are-sealed-by-the-application.md) | The secrets the product reads back are sealed by the application | Accepted; amends 6, 81 and 160 |
| [174](0174-each-participant-brings-its-own-key-to-the-rail.md) | Each participant brings its own key to the rail | Accepted; amends 42 |
| [175](0175-personal-data-is-not-encrypted-field-by-field.md) | Personal data is not encrypted field by field | Accepted |
| [176](0176-each-service-connects-with-a-role-of-its-own.md) | Each service connects with a role of its own, and the migrations run apart | Accepted; amends 6, 32, 43 and 143; amended by 239 |
| [177](0177-containers-run-without-privileges-on-read-only-file-systems.md) | The containers run without privileges, on read-only file systems | Accepted; amended by 182, 188 and 216 |
| [178](0178-the-workers-operations-ask-for-a-token.md) | The worker's operations ask for a token | Accepted; amends 83 and 160 |
| [179](0179-no-log-carries-a-secret-or-a-persons-data.md) | No log carries a secret or a person's data | Accepted; amends 143 |
| [180](0180-documents-and-accounts-leave-masked.md) | Documents and accounts leave masked | Accepted; amends 56 and 67 |
| [181](0181-security-events-are-kept-in-a-trail-that-only-grows.md) | Security events are kept in a trail that only grows | Accepted; amends 102 and 111 |
| [182](0182-what-a-finding-breaks-and-how-an-exception-is-kept.md) | What a finding breaks, and how an exception is kept | Accepted; amends 150 and 177 |
| [183](0183-a-passive-scan-of-the-stack-under-test.md) | A passive scan of the stack under test | Accepted |
| [184](0184-row-level-security-is-not-in-this-version.md) | Row-level security is not in this version | Accepted |
| [185](0185-a-second-factor-other-providers-and-password-recovery-wait.md) | A second factor, other providers and password recovery wait | Accepted; amended by 205 and 272 |
| [186](0186-the-systems-health-stays-in-sight-of-every-role.md) | The system's health stays in sight of every role | Accepted |
| [187](0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md) | Image bases pinned by digest, patched by a new base | Accepted; amends 10, 148 and 150; amended by 302 |
| [188](0188-what-each-image-carries-and-what-it-leaves-out.md) | What each image carries, and what it leaves out | Accepted; amends 10 and 177; amended by 221 |
| [189](0189-an-inventory-of-components-checked-against-the-licences.md) | An inventory of components, checked against the licenses | Accepted; amends 150 |
| [190](0190-the-charts-shape-and-what-it-leaves-outside.md) | The chart's shape, and what it leaves outside | Accepted; amends 47; amended by 225 and 238 |
| [191](0191-the-migration-is-a-step-of-its-own-in-the-chart.md) | The migration is a step of its own in the chart | Accepted; amends 6 |
| [192](0192-the-charts-secrets-by-reference-and-its-example-values-local-only.md) | The chart's secrets by reference, and its example values local only | Accepted |
| [193](0193-the-chart-is-checked-without-a-cluster.md) | The chart is checked without a cluster | Accepted; amends 148; amended by 195, 225 and 226 |
| [194](0194-the-images-are-signed-and-attested-with-the-first-version.md) | The images are signed and attested with the first version | Accepted; amended by 303 |
| [195](0195-a-local-cluster-on-kind-with-one-node.md) | A local cluster on kind, with one node | Accepted; amends 193; amended by 217, 219 and 264 |
| [196](0196-the-clusters-tools-downloaded-pinned-and-checked.md) | The cluster's tools, downloaded pinned and checked | Accepted; amended by 226 and 263 |
| [197](0197-the-local-environment-described-in-terraform.md) | The local environment described in Terraform | Accepted; amends 148; amended by 217, 240 and 253 |
| [198](0198-the-local-state-and-the-example-secrets.md) | The local state, and the example secrets | Accepted; amended by 240 |
| [199](0199-one-postgresql-and-one-kafka-of-the-environments-own.md) | One PostgreSQL and one Kafka of the environment's own | Accepted; amended by 262, 263 and 266 |
| [200](0200-the-clusters-images-are-loaded-never-pulled.md) | The cluster's images are loaded, never pulled | Accepted; amended by 234 and 264 |
| [201](0201-an-https-entrance-of-the-environments-own.md) | An HTTPS entrance of the environment's own | Accepted; amended by 247 |
| [202](0202-the-network-policies-are-enforced-and-proven.md) | The network policies are enforced, and proven | Accepted; amended by 266 |
| [203](0203-the-clusters-commands-and-the-deployment-rehearsal.md) | The cluster's commands, and the deployment rehearsal | Accepted; amends 150; amended by 217, 219, 234 and 268 |
| [204](0204-the-java-services-stay-on-javas-long-term-support-release.md) | The Java services stay on Java's long-term-support release | Accepted |
| [205](0205-a-person-changes-their-own-password.md) | A person changes their own password | Accepted; amends 119 and 185 |
| [206](0206-a-refusal-of-the-database-is-answered-for-the-rule-that-refused-it.md) | A refusal of the database is answered for the rule that refused it | Accepted |
| [207](0207-the-model-of-the-signals-names-units-labels-and-a-cap-on-series.md) | The model of the signals: names, units, labels and a cap on series | Accepted; amends 143; amended by 232 |
| [208](0208-no-signal-by-organization.md) | No signal by organization | Accepted |
| [209](0209-objectives-their-targets-and-their-windows.md) | Objectives, their targets and their windows | Accepted |
| [210](0210-sampling-at-the-collector-and-nothing-spent-with-export-off.md) | Sampling at the collector, and nothing spent with export off | Accepted; amends 9 |
| [211](0211-dashboards-as-code.md) | Dashboards as code | Accepted; amends 143 |
| [212](0212-alerts-by-the-spending-of-the-budget-and-a-few-by-cause.md) | Alerts by the spending of the budget, and a few by cause | Accepted; amends 143 |
| [213](0213-a-rehearsal-of-the-alerts-against-the-real-stack.md) | A rehearsal of the alerts against the real stack | Accepted; amends 143 |
| [214](0214-a-local-test-receiver-for-the-notifications.md) | A local test receiver for the notifications | Accepted |
| [215](0215-telemetry-without-personal-data.md) | Telemetry without personal data | Accepted; amends 143 |
| [216](0216-the-observability-configured-from-the-repository-and-in-the-stack-under-test.md) | The observability configured from the repository, and in the stack under test | Accepted; amends 143 and 177 |
| [217](0217-the-observability-inside-the-local-cluster.md) | The observability inside the local cluster, on demand | Accepted; amends 195, 197 and 203; amended by 228 and 234 |
| [218](0218-the-panel-and-the-dashboards-read-one-computation-of-health.md) | The panel and the dashboards read one computation of health | Accepted |
| [219](0219-a-node-of-four-processors-for-the-rehearsal.md) | A node of four processors for the rehearsal | Accepted; amends 195 and 203 |
| [220](0220-a-run-that-leaves-a-mailbox-unread-is-a-failed-run.md) | A run that leaves a mailbox unread is a failed run | Accepted |
| [221](0221-a-services-heap-takes-half-of-its-containers-memory.md) | A service's heap takes half of its container's memory | Accepted; amends 188; amended by 261 |
| [222](0222-the-stack-job-pulls-the-observability-image.md) | The stack's job pulls the observability image instead of keeping it | Accepted; amends 150 |
| [223](0223-the-stack-under-test-takes-an-abandoned-evaluation-after-a-minute.md) | The stack under test takes an abandoned evaluation of the invariants after a minute | Accepted; amends 115 |
| [224](0224-only-mains-runs-write-the-ci-caches.md) | Only main's runs write the CI's caches | Accepted; amends 150 |
| [225](0225-versions-change-blue-green-not-by-percentages.md) | Versions change blue-green, not by percentages | Accepted; amends 190 and 193; amended by 264 |
| [226](0226-argo-rollouts-as-the-controller-of-the-changes.md) | Argo Rollouts as the controller of the changes of version | Accepted; amends 193 and 196 |
| [227](0227-every-migration-leaves-the-version-before-working.md) | Every migration leaves the version before working, and a check requires it | Accepted; amends 150 |
| [228](0228-what-the-analyses-measure-and-their-thresholds.md) | What the analyses of a change measure, with which traffic and which thresholds | Accepted; amends 217 |
| [229](0229-a-stopping-process-releases-its-claims.md) | A process that stops releases the evaluations it claimed | Accepted; amends 115 |
| [230](0230-the-new-worker-consumes-from-birth.md) | The new version's worker consumes from birth | Accepted |
| [231](0231-the-api-changes-first-then-the-panel.md) | The API changes first; the panel, the worker and the simulator after it held | Accepted |
| [232](0232-the-signals-name-the-version-that-emits-them.md) | The signals name the version that emits them | Accepted; amends 207 |
| [233](0233-the-rehearsals-fault-and-its-checks.md) | The rehearsal of the changes of version, its broken versions and its bites | Accepted |
| [234](0234-the-commands-of-the-changes-of-version.md) | The commands of the changes of version, and what Terraform declares | Accepted; amends 200, 203 and 217 |
| [235](0235-the-ci-rehearses-the-changes-of-version.md) | The CI rehearses the changes of version in a job of its own | Accepted; amends 150 |
| [236](0236-the-chart-upgrader-runs-every-minute.md) | The charts' upgrade runs every minute, not only when the API starts | Accepted; amends 16 |
| [237](0237-the-long-runs-note-the-runners-own-speed.md) | The long runs note the runner's own speed | Accepted; amends 150 |
| [238](0238-kafka-over-tls-with-a-user-by-configuration.md) | Kafka over TLS with a user, by configuration | Accepted; amends 190; amended by 265 |
| [239](0239-the-migrations-need-no-superuser.md) | The migrations need no superuser | Accepted; amends 176 |
| [240](0240-in-the-cloud-the-same-chart-on-managed-services.md) | In the cloud, the same chart on managed services | Accepted; amends 197 and 198 |
| [241](0241-the-region-is-ohio.md) | The region is Ohio | Accepted |
| [242](0242-a-network-with-one-way-in.md) | A network with one way in | Accepted |
| [243](0243-postgresql-from-rds.md) | PostgreSQL from RDS | Accepted |
| [244](0244-kafka-from-msk-at-an-older-version.md) | Kafka from MSK, at an older version | Accepted |
| [245](0245-the-secrets-stay-out-of-the-code-and-the-state.md) | The secrets stay out of the code and the state | Accepted |
| [246](0246-the-images-come-from-the-accounts-registry.md) | The images come from the account's registry | Accepted |
| [247](0247-the-way-in-is-a-network-load-balancer.md) | The way in is a network load balancer | Accepted; amends 34, 47 and 201 |
| [248](0248-the-observability-in-the-cloud-is-the-same.md) | The observability in the cloud is the same | Accepted |
| [249](0249-the-clouds-state-in-a-bucket-of-the-account.md) | The cloud's state in a bucket of the account | Accepted |
| [250](0250-the-copies-and-the-goals-of-a-recovery.md) | The copies, and the goals of a recovery | Accepted; amended by 269 and 296 |
| [251](0251-two-sizes-by-their-values-alone.md) | Two sizes, by their values alone | Accepted; amends 34 |
| [252](0252-each-identity-may-do-the-least-it-needs.md) | Each identity may do the least it needs | Accepted |
| [253](0253-the-cloud-is-tested-without-an-account.md) | The cloud is tested without an account | Accepted; amends 148 and 197 |
| [254](0254-the-cost-from-the-plan-and-public-prices.md) | The cost, from the plan and public prices | Accepted; amends 148 |
| [255](0255-what-belongs-to-the-account.md) | What belongs to the account | Accepted |
| [256](0256-load-with-k6-and-the-core-with-jmh.md) | Load with k6, and the core with JMH | Accepted; amended by 275 |
| [257](0257-the-loads-scenarios-and-the-objectives-as-their-thresholds.md) | The load's scenarios, and the objectives as their thresholds | Accepted |
| [258](0258-the-figures-their-raw-data-and-the-machines-sheet.md) | The figures, their raw data and the machine's sheet | Accepted; amends 148 |
| [259](0259-the-benchmarks-of-the-core.md) | The benchmarks of the core | Accepted; amends 148; amended by 275 |
| [260](0260-a-reads-events-are-applied-in-one-transaction.md) | A read's events are applied in one transaction | Accepted; amends 76 |
| [261](0261-a-services-heap-takes-35-percent-of-its-containers-memory.md) | A service's heap takes 35 % of its container's memory | Accepted; amends 221 |
| [262](0262-three-brokers-and-the-copies-of-an-event.md) | Three brokers, and the copies of an event | Accepted; amends 199 |
| [263](0263-strimzis-operator-runs-the-three-brokers.md) | Strimzi's operator runs the three brokers | Accepted; amends 196 and 199 |
| [264](0264-three-nodes-on-request.md) | Three nodes, on request | Accepted; amends 195, 200 and 225 |
| [265](0265-the-authority-of-kafkas-certificates.md) | The authority of Kafka's certificates, by configuration | Accepted; amends 238 |
| [266](0266-the-chaos-experiments.md) | The chaos experiments | Accepted; amends 199 and 202 |
| [267](0267-a-stopping-service-ends-what-it-began.md) | A service that stops ends what it began with its events | Accepted; amends 74 and 76 |
| [268](0268-what-the-ci-runs-of-the-measures.md) | What the CI runs of the measures | Accepted; amends 203 |
| [269](0269-after-the-database-goes-back.md) | What is done when the database goes back | Accepted; amends 250 |
| [270](0270-a-consumer-that-dies-gives-up-its-partitions-after-15-seconds.md) | A consumer that dies gives up its partitions after 15 seconds | Accepted; amends 76 |
| [271](0271-the-code-analysis-runs-on-every-branch.md) | The code analysis runs on every branch | Accepted; amends 150 |
| [272](0272-a-short-front-page-that-leads-to-its-proofs.md) | A short front page that leads to its proofs | Accepted; amends 148, 149, 151, 153 and 185 |
| [273](0273-diagrams-as-text-generated-where-they-can-be.md) | Diagrams as text, generated where they can be | Accepted; amends 148 |
| [274](0274-the-documents-pictures-are-checked-in-the-tests-browser.md) | The documents' pictures are checked in the tests' browser | Accepted |
| [275](0275-the-code-analysis-compiles-the-java-it-reads.md) | The code analysis compiles the Java it reads | Accepted; amends 150, 256 and 259 |
| [276](0276-the-captures-come-from-a-script-that-drives-the-panel.md) | The captures come from a script that drives the panel | Accepted; amended by 298 |
| [277](0277-what-the-repository-keeps-of-the-captures.md) | What the repository keeps of the captures | Accepted; amends 148 |
| [278](0278-lists-that-come-from-the-code.md) | The documents' lists that come from the code are written by a command and checked | Accepted; amends 148 |
| [279](0279-the-register-of-decisions-is-checked.md) | The register of the decision records is checked, and indexed by topic | Accepted; amends 148 |
| [280](0280-reconciliation-locks-in-the-order-each-path-takes.md) | Reconciliation's rows are locked in the order each path takes, behind the organization's row | Accepted; amends 99 |
| [281](0281-the-ci-keeps-each-long-jobs-summary-with-every-run.md) | The CI keeps each long job's summary with every run | Accepted; amends 150 |
| [282](0282-every-document-has-its-spanish-pair-and-make-lint-keeps-them-together.md) | Every document has its Spanish pair, and make lint keeps the two together | Accepted |
| [283](0283-the-panel-speaks-its-readers-language.md) | The panel speaks its reader's language, and says the API's English by its type or its shape | Accepted |
| [284](0284-the-demo-data-and-the-captures-in-each-language.md) | The demo data and the captures, in each language | Accepted |
| [285](0285-each-language-is-checked-in-a-browser-of-its-own.md) | The panel's mechanical check runs each language in a browser of its own, at once | Accepted |
| [286](0286-each-record-of-the-api-has-a-schema-of-its-own.md) | Each record the API reads or answers has a schema of its own in the OpenAPI document | Accepted |
| [287](0287-the-api-is-described-beside-its-code.md) | The API is described beside its code, and every operation ends with the same four paragraphs | Accepted |
| [288](0288-the-reference-examples-are-recorded-calls.md) | The reference's examples are recorded calls | Accepted |
| [289](0289-the-api-reference-is-written-from-the-document.md) | The API reference is written from the document, in each language | Accepted; amended by 297 |
| [290](0290-the-catalogue-of-errors-and-the-simulators-routes-come-from-the-code.md) | The catalog of errors and the simulators' routes come from the code | Accepted |
| [291](0291-a-retry-that-meets-its-twins-key-answers-it.md) | A retry that meets the key its twin registered answers it | Accepted; amends 40 |
| [292](0292-the-relay-no-longer-counts-copies.md) | The relay no longer counts the copies it sends | Accepted; amends 74 and 84 |
| [293](0293-identifiers-of-one-millisecond-keep-their-order.md) | Identifiers of one millisecond keep the order they were made in | Accepted; amends 5 |
| [294](0294-an-evaluation-releases-only-its-own-claim.md) | An evaluation releases only its own claim, and a busy organization is not a failing one | Accepted; amends 115 |
| [295](0295-every-answer-says-what-happened.md) | Every answer says what happened, the same on every path | Accepted; amends 7 |
| [296](0296-in-the-cloud-a-restore-starts-with-no-worker.md) | In the cloud, a restored database starts with no worker | Accepted; amends 250 |
| [297](0297-the-document-declares-what-the-api-answers.md) | The API's document declares what the API answers and what it refuses | Accepted; amends 289 |
| [298](0298-ffmpegs-image-is-watched-and-hardened-as-the-others.md) | FFmpeg's image is watched and hardened as the others are | Accepted; amends 276 |
| [299](0299-the-mechanical-check-resizes-the-window-for-every-width.md) | The mechanical check opens each screen once and resizes the window for every width | Accepted |
| [300](0300-the-english-is-written-in-american-spelling.md) | The English is written in American spelling, with one name for each thing | Accepted |
| [301](0301-the-version-is-one-number-written-by-one-command.md) | The version is one number, written by one command | Accepted |
| [302](0302-dependabot-proposes-version-updates-once-a-month.md) | Dependabot proposes version updates once a month | Accepted; amends 150 and 187 |
| [303](0303-the-inventories-are-attested-by-actions-attest.md) | The inventories are attested by actions/attest | Accepted; amends 194 |
| [304](0304-the-social-preview-is-drawn-by-a-command.md) | The social preview is drawn by a command and checked by make lint | Accepted |
<!-- /decisions -->
