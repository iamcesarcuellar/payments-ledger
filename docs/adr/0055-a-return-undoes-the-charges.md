# 55. A return gives the payer the whole amount and undoes the payment's charges

[Español](../es/adr/0055-a-return-undoes-the-charges.md)

- Status: accepted; amends [ADR 38](0038-returns-with-a-hold.md)
- Date: 2026-11-26

## Context

A return sends the whole payment back to its payer through the rail, once (ADR 38). With charges, the wallet holds
only the net: the rest went to fee income, VAT payable and withholdings payable. The rail takes the whole amount back,
so 1100 must give back the whole amount. Meanwhile the net may still be set apart by the release schedule, and the net
may be zero. V009 required a hold in every return of a completed payment.

## Considered options

1. Give back only the net, so the payer loses the charges.
2. Give back the whole amount and record what was charged as an expense of the organization.
3. Give back the whole amount by undoing the charges: the wallet gives back its net, the organization what it charged.

## Decision

Option 3.

- **Asking.** With the payment's row locked: if the release schedule still keeps the net apart, its hold is released,
  then a hold of the net is placed for the return, both in the same transaction (none when the net is zero). The return
  writes what the organization gives back (`charges_amount`, the amount minus the net).
- **Settled by the rail.** In one transaction: the charges are marked undone (once, ADR 50); the return's hold is
  captured into 1100; and one entry of kind `payment_return`, from the return, debits 4100, 2400 and 2500 with what each
  charge took and credits 1100 with their sum. Between the two, 1100 gives back the whole amount. With a net of zero
  only that last entry exists. The return names both entries; the payment is returned.
- **Rejected by the rail.** The hold is released, the charges stay, and the money is available: the release schedule
  is not set again.
- **In the database** (V011): a completed payment's return has a hold exactly when its net is not zero; it names its
  capture when it has a hold (or its entry from 2600 when unapplied), and the entry that gives the charges back when
  there were any, each through a composite foreign key on its origin; the ledger keeps one `payment_return` entry per
  return.

## Consequences

- After a return, the wallet, 4100, 2400 and 2500 are as they were before the payment, and the payment leaves every
  withholding summary.
- Undoing charges already paid to the authorities, once paying them exists, will need a decision of its own.
- Option 1 contradicts a whole return; option 2 leaves the merchant paid for a sale that did not happen.
