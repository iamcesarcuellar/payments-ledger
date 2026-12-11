# payments-ledger

[Español](README.es.md)

[![CI](https://github.com/iamcesarcuellar/payments-ledger/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/iamcesarcuellar/payments-ledger/actions/workflows/ci.yml)

A ledger and payments engine for a wallet or a marketplace in Colombia. It records every movement of money as a balanced entry that
never changes, takes instant payments, pays out to bank accounts, charges fees and their taxes, publishes what happens as events, and
reconciles each day against the payment rail's settlement file. Java, PostgreSQL and Kafka, with a web panel in React.

**It has never run in production.** Its first version is [`1.0.0`](docs/releases/1.0.0.md), the rail and the bank are simulated, the
data is synthetic, and its cloud environment was never created ([what it is not](#what-it-is-not)).

## Five things to look at

<!-- given: 200 transfers; 99 out -->

1. **Not a peso more, not a peso less.** The database itself refuses an entry that does not balance, or a wallet below zero
   ([its rules](docs/guarantees.md)). In a run that killed the database under load, the API answered <!-- figure: chaos/database kept -->2,515<!-- end --> operations: all of
   them were in the ledger, with no duplicates ([the experiment](docs/operations/chaos.md#database)).
2. **Each event, one effect.** In a run that killed two of three Kafka brokers under load, Kafka ended up with <!-- figure: chaos/brokers repeated.extraRecords -->4<!-- end -->
   duplicate events, and each event was still applied once ([the experiment](docs/operations/chaos.md#brokers)).
3. **Reconciliation finds every planted difference.** A test generates days of payments and plants differences of five types in their
   settlement files. The product must find those and no others, and leave zero pesos unexplained
   ([the test](backend/tests/src/test/java/com/iamcesarcuellar/ledger/tests/properties/ReconciliationPropertyTest.java),
   [how it works](docs/reconciliation.md)).
4. **A version that fails its analysis before the switch gets no outside traffic.** Versions change blue-green, on Kubernetes: the new one is measured with
   test traffic first. On every push, [the CI](.github/workflows/ci.yml) deploys one that is broken on purpose, and checks that it
   answered zero requests from outside ([how a new version takes over](docs/operations/versions.md)).
5. **Measured, even with one account in every transfer.** With 200 transfers a second through the organization's payout bank account, 99 out of
   every hundred took at most <!-- figure: load/accounts scenarios.system.p99 -->19.6<!-- end --> ms. Through one customer's wallet, which each transfer has to lock, the same share took at
   most <!-- figure: load/accounts scenarios.wallet.p99 -->1,090.2<!-- end --> ms ([why](docs/performance/README.md#hot-accounts-and-why-they-do-not-stop-the-rest)).

## See it run

<!-- given: 200,000 pesos; 2,700; 513 and; 3,000; 193,787; 206,213 each -->

![The simulated rail sends a merchant a payment of 200,000 pesos. The payment pays a fee of 2,700, its VAT of 513 and a withholding of 3,000: the merchant keeps 193,787. In the end, debits and credits are 206,213 each, and the panel says that they balance.](docs/captures/en/payment-arrives.gif)

*A payment arrives, pays its fee and its taxes, and everything balances.* There is more in [a walk through the panel](docs/panel.md).

To run it yourself, you need Docker, with Compose, and `make`:

```sh
git clone https://github.com/iamcesarcuellar/payments-ledger.git
cd payments-ledger
make demo
```

The first time takes longer, because it downloads and builds everything. Then open the panel at <http://127.0.0.1:8701>, and sign in as
`demo@example.com` with the password `password`. Start with **Entries**, where each entry can also be shown as T accounts, and
**Reconciliation**, which has a day with a difference of each kind. `make down` stops everything, and
[the local stack](docs/local-stack.md) tells the rest.

<!-- given: 127.0.0.1; 8701 -->

## What it is not

- **Not in production.** It has never run there, nor served real traffic.
- **Not connected to anything.** The rail is modeled on the public architecture of Bre-B, the instant-payment system of Colombia's
  central bank, the Banco de la República. Nothing here connects to either of them or to any institution, and the Bre-B seal is not
  used ([what is simulated](docs/simulators.md)).
- **Not in the cloud.** Its AWS environment is written as code that was never applied: no resource was created, and no account was
  used ([the design](docs/operations/cloud.md)).
- **Not complete.** There is no currency conversion, credit, cards or risk rules ([the roadmap](docs/roadmap.md)), and no second
  factor or password recovery ([security](docs/security/README.md#what-there-is-not)).

## Architecture

Every movement of money is written with its events, in one PostgreSQL transaction. A relay in the API sends them to Kafka, and the
worker applies them. While Kafka is down, the API keeps moving money.

<!-- diagram: pieces -->

```mermaid
flowchart TB
  web["web<br/>the panel, in React"]
  api["ledger-api<br/>the HTTP API, and the relay of the events"]
  worker["ledger-worker<br/>the event consumers, and the scheduled work"]
  simulator["rail-simulator<br/>a payment rail and a bank, both simulated"]
  postgres[("PostgreSQL")]
  kafka[["Kafka"]]
  web -->|"HTTP"| api
  web -->|"the simulator's controls"| simulator
  api <-->|"payment messages, signed"| simulator
  simulator <-->|"bank files, settlement files"| worker
  api -->|"the events, relayed"| kafka
  kafka -->|"the events"| worker
  api -->|"entries, with their events"| postgres
  worker -->|"each event's effect, and entries of its own"| postgres
  simulator -->|"schemas of its own"| postgres
```

<!-- /diagram -->

This diagram is generated from the code, and the CI fails when it is out of date. The same goes for those of the modules, the Kafka
topics and the states of a payment, in [the architecture](docs/architecture.md). Why it is built this way:
[the decisions](docs/adr/README.md).

## How money moves

By double entry. One payment to a merchant creates this entry, with example fee and tax rates:

<!-- given: 1100; 4100; 2400; 2500; 200,000; 200,000 and; 2,700; 513 and; 3,000; 193,787; 206,213 each -->

![One entry, in T accounts. The rail's clearing account (1100) is debited 200,000. The merchant's wallet is credited 200,000 and debited a fee of 2,700, its VAT of 513 and a withholding of 3,000: it keeps 193,787. Fee income (4100), VAT payable (2400) and withholdings payable (2500) are credited with those three. Debits and credits are 206,213 each.](docs/drawings/payment-in-t-accounts.svg)

And this is the path of that payment, from the rail's message to its last effect:

<!-- names:
backend/pom.xml: ledger-api, ledger-worker
backend/common/src/main/java/com/iamcesarcuellar/ledger/common/telemetry/MoneyOperations.java: /rail/v1/transfers, /rail/v1/status-reports
backend/domain/payments/src/main/java/com/iamcesarcuellar/ledger/payments/web/RailEndpoints.java: pacs.008, pacs.002
-->

```mermaid
sequenceDiagram
  participant rail as The rail, simulated
  participant api as ledger-api
  participant kafka as Kafka
  participant worker as ledger-worker
  rail->>api: /rail/v1/transfers<br/>pacs.008: a payment
  Note over api: one transaction:<br/>the payment, accepted
  api-->>rail: pacs.002: accepted
  rail->>api: /rail/v1/status-reports<br/>pacs.002: it settled
  Note over api: one transaction:<br/>the entry, the payment<br/>completed, and their events
  api->>kafka: the events, sent again<br/>until Kafka confirms them
  kafka->>worker: each event,<br/>at least once
  Note over worker: one transaction:<br/>the event is marked, and<br/>has its effect, once
```

## What it guarantees, and how each thing is checked

| What | What enforces it | What checks it |
| --- | --- | --- |
| An entry balances, and never changes | the database | `make test-guarantees` tries to break each [rule](docs/guarantees.md) |
| A wallet never goes below zero | the database | `make test-concurrency` sends many operations at once |
| A request sent again within a day moves its money once | the API, by the request's idempotency key | `make test-properties` generates the cases |
| A change to a sealed entry is detected | a hash chain | `make seals-verify`, with [its limits](docs/adr/0109-what-the-verification-detects.md) |
| An event has one effect in each consumer | the consumer's inbox | `make test-stack` kills Kafka, the API and the workers under load |
| The API and the events make no undeclared breaking change | the CI | `make test-contracts` compares them with main's |
| Each [security control](docs/security/controls.md) is there | the product | a test that fails without it, most of them in `make test-security` |

The tests show what happened in their runs, not that nothing else can happen
([what each can claim](docs/testing.md#what-each-set-can-claim)).

<!-- coverage:start -->
Of the code that moves money, the tests run 93.0 % of the lines and 75.7 % of the branches
([module by module](docs/testing.md#coverage)).
<!-- coverage:end -->

## How it is operated

- **On Kubernetes.** `make cluster-up` creates a cluster on this machine with Terraform, and installs the Helm chart
  ([the local cluster](docs/operations/cluster.md)).
- **A new version** takes over with one command, on a cluster in the blue-green form, and rolls back by itself when an indicator fails
  ([changes of version](docs/operations/versions.md)).
- **Monitored** with five [service-level objectives](docs/operations/objectives.md), six dashboards and sixteen
  [alerts](docs/operations/alerts.md), each alert with its runbook ([observability](docs/operations/observability.md)).
- **In the cloud**, only [designed](docs/operations/cloud.md) and [costed](docs/operations/cloud-cost.md).

## What was measured

<!-- given: 100 requests; 400 requests; 600 a -->

On [one laptop](docs/performance/README.md#the-machine), on <!-- figure: load/machine taken day -->2026-12-08<!-- end -->. Another machine would give other figures.

| What was done | What happened |
| --- | --- |
| Five minutes at 100 requests a second | Half of the transfers took at most <!-- figure: load/sustained operations.transfer.p50 -->6.8<!-- end --> ms, and 99 out of every hundred at most <!-- figure: load/sustained operations.transfer.p99 -->14.9<!-- end --> ms; <!-- figure: load/sustained requests.failed -->0<!-- end --> of <!-- figure: load/sustained requests.count -->30,005<!-- end --> requests [failed](docs/performance/README.md#the-scenarios) |
| A minute at 400 requests a second | 99 out of every hundred transfers took at most <!-- figure: load/steps-400 operations.transfer.p99 -->63<!-- end --> ms, and all five objectives were met. At 600 a second, [one was missed](docs/performance/README.md#what-gave-way-first) |
| The database, killed | No operation was answered for <!-- figure: chaos/database clients.gap.seconds -->3.6<!-- end --> s, and [all that the API had answered were in the ledger](docs/operations/chaos.md#database) |
| The only worker, killed | Its events waited <!-- figure: chaos/consumer events.worstAppliedSeconds -->16.8<!-- end --> s at most, and [each was applied once](docs/operations/chaos.md#consumer) |

`make load` and `make chaos` measure it again.

## Find your way

| To | Read |
| --- | --- |
| evaluate it | [what it does](docs/product.md), [its architecture](docs/architecture.md), [how it is tested](docs/testing.md) |
| use its API | [the guide](docs/api/README.md), [the events](docs/events/README.md), [the webhooks](docs/events/webhooks.md) |
| operate it | [the local cluster](docs/operations/cluster.md), [the alerts](docs/operations/alerts.md) |
| understand a decision | [the decisions](docs/adr/README.md) |

The whole map is in [the documents' index](docs/README.md). The code is in [backend](backend) (Java), [web](web) (the panel) and
[deploy](deploy) (the Helm chart, the Terraform, the observability, and the load and chaos tests).

## License and security

[MIT](LICENSE); what comes from third parties is in [NOTICE](NOTICE). Report a vulnerability privately, as [SECURITY.md](SECURITY.md)
says.
