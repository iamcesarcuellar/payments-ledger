# 50. What a payment was charged is written once, with its base, rate and version, and never changes

[Español](../es/adr/0050-charges-written-for-good.md)

- Status: accepted; amends [ADR 35](0035-accept-then-credit-on-settlement.md)
- Date: 2026-11-26

## Context

Prices change (ADR 49), but what a payment paid must not: a statement, a withholding summary or a reconciliation
read months later must find the same figures, and anyone must be able to see how each one was obtained. The amount of a
payment must split exactly into what the wallet kept and what was charged, whatever the code above the database does.

## Considered options

1. Compute the charges again from the prices whenever they are shown.
2. Keep only the lines of the payment's entry.
3. A record of each payment's charges, written in the transaction that credits it, append-only, and checked by the
   database.

## Decision

Option 3, in `pricing.payment_charges` and `pricing.payment_charge_lines`.

- **The record.** One header per payment credited to a wallet: the payment's identifier (pricing reads no table of the
  payments module), the wallet and its holder's kind, the rail, the amount, the net the wallet keeps, the release delay
  and the version it came from, the instant it was credited, and the number of charges. One line per charge, numbered
  1 to that count: the concept (fee, VAT, withholding), the base, the rate, what the rate gave (`calculated_amount`),
  what was charged (`amount`), and the version it came from, through a foreign key of its own organization (a
  withholding also names its rule).
- **Checked at commit.** A deferred constraint trigger checks that every line is there, that there is at most one fee
  and a VAT only with it, and that the amount equals the net plus the charges. Line numbers stop at the count, so no
  charge can be added later.
- **Never changed.** Triggers refuse every update and delete, except the undoing of a return, written once (ADR 55).
- **Which payments.** Every payment credited to a wallet since this record exists, customers' included (with no
  charge and the whole amount as net). Unapplied payments (account 2600) have none; payments credited before keep what
  they had. A charge of zero is written (a VAT rate of 0 %, a fee cut to nothing) even though the entry has no line for
  it.
- **Entry point.** `Charges.charge` computes and writes the record inside the caller's transaction and returns it;
  `Charges.undo` and `Charges.find` complete it. Pricing does not depend on payments.

## Consequences

- Figures never move when prices do, and every charge says where it came from.
- The amount = net + charges rule holds in the database; that the entry's lines carry the same charges is kept by code
  in the same transaction, and checked by SQL over the data, as for payments (ADR 35).
- Each credited payment costs one more insert, plus one per charge.
