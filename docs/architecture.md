# Architecture

[Español](es/architecture.md)

What the product is made of, a diagram for each question, for whoever wants to find their way in the code. Those that
can come from the code do: `make diagrams` writes them, and `make lint` fails when one is not what the code gives. Of
the others, it checks the names that they use ([ADR 273](adr/0273-diagrams-as-text-generated-where-they-can-be.md)).

| The question | Where its answer comes from |
| --- | --- |
| [What surrounds it?](#what-surrounds-it) | drawn by hand |
| [What is deployed?](#what-is-deployed) | `compose.yaml` and the panel's web server |
| [Which module uses which?](#which-module-uses-which) | the modules' `pom.xml` |
| [Where does each event go?](#where-does-each-event-go) | the catalogue of events, and the code that writes and reads them |
| [What states does a payment go through?](#what-states-does-a-payment-go-through) And a payout? | the rules of the database |
| [What path does a payment follow?](../README.md#how-money-moves) | drawn by hand, on the front page |
| [How does a version change?](operations/versions.md#in-a-diagram) | drawn by hand |
| [How is its cloud environment designed?](operations/cloud.md#in-a-diagram) | drawn by hand |

## What surrounds it

People reach it through the panel, and systems through the API. The rail and the bank, which move the money outside, are
[simulators](simulators.md) of this repository.

<!-- names:
compose.yaml: payments-ledger
-->

```mermaid
flowchart LR
  person(["A person of an organization"]) -->|"the panel"| product["payments-ledger"]
  systems(["The organization's own systems"]) -->|"the API, with a token"| product
  product -->|"webhooks, signed"| systems
  rail["An instant rail, simulated"] <-->|"payments, returns and refunds"| product
  bank["A bank, simulated"] <-->|"payouts and their answers"| product
  rail -->|"each day's settlement file"| product
```

## What is deployed

Four programs, a database and a broker of events. The money lives in PostgreSQL, and Kafka only carries what PostgreSQL already
holds.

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

On a cluster the four programs come from [the chart](operations/chart.md), the simulator only when asked, and PostgreSQL
and Kafka are the environment's. Why
one repository with three services: [ADR 1](adr/0001-one-repository-three-services.md). Why the API does not wait for Kafka:
[ADR 75](adr/0075-the-api-does-not-depend-on-kafka.md).

## Which module uses which

An arrow goes from a module to one that it uses. An arrow that others already imply is not drawn: every module, for one, uses
`common`.

<!-- diagram: modules -->

```mermaid
flowchart TB
  subgraph services ["backend/services"]
    ledger-api
    ledger-worker
    rail-simulator
  end
  subgraph domain ["backend/domain"]
    identity
    accounts
    ledger
    payments
    payouts
    pricing
    reconciliation
    webhooks
  end
  identity --> common
  accounts --> identity
  ledger --> accounts
  payments --> ledger
  payments --> pricing
  payouts --> payments
  pricing --> accounts
  reconciliation --> payments
  webhooks --> identity
  ledger-api --> payouts
  ledger-api --> reconciliation
  ledger-api --> webhooks
  ledger-worker --> payouts
  ledger-worker --> reconciliation
  ledger-worker --> webhooks
  rail-simulator --> common
```

<!-- /diagram -->

What an arrow between two modules of the domain allows is narrow: one uses the other through that module's own package
and its events' bodies, never its inside, and its SQL names its own schema only.
[A test](../backend/tests/src/test/java/com/iamcesarcuellar/ledger/tests/contracts/ArchitectureTest.java) fails when one does more, but
for the exceptions that it lists ([ADR 2](adr/0002-module-boundaries.md)). The services, which put the modules together, do reach inside
them.

## Where does each event go

A module writes its events into the outbox, in the transaction of what each announces; the relay of `ledger-api` sends them to their
topic; and each consumer applies them once ([the catalogue of events](events/README.md)). A topic with no arrow out of it
is for other systems, or for the record: none of the product's consumers reads it.

<!-- diagram: topics -->

```mermaid
flowchart LR
  subgraph writers ["The module that writes the event"]
    ledger
    payments
    payouts
    reconciliation
  end
  subgraph kafka ["The topic of Kafka"]
    MOVEMENTS[["ledger.movements.v1<br/>6 partitions"]]
    HOLDS[["ledger.holds.v1<br/>6 partitions"]]
    PAYMENTS[["ledger.payments.v1<br/>6 partitions"]]
    PAYOUTS[["ledger.payouts.v1<br/>6 partitions"]]
    RECONCILIATION[["ledger.reconciliation.v1<br/>6 partitions"]]
    SEALS[["ledger.seals.v1<br/>3 partitions"]]
  end
  subgraph readers ["The consumer, in ledger-worker"]
    movements-projection
    webhooks
    reconciliation-movements
  end
  ledger --> MOVEMENTS
  ledger --> SEALS
  ledger --> HOLDS
  payments --> PAYMENTS
  payouts --> PAYOUTS
  reconciliation --> RECONCILIATION
  MOVEMENTS --> movements-projection
  PAYMENTS --> webhooks
  PAYOUTS --> webhooks
  RECONCILIATION --> webhooks
  MOVEMENTS --> reconciliation-movements
```

<!-- /diagram -->

## What states does a payment go through

A payment that comes in through the rail goes through these, and the database allows no other step. On each arrow between two
states is the event that announces the step.

<!-- diagram: payment-states -->

```mermaid
stateDiagram-v2
  [*] --> received
  received --> accepted: payment.accepted
  received --> rejected: payment.rejected
  accepted --> completed: payment.completed
  accepted --> unapplied: payment.unapplied
  accepted --> failed: payment.failed
  completed --> returned: payment.returned
  unapplied --> returned: payment.returned
  rejected --> [*]
  failed --> [*]
  returned --> [*]
```

<!-- /diagram -->

It is accepted before its money is there, and credited when the rail settles
([ADR 35](adr/0035-accept-then-credit-on-settlement.md)). `unapplied` is money that settled when its wallet was already closed, and
waits to be returned ([ADR 37](adr/0037-unapplied-payments.md)).

And a payout, which goes out to the bank in a batch:

<!-- diagram: payout-states -->

```mermaid
stateDiagram-v2
  [*] --> requested: payout.requested
  requested --> cancelled: payout.cancelled
  requested --> batched: payout.batched
  batched --> sent: payout.sent
  sent --> paid: payout.paid
  sent --> rejected: payout.rejected
  paid --> returned: payout.returned
  cancelled --> [*]
  rejected --> [*]
  returned --> [*]
```

<!-- /diagram -->

Its money leaves the wallet when it is requested; a cancellation, a rejection or a return gives it back to the wallet, or
to account 2700 when the wallet is closed ([ADR 59](adr/0059-payout-leaves-the-wallet-when-requested.md),
[ADR 60](adr/0060-one-entry-per-payout-step.md)).
