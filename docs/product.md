# What the product does

[Español](es/product.md)

Everything that runs today, area by area, for whoever wants to know what the product does; each area names the
document or the decision that says more. The rail, the bank and the data are [simulated](simulators.md); what the product does not do is in its [roadmap](roadmap.md).

- [Organizations, accounts and wallets](#organizations-accounts-and-wallets)
- [Entries, balances and holds](#entries-balances-and-holds)
- [Payments that come in](#payments-that-come-in)
- [Fees and taxes](#fees-and-taxes)
- [Payouts to bank accounts](#payouts-to-bank-accounts)
- [The daily reconciliation](#the-daily-reconciliation)
- [Events](#events) and [webhooks](#webhooks)
- [The API and its tokens](#the-api-and-its-tokens)
- [Reports](#reports)
- [The sealed past](#the-sealed-past)
- [The rules the product checks on itself](#the-rules-the-product-checks-on-itself)
- [The panel](panel.md), screen by screen

## Organizations, accounts and wallets

People sign in, and belong to organizations with a role in each; they join one by invitation. Every organization has its chart
of accounts, in COP and USD: a starter chart of the product's own, not Colombia's PUC nor any official catalogue. The wallets of
customers and merchants are accounts of the ledger; a holder's identity document is optional
([ADR 14](adr/0014-chart-of-accounts-model.md), [ADR 15](adr/0015-wallets-are-ledger-accounts.md),
[ADR 40](adr/0040-payment-keys-and-holder-documents.md)).

## Entries, balances and holds

Every movement of money is a journal entry whose debits equal its credits, in each currency. An entry is never changed nor
deleted: what was wrong is undone by its reversal, another entry linked to it
([ADR 21](adr/0021-journal-entry-model.md)). Entries can also be recorded by hand; a manual entry, or the capture of a
hold placed by hand, can be reversed by hand ([ADR 57](adr/0057-operations-resolve-their-own-holds-and-entries.md)).

A hold sets money aside until it is captured (all of it or a part, once), released or expires. What is available is the balance
minus what is held, and the database keeps it from going below zero in every account with that rule: every wallet has it. The
system accounts of every chart, such as the rail's clearing account, are in almost every operation and have not
([ADR 22](adr/0022-balances-and-hot-accounts.md)).

Writes are idempotent through the `Idempotency-Key` header: asked again with the same key within 24 hours, a write has one effect
and one answer.

## Payments that come in

They arrive through the [simulated instant rail](simulators.md#the-simulated-instant-payment-rail). Wallets take payment keys
and QR codes. The ledger accepts or rejects each order in seconds, credits the wallet only when the rail confirms that it
settled ([ADR 35](adr/0035-accept-then-credit-on-settlement.md)), and returns a payment when asked. Each message of the rail has
one effect, however often it arrives.

A payment can also be refunded in parts, through the rail, up to its amount. The refund comes from what is available in the
wallet, and leaves the charges as they were, which is a decision of the product
([ADR 65](adr/0065-refunds-are-partial-returns-that-keep-the-charges.md)).

## Fees and taxes

On the payments they receive, merchants pay what their organization sets: a fee (which can differ for one merchant), the VAT on
the fee, and the withholdings that the organization decides to apply. Every rate is configurable and versioned
([ADR 49](adr/0049-prices-are-versions-in-force-from-an-instant.md)), and every charge is written for good with its payment and
its entry ([ADR 50](adr/0050-charges-written-for-good.md)). A return gives the payer the whole amount, and undoes the charges.

A release schedule can keep a merchant's money apart until its date. A merchant with an identity document has a summary of
its withholdings per year once its organization has given its details as withholding agent; it is not a certificate,
since it carries no signature.

The demo data uses example rates: which taxes and withholdings apply is each organization's own tax decision.

## Payouts to bank accounts

Wallets in COP send money to bank accounts. A payout leaves the wallet when it is requested, and travels in a batch, whose file
is built once and kept with its SHA-256. The [simulated bank](simulators.md#the-simulated-bank) pays it, rejects it with its
reason, or returns it after paying it; each answer is applied once, however often it arrives.

The batches are cut at a cutoff (by default, Monday to Friday at 15:00, Colombia's time) or by hand. The cutoff, the limits of a
payout and the length of an account number are rules of this product.

## The daily reconciliation

Each time the simulated rail closes its day, the ledger takes each organization's settlement file from its mailbox and
matches each of its lines with the lines of the rail clearing account (1100), by the rail's reference. Each difference
gets one of five types. One that was a delay, or whose line is reversed, closes on its own; any other closes with an
adjusting entry that one member proposes and another approves, never whoever proposed it nor the creator of the API
token that proposed it. A proof of balance accounts for every peso of 1100, and what it leaves unexplained must be
zero. [Reconciliation](reconciliation.md) tells the rest.

## Events

Every fact leaves as an event, written into an outbox in the same transaction as the fact. A relay publishes it to
Apache Kafka; while Kafka is down, the API keeps moving money and the events wait in the outbox. Delivery is at least
once, and each consumer keeps an inbox, so each event has one effect in each consumer. Order holds per key within a
topic, wherever a lock puts the transactions in order; the key is the account for most events.

Three consumers read them: one keeps the movements projection, which the API reads with the balance after each
movement and the summary of a period, and which a rebuild by replay gives back with the same fingerprint; one keeps
the lines of each organization's rail clearing account, for the reconciliation; and one creates the webhooks'
deliveries. [The catalogue of events](events/README.md) has every type, its key, its order case by case and its body.

## Webhooks

They tell an organization's own systems about payments, returns, refunds, payouts and the reconciliation. Each
delivery is signed with its destination's secret and tried again with growing waits when it fails; one may arrive
more than once, and in no particular order. [Webhooks](events/webhooks.md) says where a destination may point,
how its deliveries are tried, how its secret is kept and how a receiver verifies a delivery.

## The API and its tokens

Systems use the same API as the panel, with API tokens of their organization: bearer credentials with scopes, of this
product's own, that an owner or an admin creates in person and that never do more than their creator may.
Requests are counted per session, per token and per address, and past their count the API answers `429` with the
seconds to wait ([ADR 161](adr/0161-requests-are-counted-per-credential-and-per-address.md)).
[The API guide](api/README.md) goes through it with examples.

## Reports

Three, in JSON and CSV: the **statement** of an account or a wallet, the **trial balance** and a merchant's
**settlement**, besides a merchant's withholding summary; [the API guide](api/README.md#reports) says what each holds.
They are management reports made with the product's example chart, not financial statements, certificates or reports
for any authority.

## The sealed past

The ledger is sealed: every entry ends in one seal of its organization, and only in one. Each seal keeps the SHA-256 of
its entries and a fingerprint chained to the one before, and also leaves as an event of `ledger.seals.v1`, a topic
that never expires, so that the last fingerprint is kept outside the database too.

Sealing leaves evidence of alteration: it shows later that a sealed entry did not change. It does not prevent changing
it, it is not a digital signature, it carries no third party's timestamp nor any external anchor, and it does not
detect someone who controls the database, rewrites the whole chain and is not faced with a copy of the last
fingerprint ([ADR 109](adr/0109-what-the-verification-detects.md)).

## The rules the product checks on itself

The product checks nine invariants on its own data, such as every entry balancing. They detect an inconsistency:
they do not prevent it, which the database's constraints and the way the ledger writes do, and they do not repair it.
[Invariants](invariants.md) has each rule, how to read its result and how it is evaluated.
