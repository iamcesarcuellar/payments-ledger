# A walk through the panel

[Español](es/panel.md)

What each screen of the panel shows, for whoever opens it for the first time. With the [local stack](local-stack.md)
up and its demo data, the panel is at <http://127.0.0.1:8701>. The pictures are of that data:
all of it is synthetic.

![The panel's dashboard, with its menu on the left. What asks for attention: three reconciliation differences open, and one adjustment waiting for its approval. Then the balance in pesos, from the ledger: the money at the rail and at the bank, what is owed to the wallets, the taxes payable, the equity and the income.](captures/en/dashboard.webp)

*The dashboard: what asks for attention, and where the money is.*

The menu has its groups in this order, and shows each person only what their role lets them see.

- **Overview.** The dashboard, below.
- **Ledger.** Accounts (the chart, with each posting account's balance and each group's totals; wallet accounts are under
  Wallets), Wallets (each customer's and merchant's balance, held and available, with its keys, payouts, statement and, for
  merchants, settlement and pricing), Entries (filtered by account,
  kind, operation, period and who recorded it; each entry as a table or as T accounts, with its operation, its reversal and its
  seal), Holds and Seals (what waits for a seal, the chain, sealing now and verifying it).
- **Money in and out.** Payments (what the simulated rail delivered, with returns, refunds and the trail of each payment), Payouts
  (requests, batches and the bank's answers, with each payout's trail) and Pricing (fees, VAT, withholdings and the release
  schedule).
- **Control.** Reconciliation (the proof of balance, the settlement files and the differences, with their adjustments to propose
  and approve), Reports (the trial balance) and System health, below.
- **Integrations.** Webhooks (destinations and their deliveries) and Tokens (owners and admins create, list and revoke API tokens).
- **Organization.** Its name, its members with their roles, and the security trail, which owners and admins read
  ([what it keeps](security/controls.md#the-security-trail)); where somebody was signed in, an event names who acted.
- **Simulated rail and bank**, apart at the bottom of the menu: not part of the product. It sends payments to the demo wallets'
  keys and QR codes, switches the rail's and the bank's faults, closes the rail's settlement day and asks for differences in a
  settlement file, closes the bank's business day, deposits at the bank, and shows what the webhook test receiver got.

The panel speaks English and the Spanish of Colombia ([ADR 283](adr/0283-the-panel-speaks-its-readers-language.md)): the
first time, in the browser's language; then in the one chosen in the menu, or above the sign-in form, which it
remembers in that browser. Dates, numbers and money are written as the language writes them. The API answers in
English, and the panel says its problems and the texts the backend writes in the reader's language; what a person wrote,
such as the description of an entry, it shows as it was written.

## The dashboard

First, what asks for attention: open differences, adjustments waiting for approval, late payouts, disabled webhook
destinations and failed deliveries, failing invariants, entries waiting long for a seal, and tokens about to expire.

Then, by currency, the organization's position by purpose of the chart, its accounting equation and the
customer-funds indicator; and its activity of today, the last seven and the last thirty days, with a chart by hour
and by day. Most figures lead to the screen that shows them, and [the API guide](api/README.md#the-dashboard)
says what each one is.

It is a management view made with the example chart, not a financial statement.

## A payment

Each payment says who paid it and when, what it was charged when it was credited, and what was returned or refunded of it.

![The breakdown of a payment of COP 85,000.00: a fee of COP 1,320.00, VAT of COP 250.80 on the fee and an income tax withholding of COP 1,275.00, each with its rate and its base. In all, COP 2,845.80 charged, and COP 82,154.20 for the wallet.](captures/en/payment.webp)

*What a payment was charged, line by line, and what its merchant received.*

## An entry and an operation

An entry can also be shown as T accounts. Every operation shows its trail: its entries in order, each in T accounts, and their net
effect on every account.

![An entry as five T accounts, with debits on the left and credits on the right: the rail's clearing account, the merchant's wallet, fee income, VAT payable and withholdings payable. Under them, the word “Balanced”: debits and credits are COP 87,845.80 each.](captures/en/t-accounts.webp)

*That payment's entry, in T accounts: its debits equal its credits.*

## A merchant's settlement

In a merchant's wallet, for the days that are asked for: what its payments were charged, its returns, refunds and payouts, and the
checks that tie all of it to the ledger.

![A merchant's settlement, as a sum: the opening balance, plus the payments credited and what else came in, minus a return, a refund, the payouts requested and what else went out. It gives COP 2,150,183.82, the balance of the wallet in the ledger, and three checks say that they hold. Below, what the payments were charged, and the payouts.](captures/en/settlement.webp)

*A merchant's settlement for a period, tied to the ledger.*

## Reconciliation

The proof of balance, the settlement files that the simulated rail sent, and the differences between them and the ledger, each with
its type ([how it works](reconciliation.md)).

![The proof of balance: COP 570,300.00 in the ledger's clearing account, COP 543,600.00 at the closing of the last settlement file, three open differences, and COP 0.00 unexplained. Then the three files, reconciled; and the three differences, each with its type and its amount: missing in the rail, missing in the ledger and duplicate.](captures/en/reconciliation.webp)

*The ledger against the rail's settlement files, and what they say differently.*

Each difference has the entry that would close it, with the accounts and the amount that the difference gives, for one member to
propose and another to approve.

![A difference of the type amount mismatch. The entry that closes it debits the rail's clearing account and credits the unidentified rail funds, COP 12,000.00 each. Below, the adjustment, approved: who proposed it, who approved it, and the note that each wrote.](captures/en/difference.webp)

*A difference closed by an entry that one person proposed and another approved.*

## System health

The organization's [invariants](invariants.md), which owners and admins can evaluate on demand, with the history of
their failures. And the whole system's outbox, consumers, projections and background jobs, each with a state;
all but the projections say when they were measured. [The API guide](api/README.md#invariants-and-the-systems-health)
says what these figures and their states are.

![The health of the whole system: good. In the outbox, nothing waits. Three consumers, the movements projection, the webhooks and the ledger side of reconciliation, each 0 events behind, with none retrying and none failed. The projection is ready.](captures/en/health.webp)

*The events that wait to be published, and how far behind each consumer is.*

## The simulated rail and bank

Not part of the product: what is outside of it, [simulated](simulators.md). A fault acts on the next operation, or on all of them
until it is switched off.

![The simulated rail's screen. First, the form to send a payment, to a key or to a QR code. Then six faults, all off: rejection, slow order, slow confirmation, duplicate, lost answer and lost confirmation.](captures/en/simulator.webp)

*The simulated rail: a payment to send, and faults to switch on.*
