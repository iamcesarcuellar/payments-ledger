# 52. A payment's charges are lines of its one entry

[Español](../es/adr/0052-charges-are-lines-of-the-payment-entry.md)

- Status: accepted; amends [ADR 35](0035-accept-then-credit-on-settlement.md)
- Date: 2026-11-26

## Context

A merchant's payment now pays charges. The ledger keeps one entry per payment (a unique index on its origin, ADR 35),
and the payments module names it. The wallet's statement should show what arrived and what was taken from it, and
the money must never be credited without its charges, nor the charges without the money.

## Considered options

1. The payment's entry as before (1100 to the wallet), and one more entry, or one per charge, that takes the charges
   from the wallet.
2. One entry that credits the wallet with the net only and the charges' accounts with each charge.
3. One entry, gross: the wallet credited with the whole amount and debited with each charge, each charge credited to
   its account.

## Decision

Option 3. The entry of kind `incoming_payment`, from the payment, debits the rail's clearing account (1100) and credits
the wallet with the amount; then, for each charge, in the order fee, VAT, withholdings, it debits the wallet and
credits the charge's account: the fee to 4100 (fee income), its VAT to 2400 (VAT payable), each withholding to 2500
(withholdings payable, ADR 53). A charge of zero has no line, since the ledger takes no line of zero. A payment
without charges keeps the two lines it always had; an unapplied payment (into 2600) pays nothing.

## Consequences

- One entry per payment still: the money and its charges commit together or not at all, and the unique index keeps
  guarding repetitions of the rail.
- The wallet's history shows the amount received and each charge on its own line; its balance moves once, by the net.
- An entry has up to 26 lines (ADR 51). The system accounts take deltas and are never locked (ADR 22).
- Option 1 makes every payment several entries that must be kept together by code; option 2 hides from the wallet what
  it was charged.
