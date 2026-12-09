# What the product does

Everything that runs today, area by area, each with the document or the decision that says more. The rail, the bank and the
data are [simulated](simulators.md); what the product does not do is in its [roadmap](roadmap.md).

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

Each time the simulated rail closes its day, the ledger takes each organization's settlement file from its mailbox, once however
often it arrives. It reconciles the file against the rail's clearing account (1100), not against a table of operations: each line
of the file is matched with the lines of the account by the rail's reference.

Each difference gets one of five types: missing in the ledger, missing in the rail, amount mismatch, duplicate or late. One that
was only a delay closes on its own when what was missing arrives, and so does one whose line is reversed. Any other is resolved
by an adjusting entry, whose accounts and amount come from the difference: one member proposes it and another approves it. The
database refuses the same person for both; and when an API token proposed it, the API does not let whoever created the token
approve it.

A proof of balance says how the account stands: its balance equals the closing balance of the last file reconciled, plus what is in
transit, minus the open differences. Anything left over is shown as unexplained, and must be zero; a line that was committed late
shows there until the worker's next run, seconds later. [Reconciliation](reconciliation.md) tells the rest.

## Events

Every fact leaves as an event: each line of an entry, each change of a hold, each step of a payment, a return, a refund and a
payout, each fact of the reconciliation and each seal is written into an outbox, in the same transaction as the fact. A relay
publishes it to Apache Kafka in KRaft mode (on the local stack, a single node of version 4.4.0), in one topic per kind of
fact. While Kafka
is down the API keeps moving money, and the events wait in the outbox.

Delivery is at least once, from the outbox to Kafka and from Kafka to each consumer. Consumers keep an inbox, so each event has
one effect in each of them.

An event's key is its account, but for a seal (its organization) and a payment rejected before any wallet was found (the payment
itself). Order holds per key within a topic, wherever a lock puts the transactions in order. It does not hold between topics nor
between accounts; between simultaneous entries on an account that entries do not lock; between different payments or payouts of a
wallet that happen at once; nor for an event that had to be tried again. [The catalogue of events](events/README.md#order) says
it case by case.

Three consumers read them. One keeps a projection of every account's movements, read through the API with the balance after each
movement and the summary of a period, and rebuilt from the start of its topic with the same fingerprint. Another keeps the lines
of each organization's rail clearing account, for the reconciliation. The third creates the webhooks' deliveries, which
a job of the worker sends.

## Webhooks

They tell an organization's own systems about payments, returns, refunds, payouts and the reconciliation. Each is signed with its
destination's secret. A delivery that fails is tried again with growing waits, five times in all, and then is marked as failed;
while a destination is paused or disabled, nothing is sent to it. One may arrive more than once, and in no particular order, so a
receiver must be idempotent by the event's identifier.

A destination's address must resolve to public addresses only, when it is created and again at each attempt; inside the network,
only a receiver that a local stack or the tests name is reached. Each destination's secret is kept sealed.
[Webhooks](events/webhooks.md) says how to verify one.

## The API and its tokens

Systems use the same API as the panel, with API tokens of their organization: bearer credentials with scopes, of this product's
own (not OAuth nor any other authorization standard). An owner or an admin creates one in person, with a name, scopes that they
hold themselves and an optional expiry. Its secret is shown once: the database keeps its SHA-256, and its first 12 characters.

A token acts only within its organization, and never does more than its scopes, nor more than its creator can do. Some things only
a person does: managing members and ownership, seeing and managing tokens, approving or rejecting a reconciliation adjustment, and
reading the security trail. What a token does is recorded in its own name.

Requests are counted per session, per token and per address, and past their count the API answers `429` with the seconds to wait
([ADR 161](adr/0161-requests-are-counted-per-credential-and-per-address.md)). [The API guide](api/README.md) goes through it with
examples.

## Reports

Three in JSON and CSV, besides a merchant's withholding summary ([the API guide](api/README.md#reports)):

- the **statement** of an account or a wallet, read from the movements projection, and complete only once its period has ended
  and the projection holds it;
- the **trial balance**, read from the ledger in one snapshot, whose three equalities it shows with their numbers;
- a merchant's **settlement**, whose opening balance, plus what it adds, minus what it subtracts, is the wallet's balance in the
  ledger.

They are management reports made with the product's example chart, not financial statements, certificates or reports for any
authority.

## The sealed past

The ledger is sealed in lots: every entry ends in one seal of its organization, and only in one. Each seal keeps the SHA-256 of
its entries and a fingerprint chained to the one before, and also leaves as an event of a topic that never expires.

Sealing leaves evidence of alteration: it shows later that a sealed entry did not change. It does not prevent changing it, it is
not a digital signature, it carries no third party's timestamp nor any external anchor, and it does not detect someone who
controls the database, rewrites the whole chain and is not faced with a copy of the last fingerprint
([ADR 109](adr/0109-what-the-verification-detects.md)).

## The rules the product checks on itself

Nine invariants, such as every entry balancing, every balance being the sum of its lines, what is held being the active holds, one
event for every fact, the projection matching the ledger once it has caught up, and every operation that moves money having its
entry. Each rule holds, fails with its numbers and some identifiers, or cannot be evaluated now, with the reason. A failure is
kept with the instant it began and the instant it recovered.

They detect an inconsistency. They do not prevent it, which the database's constraints and the way the ledger writes do, and they
do not repair it. That they hold says the ledger is consistent with itself; that it matches what happened outside is what the
reconciliation says.

The worker evaluates the organizations with new activity, and again those with a rule that does not hold yet; owners and admins can
evaluate theirs on demand, from the panel or the API; and `make invariants` evaluates the whole database.
[Invariants](invariants.md) has each rule.
