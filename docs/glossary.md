# Glossary

The product's words, each with one meaning, and the name each one has in the code: a class, a table, a value of an enum
or a command. For whoever reads the documents, the API or the code. The documents use these words, and no others, for
these things.

## Organizations and access

| Term | What it is | In the code |
| --- | --- | --- |
| organization | The tenant: every account, entry and operation belongs to one ([ADR 8](adr/0008-active-organization.md)). | `identity.organizations` |
| user | A person who signs in to the panel. | `identity.users` |
| membership | A user's place in an organization, with one role. | `identity.memberships` |
| role | What a member may do: owner, admin, operator or viewer ([the permissions of each](api/README.md#roles-and-permissions)). | `Role` |
| permission | The right to one kind of operation, declared by the operation and checked before its content is read ([ADR 113](adr/0113-the-permission-before-the-content.md)). | `Permission` |
| API token | A program's credential: a secret kept as its SHA-256, with scopes ([ADR 101](adr/0101-api-tokens-with-a-fingerprint-and-scopes.md)). | `identity.api_tokens` |
| scope | A permission that an API token holds. | `scopes` of `identity.api_tokens` |
| session | The credential of a person signed in to the panel, a same-origin cookie ([ADR 4](adr/0004-panel-session-same-origin-cookie.md)). | `identity.sessions` |
| invitation | How a person joins an organization ([ADR 156](adr/0156-people-join-through-invitations.md)). | `identity.invitations` |
| actor | Who did something: a person, an API token or the system ([ADR 48](adr/0048-system-actor.md)). | `ActorKind`: `PERSON`, `TOKEN`, `SYSTEM` |
| security event | A fact about access, kept in a trail that only grows ([ADR 181](adr/0181-security-events-are-kept-in-a-trail-that-only-grows.md)). | `identity.security_events`, `SecurityEventKind` |
| idempotency key | The header a client sends with a write, so that a retry gets the first attempt's effect and answer ([ADR 24](adr/0024-idempotency-by-header-and-fingerprint.md)). | `Idempotency-Key`, `common.idempotency_keys` |
| fingerprint | The digest of a write's request, kept with its idempotency key: the same key with another request is refused. | `Fingerprints` |

## Accounts

| Term | What it is | In the code |
| --- | --- | --- |
| chart of accounts | An organization's accounts, written with the organization from a versioned catalogue that also upgrades it ([ADR 16](adr/0016-starter-chart-with-the-organization.md)). | `accounts.charts`, `ChartInstaller`, `ChartUpgrader` |
| account | Where the ledger records money, of one account type. | `accounts.accounts` |
| account type | Asset, liability, equity, income or expense; it gives an account its normal side. | `AccountType`, `NormalSide` |
| group account | An account that gathers others and takes no entries. | `AccountKind.GROUP` |
| posting account | An account that takes entries, in one currency. | `AccountKind.POSTING` |
| system purpose | The stable name by which a module finds a system account, such as the rail clearing account. | `AccountPurpose` |
| balance constraint | Whether an account's balance may not go below zero (`non_negative`) or has no constraint (`none`). | `BalanceConstraint` |
| holder | The customer or the merchant a wallet belongs to, with their document. | `accounts.holders`, `HolderKind` |
| wallet | A holder's liability account in one currency, which may not go below zero ([ADR 15](adr/0015-wallets-are-ledger-accounts.md)). | `accounts.wallets` |
| currency | A currency of the ledger; COP and USD come with it. Every entry balances in each currency. | `accounts.currencies` |
| minor unit | The smallest unit of a currency: every amount is an integer of it ([ADR 25](adr/0025-money-in-integers.md)). | `Money` |

## Entries, balances and holds

| Term | What it is | In the code |
| --- | --- | --- |
| entry | A journal entry: two or more lines whose debits equal their credits, numbered, and never changed or deleted ([ADR 21](adr/0021-journal-entry-model.md)). | `ledger.entries`, `Entry`, `EntryKind` |
| line | One debit or one credit of an entry, on one posting account. | `ledger.entry_lines`, `Line`, `Side` |
| reversal | A new entry that undoes another and is linked to it. | `EntryKind.REVERSAL` |
| ledger balance | What an account holds: its lines added up on its normal side. | `Balance.balance` |
| available balance | The ledger balance minus what holds set aside: what may be spent. | `Balance.available()` |
| hot account | An account with no balance constraint, such as the rail clearing account: its balance is folded from deltas, so entries do not wait for each other on it ([ADR 22](adr/0022-balances-and-hot-accounts.md)). | `BalanceConstraint.NONE` |
| balance delta | What an entry adds to a hot account's balance, kept apart until the worker folds it in. | `ledger.balance_deltas`, `BalanceFolder` |
| hold | Money set aside in an account's balance, without an entry, until it is captured, released or expires ([ADR 28](adr/0028-holds-set-aside-in-the-balance.md)). | `ledger.holds`, `Hold`, `HoldStatus` |
| capture | The entry that takes a hold's money, all of it or less, once ([ADR 29](adr/0029-single-partial-capture.md)). | `EntryKind.HOLD_CAPTURE`, `HoldStatus.CAPTURED` |
| release | The end of a hold without an entry: its money is available again. | `HoldStatus.RELEASED` |
| expiry | The end of a hold at its date, by the worker ([ADR 30](adr/0030-hold-expiry.md)). | `HoldStatus.EXPIRED`, `HoldExpirer` |
| lock order | The one order in which every transaction takes its locks ([ADR 58](adr/0058-lock-order-with-prices-and-charges.md) and the records that amend it). | — |

## Payments and the rail

| Term | What it is | In the code |
| --- | --- | --- |
| rail | The instant-payment system that moves money between participants; here, a simulator of this repository ([ADR 34](adr/0034-the-simulated-rail.md)). | `InstantPaymentRail`, `rail-simulator` |
| participant | A party of the rail, with a key of its own ([ADR 174](adr/0174-each-participant-brings-its-own-key-to-the-rail.md)); each organization becomes one the first time it needs the rail. | `payments.rail_participants`, `rail.participants` |
| payment key | An alias, such as a mobile number or an email, that the rail's directory resolves to a wallet ([ADR 40](adr/0040-payment-keys-and-holder-documents.md)). | `payments.wallet_keys`, `KeyType` |
| key directory | The rail's register of payment keys. | `rail.directory_keys` |
| payment | An incoming payment: money a payer sends over the rail to a wallet's key, accepted at once and credited when the rail settles ([ADR 35](adr/0035-accept-then-credit-on-settlement.md)). | `payments.incoming_payments`, `IncomingPayment`, `PaymentStatus` |
| transfer | The rail's record of one movement of money between participants. | `rail.transfers` |
| settlement | The rail's final move of a transfer's money; nothing is credited before it. | `rail.settlements`, `SettlementNotice` |
| unapplied payment | A payment the rail settled for a wallet that no longer takes it: it waits in account 2600 until it is returned ([ADR 37](adr/0037-unapplied-payments.md)). | `PaymentStatus.UNAPPLIED`, `AccountPurpose.INCOMING_PAYMENTS_TO_RETURN` |
| return | A whole payment sent back to its payer through the rail; it undoes the payment's charges ([ADR 55](adr/0055-a-return-undoes-the-charges.md)). | `payments.payment_returns`, `EntryKind.PAYMENT_RETURN` |
| refund | An amount of a payment sent back to its payer through the rail; it keeps the payment's charges and never mixes with a return ([ADR 65](adr/0065-refunds-are-partial-returns-that-keep-the-charges.md)). | `payments.payment_refunds`, `RefundStatus` |
| rail clearing account | The asset account 1100: what the organization has at the rail ([ADR 89](adr/0089-reconcile-the-account-not-the-operations.md)). | `AccountPurpose.RAIL_CLEARING` |
| QR code | The code, static or dynamic, that a payer scans to pay one of a wallet's active payment keys ([ADR 41](adr/0041-qr-codes.md)). | `QrService` |
| fault | A failure that the simulator applies on purpose, to the next operation or until it is switched off: a rejection, slowness, a duplicate, a lost answer and, at the bank, the return of what a batch paid. | `Fault`, `rail.faults`, `bank.faults` |

## Charges

| Term | What it is | In the code |
| --- | --- | --- |
| price | A version of the rates a payment is charged, in force from an instant ([ADR 49](adr/0049-prices-are-versions-in-force-from-an-instant.md)). | `pricing.fee_tariffs`, `FeeTariff` |
| charge | What a payment is charged, written once with its base, rate and price version ([ADR 50](adr/0050-charges-written-for-good.md)). | `pricing.payment_charges`, `ChargeConcept` |
| fee | What the organization charges a merchant for a payment. | `ChargeConcept.FEE` |
| VAT | The tax on the fee. | `ChargeConcept.VAT`, `pricing.vat_rates` |
| withholding | A tax withheld from a merchant's payment and owed to the tax authority, credited to account 2500 ([ADR 53](adr/0053-one-account-for-every-withholding.md)). | `ChargeConcept.WITHHOLDING`, `WithholdingTax`, `pricing.withholding_rules` |
| withholding summary | What a merchant was withheld in a period, with what a certificate needs; it is not a certificate ([ADR 56](adr/0056-the-withholding-summary.md)). | `WithholdingSummaryService` |
| release schedule | The delay after which a merchant's payment may be spent: a hold keeps its net until the release date ([ADR 54](adr/0054-release-schedule-with-holds.md)). | `pricing.release_delays`, `ReleaseDelay` |

## Payouts and the bank

| Term | What it is | In the code |
| --- | --- | --- |
| payout | Money a wallet's holder sends to a bank account, in a batch of the bank; it leaves the wallet when it is requested ([ADR 59](adr/0059-payout-leaves-the-wallet-when-requested.md)). | `payouts.payouts`, `Payout`, `PayoutStatus` |
| destination | The bank account a payout goes to. It copies the holder's name and document when it is added, and is never edited, only deactivated ([ADR 68](adr/0068-payout-destinations-and-limits.md)). | `payouts.destinations` |
| batch | Payouts that a cut takes, sent to the bank in one file. A cut makes one batch, or more when its payouts exceed a batch's size ([ADR 61](adr/0061-batches-with-a-fixed-file-and-a-cutoff.md)). | `payouts.batches`, `BatchStatus` |
| cutoff | The moment that closes a batch: on its schedule, or by hand. | `Cutoff`, `BatchCutoffJob` |
| bank | The bank that pays the payouts; here, a simulator of this repository ([ADR 67](adr/0067-the-simulated-bank.md)). | `PayoutBank`, `SimulatorBank` |
| bank file | A batch's file, or the bank's answer to it ([ADR 62](adr/0062-files-through-an-outbox-and-a-status-query.md)). | `payouts.bank_files`, `bank.files` |
| business day | The simulated bank's day, closed by hand ([ADR 63](adr/0063-the-simulated-bank-day.md)). | `bank.calendar`, `bank.day_closes` |

## Events and webhooks

| Term | What it is | In the code |
| --- | --- | --- |
| fact | Something that happened in the ledger: a line of an entry, a change of a hold, a step of a payment, a return, a refund or a payout, a fact of the reconciliation, a seal. | — |
| event | A fact as it leaves the ledger: a JSON message of a type and a version, on its topic ([ADR 80](adr/0080-event-schemas-in-the-repository.md)). | `EventCatalog.EventType` |
| topic | The Kafka topic of one kind of fact ([the topics](events/README.md#topics)). | `EventCatalog.Topic` |
| outbox | The table where each event is written in its fact's transaction, for the relay to publish ([ADR 70](adr/0070-transactional-outbox-by-polling.md)). | `common.outbox`, `Outbox` |
| lane | One of the outbox's eight lanes, chosen by the event's key: one relay at a time publishes a lane, oldest event first ([ADR 74](adr/0074-the-relay-keeps-the-order-of-each-key.md)). | `common.outbox_lanes` |
| relay | The process of the API that publishes the outbox to Kafka. | `OutboxRelay` |
| consumer | A process of the worker that reads a topic and applies each event once. | `EventConsumer`, `ConsumerDefinition` |
| inbox | The table where a consumer records each event it applied, in the effect's transaction ([ADR 76](adr/0076-consumers-with-an-inbox-and-manual-commits.md)). | `common.inbox`, `Inbox` |
| retry topic | Where a consumer puts an event that failed, to try it again after a wait that grows ([ADR 77](adr/0077-retry-topics-and-a-failed-topic.md)). | `ledger.<consumer>.retry.<n>` |
| failed topic | Where an event that failed every retry waits, with its reason, until it is reprocessed. | `ledger.<consumer>.failed`, `make reprocess-failed` |
| drill | A failure switched on by hand in a consumer, on the local stack, the stack under test or the local cluster: it refuses every event, or those of one organization, which go through the retry topics to the failed topic ([ADR 83](adr/0083-event-operations-on-the-worker.md)). | `Drills`, `make drill-on` |
| projection | Data built from the events for reading, and built again from its topic when needed ([ADR 78](adr/0078-fact-topics-never-expire-projections-rebuilt-by-replay.md)). | `MovementProjection` |
| movement | A line of an entry as the movements projection keeps it ([ADR 79](adr/0079-the-movements-projection.md)). | `ledger.movements`, `movement.recorded` |
| rebuild by replay | Dropping a projection and reading its topic again from the start. | `make projection-rebuild` |
| lag | How far a consumer is behind its topic, or the relay behind the outbox ([ADR 85](adr/0085-consumer-lag-measured-by-the-worker.md)). | `common.consumer_lag` |
| webhook | An event sent to a webhook destination: signed, retried, and disabled after failures ([ADR 81](adr/0081-webhooks.md)). | `webhooks` |
| webhook destination | An address of the organization's that receives the types of event it chose. | `webhooks.endpoints`, `Endpoint` |
| delivery | One event for one webhook destination, with its attempts. | `webhooks.deliveries`, `webhooks.attempts` |

## Reconciliation

| Term | What it is | In the code |
| --- | --- | --- |
| settlement day | The rail's day, closed by hand; each close leaves every organization enrolled in the rail a settlement file ([ADR 88](adr/0088-the-rail-settlement-day-and-its-file.md)). | `rail.settlement_day`, `rail.settlement_closes` |
| settlement file | The file the rail leaves a participant when a settlement day closes, with its position. The simulator calls it a statement. | `reconciliation.files`, `rail.statements` |
| mailbox | Where the simulated rail leaves the settlement files, read by cursor ([ADR 90](adr/0090-settlement-files-through-a-mailbox-one-effect-each.md)). | `rail.mailbox`, `MailboxService` |
| difference | What a settlement file and the ledger do not agree on, of one of five types ([ADR 93](adr/0093-five-types-of-difference-and-how-each-closes.md)). | `reconciliation.differences`, `DifferenceType` |
| adjusting entry | The entry that closes a difference, on two accounts ([ADR 94](adr/0094-the-adjusting-entry-and-its-two-accounts.md)). | `EntryKind.RECONCILIATION_ADJUSTMENT` |
| adjustment | The proposal to close a difference with an adjusting entry: one person proposes it and another approves it ([ADR 95](adr/0095-two-people-for-every-adjustment.md)). The code keeps its first name, resolution ([ADR 114](adr/0114-the-names-of-the-api.md)). | `reconciliation.resolutions`, `ResolutionService` |
| proof of balance | The equality between the rail clearing account and the last reconciled settlement file, with what is in transit and the open differences; what it leaves over must be zero ([ADR 96](adr/0096-the-proof-of-balance.md)). | `ProofService` |

## Reports, seals and health

| Term | What it is | In the code |
| --- | --- | --- |
| statement | An account's or a wallet's movements over a period, from the movements projection ([ADR 104](adr/0104-statement-from-the-projection-trial-balance-from-the-ledger.md)). | `StatementQueries` |
| trial balance | For a period and a currency, each posting account's opening balance, debits, credits and closing balance, read from the ledger in one snapshot ([ADR 104](adr/0104-statement-from-the-projection-trial-balance-from-the-ledger.md)). | `TrialBalanceService` |
| merchant settlement | A merchant's report of a period, built from its wallet's lines and tied to the ledger ([ADR 105](adr/0105-the-merchant-settlement.md)). | `SettlementService` of `payouts` |
| seal | A set of an organization's entries whose canonical form is hashed and chained to the seal before it; each entry is in one seal ([ADR 106](adr/0106-seals-by-membership-not-by-ranges.md)). | `ledger.seals`, `ledger.sealed_entries`, `SealingJob` |
| seal chain | The order of an organization's seals: each holds the hash of the one before ([ADR 107](adr/0107-the-canonical-form-and-the-chain.md)). | `ledger.seal_chains` |
| canonical form | The fixed, versioned form of an entry that a seal hashes. | `CanonicalForm` |
| verification | Reading the sealed entries again and comparing them with their seals ([ADR 109](adr/0109-what-the-verification-detects.md)). | `make seals-verify` |
| guarantee | A rule that the database enforces by itself, a constraint or a trigger, whatever a service does; a test breaks each one on purpose ([the list](guarantees.md), [ADR 128](adr/0128-the-inventory-of-guarantees.md)). | `Catalog.Guarantee` of the tests |
| invariant | A rule that must always hold, checked in a read-only snapshot by the modules that hold its data, each its part ([the list](invariants.md)). | `Invariant`, `InvariantEvaluator` |
| system health | Counts and ages of the whole system, computed by the API when asked, from the outbox and the projections and from what the worker measured of its consumers and jobs, with a state by thresholds ([ADR 116](adr/0116-the-health-of-the-system.md)). | `SystemHealth`, `HealthMetrics` |
| customer-funds indicator | What is owed to customers, against the money at the rail and at the bank ([ADR 122](adr/0122-the-customer-funds-indicator.md)). | `OrganizationBalanceService.CustomerFunds` |
| webhook test receiver | A webhook destination inside the simulator, for the tests and the demo ([ADR 82](adr/0082-webhook-test-receiver-in-the-simulator.md)). | `receiver.receivers` |

## Operations

| Term | What it is | In the code |
| --- | --- | --- |
| background job | Work a service runs by itself on a schedule, such as sealing or expiring holds ([the jobs](operations/jobs.md)). | `@Scheduled` methods, `MonitoredJob` |
| objective | A target for what the product's users see, with its indicator, its window and its error budget ([ADR 209](adr/0209-objectives-their-targets-and-their-windows.md)). | `slo:objective` in `deploy/observability/rules/objectives.yaml` |
| error budget | The share of an objective's requests, events or time that may be bad in its window. | `deploy/observability/rules/objectives.yaml` |
| fast burn, slow burn | An error budget spent at more than 14.4 times, or 6 times, the pace that would spend it in its window; each has its alert ([ADR 212](adr/0212-alerts-by-the-spending-of-the-budget-and-a-few-by-cause.md)). | the alerts `…BudgetFastBurn` and `…BudgetSlowBurn` |
| blue-green | The form of the local cluster in which a new version comes up whole beside the one that serves, then takes all the traffic at once ([ADR 225](adr/0225-versions-change-blue-green-not-by-percentages.md)). | `versionChange.blueGreen` of the chart |
| analysis | The measure of the objectives' indicators on a new version, before and after the switch, that decides whether it keeps the traffic ([ADR 228](adr/0228-what-the-analyses-measure-and-their-thresholds.md)). | `AnalysisTemplate` of the chart |
