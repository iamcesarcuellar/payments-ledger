# Events

[Español](../es/events/README.md)

Every fact of the ledger leaves it as an event: each line of a journal entry, each change of a hold, each step of a
payment, a return, a refund or a payout, each fact of the reconciliation against the rail, and each seal. This page is
their catalogue (ADR 71), for whoever consumes them or adds one: the envelope they share, their topics, keys and
order, every type with its body, and how a type changes version. The JSON Schema of every type is in
[schemas](schemas/); [webhooks](webhooks.md) describes how the events of payments, returns, refunds, payouts and
reconciliation reach other systems over HTTP.

## What an event is

An event is written into an outbox, a table of the ledger's database, in the same transaction as the fact it tells
(ADR 70). No fact commits without its event, and no event exists without its fact. A relay inside the API polls the
outbox and publishes each event to Apache Kafka in KRaft mode (version 4.4.0, a single node, on the local stack), and
consumers in the worker read it from there. The relay runs on threads of its own: the API keeps answering while Kafka is away,
and the events wait in the outbox until it is back.

Delivery is at least once, at both steps: from the outbox to Kafka, and from Kafka to each consumer. A relay that stops
after publishing an event and before marking it published sends it again; a consumer that stops after applying an event
and before committing its offset reads it again. Consumers are idempotent: each one keeps an inbox of the events it has
applied, written in the same transaction as the effect, so a copy finds its mark and changes nothing. Each event
therefore has one effect in each consumer. "Exactly once" is not a delivery guarantee here: copies do arrive, and the
inboxes absorb them.

![An event that arrives twice has one effect. The first time, one transaction writes event 7 in the consumer's inbox and adds its movement of 100,000. When event 7 arrives again, the inbox already has it, and nothing happens.](../drawings/one-effect.svg)

## The envelope

| Field | Type | Meaning |
| --- | --- | --- |
| `id` | uuid | The event's identifier: a UUID version 7, which carries the instant the event was written. A copy of an event has the same `id`. |
| `type` | string | The event's type, such as `payment.completed` (see the [catalogue](#catalogue)). |
| `schemaVersion` | integer | The version of the type's schema that the event follows. |
| `occurredAt` | instant | When the event was written, in the transaction of its fact. |
| `organizationId` | uuid | The organization the fact belongs to. |
| `key` | uuid | The account whose order the event keeps (see [keys](#keys)). |
| `traceparent` | string or null | The W3C trace context of whoever produced the event, or null when nothing was being traced. The relay and the consumers continue that trace, so one trace follows an operation from its HTTP request through the database, the outbox and Kafka to each consumer's effect. |
| `data` | object | The body, which depends on the type and its version (see [bodies](#bodies)). |

An instant is an ISO 8601 string in UTC, such as `2026-11-24T15:04:05.120Z`; a uuid is a UUID in its lowercase text
form.

Bodies carry identifiers, statuses, reasons and amounts. Amounts are integers of the currency's minor unit (centavos
for COP, cents for USD), never decimals. No body carries a person's name, an identity document or a bank account
number, and descriptions are left out, because they may name people.

Each event travels as one Kafka record:

- **Key**: the envelope's `key`, as text.
- **Value**: the whole envelope, as JSON in UTF-8, exactly as it was written into the outbox.
- **Timestamp**: `occurredAt`.
- **Headers**: `event-id`, `event-type`, `event-schema-version` and `organization-id`, copies of the envelope's fields
  that let a consumer route or skip a record without reading its value; and `traceparent`, present when the event has a
  trace context, which continues it through the relay's publishing span.

## Topics

One topic per kind of fact:

| Topic | Events |
| --- | --- |
| `ledger.movements.v1` | `movement.recorded` |
| `ledger.holds.v1` | `hold.placed`, `hold.captured`, `hold.released`, `hold.expired` |
| `ledger.payments.v1` | Payments, their returns, and refunds |
| `ledger.payouts.v1` | Payouts |
| `ledger.reconciliation.v1` | Settlement files, differences and adjustments of the reconciliation against the rail |
| `ledger.seals.v1` | `seal.created`: the seals of each organization's ledger |

Every topic has a name that ends in its version, and 6 partitions (3 for `ledger.seals.v1`). None expires, by time or by
size (`retention.ms` and
`retention.bytes` are -1), because projections are rebuilt from the start of their topics (ADR 78). On the local stack
each topic has one replica (`min.insync.replicas` 1); `ledger.events.relay.replication-factor` and
`ledger.events.relay.min-insync-replicas` raise both where there are more brokers. The broker creates no topic on its
own: the relay declares them before it first publishes, and leaves a topic that exists as it is.

The relay's producer is idempotent, waits for every in-sync replica to acknowledge each event, and keeps at most five
requests in flight, so that a retry never reorders a partition.

## Keys

The key of an event is an account, so that the events of one account stay together and in order (a seal's is its
organization):

- `movement.recorded`: the account the line moves.
- Hold events: the held account.
- Events of payments, their returns and refunds: the ledger account of the payment's wallet.
- Payout events: the ledger account of the payout's wallet.
- Reconciliation events: the organization's rail clearing account (1100), for every file, difference and adjustment.
- `seal.created`: the organization itself: every seal of an organization lands in one partition, in the order of its
  numbers (ADR 108).

A payment rejected before any wallet was found, for instance because the payment key it names belongs to no wallet of
the organization, has no account: its event is keyed by the payment's own identifier.

Kafka's default partitioner sends every record of a key to the same partition of its topic.

## Order

Order is guaranteed per key (the account) within a topic. It is not guaranteed between topics or between accounts. For
the system accounts that entries do not lock, it is not guaranteed between simultaneous entries either.

In plain words: the events of one key leave in the order in which their transactions wrote them, whenever a lock puts
those transactions in order (ADR 74).

- Every entry and every hold on an account that may not go negative (every wallet, and any other account created with
  that rule) locks the account's balance. In each topic, that account's events follow the order in which those entries
  and holds were made.
- Every step of one payment, return, refund or payout locks that operation's row. Its events follow the order of its
  steps.
- Every transaction of an organization's reconciliation (a file kept, a reconciliation, a proposal and each decision)
  locks the organization's reconciliation row, so the reconciliation events of one organization follow the order of
  those transactions (ADR 98, 99). They have no order against the movements or the payments of the same operations,
  which are in other topics.

Where no lock orders the transactions, their events have no order either.

- Entries never lock the system accounts, such as the rail's clearing account (1100) or fee income (4100), and take
  only a key-share lock, which no entry waits for, on the organization's own accounts created without that rule. The
  movements of two
  entries recorded at the same time on such an account may leave in either order. The lines of one entry commit
  together and always keep their order.
- Two different payments, returns, refunds or payouts of the same wallet that happen at the same time lock different
  rows, so their events have no order between them.

The relay keeps the order of what was written. The events of one key are published by one relay at a time, oldest
first; an event is marked published only after Kafka has confirmed it and every event before it; whatever Kafka did not
confirm is sent again, in order, except an event Kafka refuses for good, which stops its lane until an operator clears
the stop (ADR 137). This holds with several relays at once and after a crash. A relay that dies between
publishing and marking publishes those events again, so a consumer may see an event a second time (a copy), after the
events that followed it. Consumers recognize a copy by its `id`.

## What was published from the start

When events began, the movements of every journal entry recorded until then were written into the outbox, in the order
of their entries and of their lines. `ledger.movements.v1` therefore holds every movement since the first entry, and the
movements projection is complete. Holds, payments, returns, refunds and payouts that happened before then were not
published: their events start then, and their earlier history is read through the API.

## Catalogue

Webhooks may subscribe to every type of `ledger.payments.v1`, `ledger.payouts.v1` and `ledger.reconciliation.v1`;
movements, holds and seals are not offered.

| Type | Version | Topic | Key | Written when |
| --- | --- | --- | --- | --- |
| `movement.recorded` | 1 | `ledger.movements.v1` | The line's account | A journal entry is recorded: one event per line, in the entry's transaction |
| `hold.placed` | 1 | `ledger.holds.v1` | The held account | A hold sets money aside |
| `hold.captured` | 1 | `ledger.holds.v1` | The held account | An entry captures a hold, whole or in part |
| `hold.released` | 1 | `ledger.holds.v1` | The held account | A hold is released |
| `hold.expired` | 1 | `ledger.holds.v1` | The held account | The worker's expiry job ends a hold at its expiry |
| `payment.accepted` | 1 | `ledger.payments.v1` | The wallet's account | The ledger accepts the rail's order; nothing is credited yet |
| `payment.rejected` | 1 | `ledger.payments.v1` | The wallet's account, or the payment | The ledger rejects the rail's order, with its reason |
| `payment.completed` | 1 | `ledger.payments.v1` | The wallet's account | The rail settled the payment: its entry credits the wallet and takes its charges |
| `payment.unapplied` | 1 | `ledger.payments.v1` | The wallet's account | The rail settled the payment, but the wallet no longer takes it: its entry credits account 2600 (incoming payments to return) |
| `payment.failed` | 1 | `ledger.payments.v1` | The wallet's account | The rail did not settle the payment; nothing moved |
| `payment.returned` | 1 | `ledger.payments.v1` | The wallet's account | The payment's whole return completed |
| `payment_return.requested` | 1 | `ledger.payments.v1` | The wallet's account | A whole return is asked for and sent to the rail |
| `payment_return.completed` | 1 | `ledger.payments.v1` | The wallet's account | The rail settled the return: the payer has the whole amount back and the charges are undone |
| `payment_return.rejected` | 1 | `ledger.payments.v1` | The wallet's account | The rail rejected the return: its hold is released and the charges stay |
| `refund.requested` | 1 | `ledger.payments.v1` | The wallet's account | A refund is asked for and sent to the rail; a hold sets its amount apart |
| `refund.completed` | 1 | `ledger.payments.v1` | The wallet's account | The rail settled the refund: its hold is captured |
| `refund.rejected` | 1 | `ledger.payments.v1` | The wallet's account | The rail rejected the refund: its hold is released |
| `payout.requested` | 1 | `ledger.payouts.v1` | The wallet's account | A payout is requested: its amount leaves the wallet for account 2300 (payouts in transit) |
| `payout.cancelled` | 1 | `ledger.payouts.v1` | The wallet's account | The payout is cancelled before any batch took it, and the money goes back |
| `payout.batched` | 1 | `ledger.payouts.v1` | The wallet's account | A batch takes the payout, at the cutoff or by hand |
| `payout.sent` | 1 | `ledger.payouts.v1` | The wallet's account | The file of its batch is sent to the bank |
| `payout.paid` | 1 | `ledger.payouts.v1` | The wallet's account | The bank paid it: the money moves from 2300 to the payout bank's account (1200) |
| `payout.rejected` | 1 | `ledger.payouts.v1` | The wallet's account | The bank rejected it, with its reason, and the money goes back |
| `payout.returned` | 1 | `ledger.payouts.v1` | The wallet's account | The bank returned it after paying it, with its reason, and the money comes back |
| `settlement_file.received` | 1 | `ledger.reconciliation.v1` | The rail clearing account | A settlement file is taken from the rail's mailbox and kept once, valid on its own |
| `settlement_file.rejected` | 1 | `ledger.reconciliation.v1` | The rail clearing account | A settlement file is kept rejected, with the reason, and never applied |
| `settlement_file.reconciled` | 1 | `ledger.reconciliation.v1` | The rail clearing account | A settlement file is reconciled, once, with its photo |
| `reconciliation_difference.opened` | 1 | `ledger.reconciliation.v1` | The rail clearing account | A difference opens between a file and the clearing account |
| `reconciliation_difference.closed` | 1 | `ledger.reconciliation.v1` | The rail clearing account | A difference closes: adjusted, late or reversed |
| `reconciliation_adjustment.proposed` | 1 | `ledger.reconciliation.v1` | The rail clearing account | A member proposes the adjusting entry of a difference |
| `reconciliation_adjustment.approved` | 1 | `ledger.reconciliation.v1` | The rail clearing account | Another member approves it, and its entry is recorded in the same transaction |
| `reconciliation_adjustment.rejected` | 1 | `ledger.reconciliation.v1` | The rail clearing account | Another member rejects it; the difference stays open |
| `reconciliation_adjustment.withdrawn` | 1 | `ledger.reconciliation.v1` | The rail clearing account | Whoever proposed it withdraws it; the difference stays open |
| `seal.created` | 1 | `ledger.seals.v1` | The organization | A seal of the organization's ledger is made, in the transaction that makes it; no webhook takes it |

## Bodies

Each body is its record as it is after the change the event tells, with every field present (null where it has no
value), in the order listed here; `payment.returned` leaves `netAmount`, `chargesAmount` and `availableAt` null. Every
identifier, instant and amount in the examples is made up; amounts are centavos
of COP.

### Movements

There is one `movement.recorded` for each line of every journal entry, written in the entry's transaction. A consumer
that has the `lineCount` lines of an entry has all of it.

| Field | Type | Meaning |
| --- | --- | --- |
| `entryId` | uuid | The journal entry; its identifier is time-ordered and carries `recordedAt`. |
| `lineNumber` | integer | The line's number in its entry, from 1. |
| `lineCount` | integer | How many lines the entry has: from 2 to 100. |
| `accountId` | uuid | The posting account the line moves: the event's key. |
| `side` | string | `debit` or `credit`. |
| `amount` | integer | A positive amount in minor units, up to 999,999,999,999,999. |
| `currency` | string | The account's currency, three letters: `COP` or `USD`. |
| `entryKind` | string | Why the entry exists: `manual`, `reversal`, `hold_capture`, `incoming_payment`, `payment_return`, `payout_request`, `payout_cancellation`, `payout_settlement`, `payout_rejection`, `payout_return` or `reconciliation_adjustment`. |
| `origin` | object or null | The operation the entry comes from, as its `type` and `id`: the captured hold (`hold`) for `hold_capture`; the payment (`incoming_payment`), the return (`payment_return`) or the payout (`payout`) for the kinds of those operations; the approved adjustment (`reconciliation_resolution`) for `reconciliation_adjustment`; null for `manual` and `reversal`. |
| `reverses` | uuid or null | The entry a reversal undoes; null for every other kind. |
| `recordedAt` | instant | When the entry was recorded. |

An adjustment's origin type keeps the name `reconciliation_resolution`, an earlier name of the adjustment, because sealed
entries carry it (ADR 140).

Line 2 of the eight lines of a payment's entry: the credit of a merchant's wallet with the whole payment, COP
150,000.00. Line 1 debits the rail's clearing account (1100) with the same amount; lines 3 to 8 debit the wallet and
credit fee income (4100), VAT payable (2400) and withholdings payable (2500) with the payment's charges.

```json
{
  "id": "01a20e15-e300-7a3d-8f92-6c1b40e5d7a8",
  "type": "movement.recorded",
  "schemaVersion": 1,
  "occurredAt": "2026-11-24T15:04:05.120Z",
  "organizationId": "019f3c1e-7a42-7d10-8b6e-2c5d9f0a41e7",
  "key": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
  "traceparent": "00-5f3a9c0e7b214d8e9a6c3f1e0b7d2a48-3c9e1f7a0b2d4e65-01",
  "data": {
    "entryId": "01a20e15-e2fe-7c55-9b0a-d73e4f6182ac",
    "lineNumber": 2,
    "lineCount": 8,
    "accountId": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
    "side": "credit",
    "amount": 15000000,
    "currency": "COP",
    "entryKind": "incoming_payment",
    "origin": {
      "type": "incoming_payment",
      "id": "01a20e15-e0c2-7b19-8e3d-5a0c7f21d964"
    },
    "reverses": null,
    "recordedAt": "2026-11-24T15:04:05.118Z"
  }
}
```

### Holds

`hold.placed`, `hold.captured`, `hold.released` and `hold.expired` share one body: the hold as it is after the change.
A hold sets money aside in an account that may not go negative: the account's available balance goes down, its balance
does not. It ends once, captured by an entry, released, or expired at its date: `active` → `captured`, `released` or
`expired`.

| Field | Type | Meaning |
| --- | --- | --- |
| `holdId` | uuid | The hold. |
| `accountId` | uuid | The held account: the event's key. |
| `status` | string | `active`, `captured`, `released` or `expired`. |
| `amount` | integer | What the hold set aside, in minor units (at least 1). |
| `currency` | string | The account's currency. |
| `createdAt` | instant | When the hold was placed. |
| `expiresAt` | instant | When the hold expires if it is still active. |
| `origin` | object or null | The operation that placed it: a payment's release schedule (`incoming_payment`), a return (`payment_return`) or a refund (`payment_refund`); null for a hold placed by hand. |
| `capturedAmount` | integer | What a capture took out of the account; zero otherwise. |
| `releasedAmount` | integer | What became available again: the part a capture did not take, or the whole amount of a hold released or expired; zero while active. |
| `captureEntryId` | uuid or null | The entry of the capture; null unless the hold was captured. |
| `resolvedAt` | instant or null | When the hold was captured, released or expired; null while active. |

The hold of the refund shown [below](#refunds), captured whole when the rail settled the refund:

```json
{
  "id": "01a2183a-bb8f-7b6e-9d13-c58a0e2f74b6",
  "type": "hold.captured",
  "schemaVersion": 1,
  "occurredAt": "2026-11-26T14:20:32.015Z",
  "organizationId": "019f3c1e-7a42-7d10-8b6e-2c5d9f0a41e7",
  "key": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
  "traceparent": "00-c3f08a6e1d5b47290e8c3a1f6b9d4e72-4a8d2c6e0f1b9735-01",
  "data": {
    "holdId": "01a2183a-b92a-7f63-8a07-3e9c5d1f24b8",
    "accountId": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
    "status": "captured",
    "amount": 4000000,
    "currency": "COP",
    "createdAt": "2026-11-26T14:20:31.402Z",
    "expiresAt": "2026-12-26T14:20:31.402Z",
    "origin": {
      "type": "payment_refund",
      "id": "01a2183a-b92a-7c18-9f4e-7a2d61b0c3e5"
    },
    "capturedAmount": 4000000,
    "releasedAmount": 0,
    "captureEntryId": "01a2183a-bb8d-7a41-b2e6-90d4c7f35a1e",
    "resolvedAt": "2026-11-26T14:20:32.013Z"
  }
}
```

### Payments

The six payment events share one body: an incoming payment of the simulated instant-payment rail, as it is after the
change; `payment.returned` leaves `netAmount`, `chargesAmount` and `availableAt` null. `accepted` → `completed`, `unapplied` or `failed`; `completed` or `unapplied` → `returned`. A rejection is
decided at once, and `rejected` is final.

| Field | Type | Meaning |
| --- | --- | --- |
| `paymentId` | uuid | The payment. |
| `walletId` | uuid or null | The wallet the payment is for; null when it was rejected before any wallet was found. |
| `accountId` | uuid or null | The ledger account of that wallet: the event's key. Null with `walletId`. |
| `status` | string | `accepted`, `rejected`, `completed`, `unapplied`, `failed` or `returned`. |
| `reason` | string or null | The ISO 20022 external status reason code of a rejection or a failure (below), or null. |
| `amount` | integer or null | The order's amount in minor units, as the rail sent it; a rejected order may carry one out of range. |
| `currency` | string | The order's currency, as the rail sent it. |
| `railTransactionId` | string | The rail's identifier of the transfer, unique in the organization. |
| `entryId` | uuid or null | The entry that credited the payment, to its wallet or to account 2600; null until then. |
| `netAmount` | integer or null | What the wallet kept after the charges. |
| `chargesAmount` | integer or null | What the payment was charged: the fee, the VAT on the fee and the withholdings. |
| `availableAt` | instant or null | When the net is available in the wallet. |
| `releaseHoldId` | uuid or null | The hold that keeps the net apart until `availableAt`; null when nothing is set apart. |
| `returnId` | uuid or null | The return that gave the payment back; null unless it was returned. |

The reason codes, with the meaning they have in this product:

| Code | Meaning |
| --- | --- |
| `AC03` | The payment key is not an active key of a wallet of the organization, or the order names an account other than that wallet's |
| `AC04` | The wallet is closed |
| `AM02` | The amount could not be read, is not positive, or is over the limit |
| `AM03` | The currency is not COP |
| `AM05` | An identifier already used, with other content |
| `AB05` | The ledger did not answer the rail in time |
| `AB06` | The rail did not finish the transfer in time |
| `MS03` | Any other reason |

The payment of the movement above, completed: of its COP 150,000.00 the merchant keeps COP 143,287.50, after COP
6,712.50 of charges (the fee, the VAT on the fee and a withholding), and the release schedule keeps the net apart for a
day.

```json
{
  "id": "01a20e15-e300-7e07-b6d4-0f8a3c92e15b",
  "type": "payment.completed",
  "schemaVersion": 1,
  "occurredAt": "2026-11-24T15:04:05.120Z",
  "organizationId": "019f3c1e-7a42-7d10-8b6e-2c5d9f0a41e7",
  "key": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
  "traceparent": "00-5f3a9c0e7b214d8e9a6c3f1e0b7d2a48-3c9e1f7a0b2d4e65-01",
  "data": {
    "paymentId": "01a20e15-e0c2-7b19-8e3d-5a0c7f21d964",
    "walletId": "01a0b52d-4c19-7e83-9a27-61f4d08c3b95",
    "accountId": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
    "status": "completed",
    "reason": null,
    "amount": 15000000,
    "currency": "COP",
    "railTransactionId": "TX20261124150404546731",
    "entryId": "01a20e15-e2fe-7c55-9b0a-d73e4f6182ac",
    "netAmount": 14328750,
    "chargesAmount": 671250,
    "availableAt": "2026-11-25T15:04:05.118Z",
    "releaseHoldId": "01a20e15-e2fe-7d8a-a4c1-29b05e7f3d60",
    "returnId": null
  }
}
```

A payment whose key belongs to no wallet of the organization, rejected with `AC03`. It has no wallet, so its event is
keyed by the payment itself:

```json
{
  "id": "01a21906-35b5-7e9b-9c34-0b7a6f8d21e5",
  "type": "payment.rejected",
  "schemaVersion": 1,
  "occurredAt": "2026-11-26T18:02:47.093Z",
  "organizationId": "019f3c1e-7a42-7d10-8b6e-2c5d9f0a41e7",
  "key": "01a21906-35b4-7c03-8a6f-e9d2b51c4f70",
  "traceparent": "00-a81c4e7f02d94b6e8f3a5c1d7e09b264-7e2b9d4c1a0f3856-01",
  "data": {
    "paymentId": "01a21906-35b4-7c03-8a6f-e9d2b51c4f70",
    "walletId": null,
    "accountId": null,
    "status": "rejected",
    "reason": "AC03",
    "amount": 2500000,
    "currency": "COP",
    "railTransactionId": "TX20261126180246981204",
    "entryId": null,
    "netAmount": null,
    "chargesAmount": null,
    "availableAt": null,
    "releaseHoldId": null,
    "returnId": null
  }
}
```

### Returns

`payment_return.requested`, `payment_return.completed` and `payment_return.rejected` share one body: a return, which
gives a whole payment back to its payer through the rail and undoes its charges. `pending` → `completed` or `rejected`.
When a return completes, the payment's `payment.returned` is written with it.

| Field | Type | Meaning |
| --- | --- | --- |
| `returnId` | uuid | The return. |
| `paymentId` | uuid | The payment it gives back. |
| `walletId` | uuid or null | The payment's wallet. |
| `accountId` | uuid or null | The ledger account of that wallet: the event's key. |
| `status` | string | `pending`, `completed` or `rejected`. |
| `reason` | string | Why the payment goes back: `requested_by_holder`, `not_recognized`, `duplicate_payment`, `suspected_fraud`, `wallet_closed` or `other`. |
| `rejectionReason` | string or null | Why the rail rejected the return; null otherwise. |
| `amount` | integer | The payment's whole amount, in minor units. |
| `currency` | string | The payment's currency. |
| `chargesAmount` | integer | What the organization gives back of the charges (the fee, its VAT and the withholdings): the amount minus the wallet's net; zero when there were none. |
| `holdId` | uuid or null | The hold that sets the wallet's net apart until the rail answers; null when the net is zero or the payment was unapplied. |
| `entryId` | uuid or null | The entry that sends the money to the rail: the capture of the hold, or the entry from account 2600 for an unapplied payment; null while pending, when rejected, or when there was nothing to capture. |
| `chargesEntryId` | uuid or null | The entry that undoes the charges; null while pending, when rejected, or when there were none. |

A payment the payer made twice, returned. The rail settled the return; the wallet gave back its net of COP 57,315.00
through the capture of the return's hold, and an entry of its own undid the COP 2,685.00 of charges, so the rail's
clearing account gave back the whole COP 60,000.00:

```json
{
  "id": "01a218bf-2957-7d4a-9b28-6e0c5f13a8d9",
  "type": "payment_return.completed",
  "schemaVersion": 1,
  "occurredAt": "2026-11-26T16:45:10.871Z",
  "organizationId": "019f3c1e-7a42-7d10-8b6e-2c5d9f0a41e7",
  "key": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
  "traceparent": "00-2d7e91b4c6a03f58e1b9d04a7c62f3e9-91c4a7e3b05d2f68-01",
  "data": {
    "returnId": "01a218bf-26ea-7a0c-9e71-5b3d84f2c06d",
    "paymentId": "01a21430-c6f0-7e2b-8a95-1d7f03c6b48e",
    "walletId": "01a0b52d-4c19-7e83-9a27-61f4d08c3b95",
    "accountId": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
    "status": "completed",
    "reason": "duplicate_payment",
    "rejectionReason": null,
    "amount": 6000000,
    "currency": "COP",
    "chargesAmount": 268500,
    "holdId": "01a218bf-26ea-7c94-b38f-e20a6d1574c9",
    "entryId": "01a218bf-2955-7b3f-8d06-4c9e1a7f25e3",
    "chargesEntryId": "01a218bf-2956-7e81-a5c2-08f3b6d94e17"
  }
}
```

### Refunds

`refund.requested`, `refund.completed` and `refund.rejected` share one body: a refund, which gives part or all of a
completed payment back to its payer through the rail, from the wallet's available balance, and leaves the charges as
they were. `pending` → `completed` or `rejected`. A payment may have several refunds, never more than its amount in
all.

| Field | Type | Meaning |
| --- | --- | --- |
| `refundId` | uuid | The refund. |
| `paymentId` | uuid | The payment it refunds. |
| `walletId` | uuid | The payment's wallet, where the money comes from. |
| `accountId` | uuid | The ledger account of that wallet: the event's key. |
| `status` | string | `pending`, `completed` or `rejected`. |
| `reason` | string | Why the money goes back: `requested_by_payer`, `goods_returned`, `order_cancelled`, `overpayment` or `other`. |
| `rejectionReason` | string or null | Why the rail rejected the refund; null otherwise. |
| `amount` | integer | What is refunded, in minor units (at least 1). |
| `currency` | string | The payment's currency. |
| `holdId` | uuid | The hold that sets the amount apart in the wallet until the rail answers. |
| `entryId` | uuid or null | The capture of that hold into the rail's clearing account; null until the refund is completed. |

COP 40,000.00 of the payment above, refunded because goods came back:

```json
{
  "id": "01a2183a-bb8f-7d29-8c50-4f1e6a3b97d2",
  "type": "refund.completed",
  "schemaVersion": 1,
  "occurredAt": "2026-11-26T14:20:32.015Z",
  "organizationId": "019f3c1e-7a42-7d10-8b6e-2c5d9f0a41e7",
  "key": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
  "traceparent": "00-c3f08a6e1d5b47290e8c3a1f6b9d4e72-4a8d2c6e0f1b9735-01",
  "data": {
    "refundId": "01a2183a-b92a-7c18-9f4e-7a2d61b0c3e5",
    "paymentId": "01a20e15-e0c2-7b19-8e3d-5a0c7f21d964",
    "walletId": "01a0b52d-4c19-7e83-9a27-61f4d08c3b95",
    "accountId": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
    "status": "completed",
    "reason": "goods_returned",
    "rejectionReason": null,
    "amount": 4000000,
    "currency": "COP",
    "holdId": "01a2183a-b92a-7f63-8a07-3e9c5d1f24b8",
    "entryId": "01a2183a-bb8d-7a41-b2e6-90d4c7f35a1e"
  }
}
```

### Payouts

The seven payout events share one body: a payout from a wallet in COP to a bank account, through the batches of the
simulated bank. `requested` → `cancelled`, or `requested` → `batched` → `sent` → `paid` or `rejected`; `paid` →
`returned`.

| Field | Type | Meaning |
| --- | --- | --- |
| `payoutId` | uuid | The payout. |
| `walletId` | uuid | The wallet the money leaves. |
| `accountId` | uuid | The ledger account of that wallet: the event's key. |
| `destinationId` | uuid | The bank account the money goes to, by the destination's own identifier; never its account number. |
| `status` | string | `requested`, `cancelled`, `batched`, `sent`, `paid`, `rejected` or `returned`. |
| `amount` | integer | The payout's amount, in minor units (at least 1). |
| `currency` | string | The wallet's currency: `COP`. |
| `batchId` | uuid or null | The batch that carries the payout; null until it is batched. |
| `batchPosition` | integer or null | The payout's position in its batch's file; null until it is batched. |
| `reason` | string or null | The bank's reason for a rejection or a return (below); null otherwise. |
| `creditedTo` | string or null | Where a cancellation, a rejection or a return put the money: `wallet`, or `payouts_to_return` (account 2700, payouts to return to holders) when the wallet no longer took entries; null until then. |
| `entryId` | uuid or null | The entry of this step, when the step moves money (`requested`, `cancelled`, `paid`, `rejected`, `returned`); null for `batched` and `sent`. |

The bank's reasons are ISO 20022 external codes: `AC01` (incorrect account number), `AC04` (closed account), `AC06`
(blocked account), `AM04` (insufficient funds), `RC01` (incorrect bank identifier) and `MS03` (reason not specified).

A payout of COP 500,000.00 that the bank rejected the next day because the account number was wrong; the money went
back to the wallet:

```json
{
  "id": "01a21d33-049c-7a5d-b0e3-71c8f29d46a5",
  "type": "payout.rejected",
  "schemaVersion": 1,
  "occurredAt": "2026-11-27T13:30:12.508Z",
  "organizationId": "019f3c1e-7a42-7d10-8b6e-2c5d9f0a41e7",
  "key": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
  "traceparent": "00-6b1e9f3a7c0d48e2b5a9c7d3e1f04a86-0d5f8b2a6c9e1437-01",
  "data": {
    "payoutId": "01a217fc-abbb-7f15-8e4c-2a6d09b73c51",
    "walletId": "01a0b52d-4c19-7e83-9a27-61f4d08c3b95",
    "accountId": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
    "destinationId": "01a1c8e2-5b07-7a14-8c33-9e0f2d6b4a18",
    "status": "rejected",
    "amount": 50000000,
    "currency": "COP",
    "batchId": "01a21971-8604-7c2e-9f57-d1a03e6b8c49",
    "batchPosition": 3,
    "reason": "AC01",
    "creditedTo": "wallet",
    "entryId": "01a21d33-049a-7b72-8e19-5f4c0d2a6e83"
  }
}
```

### Reconciliation

Nine bodies, one per type, all keyed by the organization's rail clearing account (1100); [reconciliation](../reconciliation.md)
describes the files, the rules and the types. Amounts with a sign are what the settlement file says minus what the ledger
says of one operation, as an effect on the organization's position at the rail: positive when the rail says there is more.
No body carries a note: notes may name people.

| Type | Fields |
| --- | --- |
| `settlement_file.received` | `fileId`, `sequence`, `settlementDate`, `periodFrom`, `periodTo`, `openingBalance`, `closingBalance`, `lineCount`, `creditSum`, `debitSum`, `currency`, `status` (`validated` or `waiting_previous`), `sha256` |
| `settlement_file.rejected` | `fileId`, `sequence` and `settlementDate` (null when unreadable), `reason`, `sha256` |
| `settlement_file.reconciled` | `fileId`, `sequence`, `settlementDate`, `matchedLines`, `differencesOpened` (by type), `ledgerBalance`, `closingBalance`, `inTransit`, `openAmount`, `unexplained` (zero unless the product has a defect, ADR 96), `currency` |
| `reconciliation_difference.opened` | `differenceId`, `fileId`, `type` (`missing_in_ledger`, `missing_in_rail`, `amount_mismatch`, `duplicate`, `late`), `amount` (signed), `currency`, `reference` (the rail's reference, or null), `cause` (for `late`: `rail`, `ledger` or `reversal`), `undoesDifferenceId` |
| `reconciliation_difference.closed` | `differenceId`, `fileId`, `type`, `amount`, `currency`, `closedHow` (`adjusted`, `late` or `reversed`), `lateByMs`, `adjustmentId` and `entryId` (when adjusted), `cancelledAdjustmentId` (a pending proposal it cancelled) |
| `reconciliation_adjustment.proposed` | `adjustmentId`, `differenceId`, `amount`, `effect` (signed), `currency`, `debitAccountId`, `creditAccountId`, `proposedBy` |
| `reconciliation_adjustment.approved` | `adjustmentId`, `differenceId`, `entryId`, `amount`, `effect` (signed), `currency`, `debitAccountId`, `creditAccountId`, `proposedBy`, `approvedBy` |
| `reconciliation_adjustment.rejected` | `adjustmentId`, `differenceId`, `proposedBy`, `rejectedBy` |
| `reconciliation_adjustment.withdrawn` | `adjustmentId`, `differenceId`, `proposedBy` |

Before version 1 of these bodies was frozen, the adjustment's fields were called `resolutionId` and
`cancelledResolutionId`; events of a local stack written then keep those names, and the readers of this repository take
both (ADR 140).

A late line that arrived in the next file and closed, on its own and with no entry, the difference it had opened as missing
in the rail:

```json
{
  "id": "01a21ed2-3b71-7c0e-9a14-5d2f8e6b0c37",
  "type": "reconciliation_difference.closed",
  "schemaVersion": 1,
  "occurredAt": "2026-11-27T21:15:42.318Z",
  "organizationId": "019f3c1e-7a42-7d10-8b6e-2c5d9f0a41e7",
  "key": "01a0b52d-3f20-7d41-8e05-9c1a6b2d4e70",
  "traceparent": null,
  "data": {
    "differenceId": "01a21ed1-d405-7b6e-8f31-2a9c0e5d7b14",
    "fileId": "01a21ed1-c9e2-7a03-b5d8-6e1f4a2c9b30",
    "type": "missing_in_rail",
    "amount": -1550000,
    "currency": "COP",
    "closedHow": "late",
    "lateByMs": 86400000,
    "adjustmentId": null,
    "entryId": null,
    "cancelledAdjustmentId": null
  }
}
```

Adjusting entries need no event of their own: their lines leave as `movement.recorded`, of kind
`reconciliation_adjustment`, like every entry's.

### Seals

One body, keyed by the organization. Each seal of an organization's ledger leaves as one event, written in the transaction
that makes the seal, into a topic that never expires: so the last fingerprint of every chain is kept outside the database
too, and whoever reads the topic holds a copy to compare with (ADR 108). Nothing consumes it in the stack; no webhook takes
it. The fingerprints are lowercase hexadecimal SHA-256; the canonical form they are computed over is described in ADR 107.

| Field | Type | Meaning |
| --- | --- | --- |
| `number` | integer | The seal's number in the organization, consecutive from 1. |
| `previousNumber` | integer or null | The seal before it; null for the first. |
| `formatVersion` | integer | The version of the canonical form: 1. |
| `sealedAt` | instant | When it was made. |
| `sealedBy`, `sealedByKind` | uuid, string | Who asked for it: `system` (the worker's job, the nil UUID), a `person` or an API `token`. |
| `entryCount`, `lineCount` | integer | How many entries and lines it covers (at most 5000 entries). |
| `firstEntryId`, `lastEntryId` | uuid | Its first and last entry, by identifier. |
| `totals` | array | Per currency, the `debits` and `credits` its entries move: always equal. |
| `entriesSha256` | string | The SHA-256 of the digests of its entries, in identifier order. |
| `previousSha256` | string or null | The chained fingerprint of the seal before it; null for the first. |
| `sha256` | string | Its own chained fingerprint. |

## Versions and compatibility

Each type and version has one JSON Schema (draft 2020-12) in [schemas](schemas/), named `<type>.v<version>.json`, such
as [payment.completed.v1.json](schemas/payment.completed.v1.json). Each one is the
[envelope](schemas/envelope.v1.json) with its `type` and `schemaVersion` fixed and its body taken from
[bodies.v1.json](schemas/bodies.v1.json), where the bodies of version 1 live: six families of facts of the ledger, nine bodies of reconciliation and the seal.

- Adding an optional field is a compatible change: the type keeps its version, and its schema gains the field.
- Removing or renaming a field, changing its type or its meaning, or making a field required needs a new version of the
  type, such as `payment.completed` version 2 with its schema `payment.completed.v2.json`, or a line in
  [declared-changes.txt](declared-changes.txt) that names the change and says why (ADR 142). A published version's
  schema stays in [schemas](schemas/): the contract check fails when one is removed without a declaration in
  [declared-changes.txt](declared-changes.txt).
- A change of the key or of what order means needs a topic of a new version, such as `ledger.payments.v2` (ADR 71, 80).

Consumers ignore fields they do not know, and the schemas accept them. The lists of values given on this page (an
entry's kinds, an origin's types, the reasons) are today's; the schemas do not close them. The movements projection
refuses a version of `movement.recorded` it does not know: the event goes through the retry topics to the failed topic,
and waits there until code that knows the version reprocesses it.

## Consumers

| Consumer | Group | Reads | What it does |
| --- | --- | --- | --- |
| `movements-projection` | `ledger.movements-projection` | `ledger.movements.v1` | Keeps the movements of every account; it is rebuilt from the start of its topic |
| `webhooks` | `ledger.webhooks` | `ledger.payments.v1`, `ledger.payouts.v1`, `ledger.reconciliation.v1` | Creates the deliveries of each event for the destinations subscribed to its type ([webhooks](webhooks.md)) |
| `reconciliation-movements` | `ledger.reconciliation-movements` | `ledger.movements.v1` | Keeps, once, each line of every organization's rail clearing account with the rail's reference of its operation: the ledger's side of reconciliation (ADR 91) |

All three run in the worker. Each one marks every event in its inbox in the same transaction as the effect, and commits its
offsets by hand once that transaction has committed (ADR 76). An event of a type it does not take is skipped.

During a change of version on the local cluster's blue-green form, the workers of both versions run at once in the same
groups and share the partitions, and both versions' APIs publish through the same outbox
([ADR 230](../adr/0230-the-new-worker-consumes-from-birth.md)). The inbox is the same table for both, so an event has
one effect whichever worker takes it, also when a rebalance hands its partition to the other version after one took it
and before it committed. A worker stopped with its notice commits what it applied and sends Kafka its leave
([ADR 267](../adr/0267-a-stopping-service-ends-what-it-began.md)); one killed outright, or stopped while Kafka is away,
may leave events that the worker taking its partition receives again and finds applied already. The rehearsal of the
changes of version counts, by worker and version, the events each applied and the ones it found applied already, and
fails when one was applied twice ([testing](../testing.md#the-changes-of-version)).

**The movements projection** holds what follows from the set of events it received, not from their order (ADR 79): a
movement is kept under its entry and line, and balances are added up when they are read. A copy, a late event or one
out of order leaves it as if every event had arrived once, in order. `make projection-rebuild` deletes it and reads
`ledger.movements.v1` again from the start; it reads as rebuilding until it reaches the end the topic had when the
rebuild began. `make projection-fingerprint` prints a SHA-256 over its movements, to compare before and after
(`BEFORE=<instant>` limits it to the entries recorded before that instant).

**Retries** (ADR 77). An event a consumer cannot apply goes to its first retry topic and is tried again after a wait;
if it fails again, it moves on to the next:

| Topic | Wait |
| --- | --- |
| `ledger.<consumer>.retry.1` | 5 seconds |
| `ledger.<consumer>.retry.2` | 20 seconds |
| `ledger.<consumer>.retry.3` | 1 minute |

After the last, it goes to the consumer's failed topic, `ledger.<consumer>.failed`, which is kept for good; retry
topics keep their records for a week. An event that goes through them loses its place: events of its key that came
after it may be applied first. `make reprocess-failed CONSUMER=movements-projection` (or `CONSUMER=webhooks`, or
`CONSUMER=reconciliation-movements`) applies
once, through the consumer's inbox, every record of its failed topic not reprocessed yet; what fails again goes back to
the failed topic with its new reason.

On the local stack, `make drill-on CONSUMER=<consumer>` makes a consumer refuse events on purpose, to watch them go
through these topics, and `make drill-off CONSUMER=<consumer>` stops it. `make events` shows the consumers, the
projection's state and the drills (ADR 83).
