# 35. Incoming payments: accept at once, credit only when the rail settles

[Español](../es/adr/0035-accept-then-credit-on-settlement.md)

- Status: accepted; amended by [ADR 50](0050-charges-written-for-good.md), [ADR 52](0052-charges-are-lines-of-the-payment-entry.md) and [ADR 54](0054-release-schedule-with-holds.md)
- Date: 2026-11-26

## Context

The rail delivers the payer's order to the ledger and waits for its answer; only if the ledger accepts does the
rail settle, and only then is the money really there. Between the answer and the settlement anything can happen:
the rail may reject for its own reasons, the deadline may pass, the confirmation may be lost. The ledger must
never credit a peso the rail did not settle, nor leave without an entry a peso that it did. No database
transaction may stay open while the rail is waited for (ADR 3).

## Considered options

1. Credit the wallet when the ledger accepts, and reverse the entry if the rail later rejects.
2. Accept without moving money, and credit in one entry when the rail confirms the settlement.
3. Accept with a hold or a pending entry, made real at settlement.

## Decision

Option 2.

- **Answer.** An order (pacs.008) is received, decided and answered (pacs.002 ACCP or RJCT) in one short
  transaction, without an entry: rejected when the currency is not COP (AM03), the amount is not positive or over
  the limit (AM02), the key is not an active key of one of the organization's wallets (AC03) or the wallet is
  closed (AC04); accepted otherwise. The payment is born received and leaves that state in the same transaction.
- **Credit.** Only the rail's word that it settled (pacs.002 ACSC) credits: one entry of the new kind
  `incoming_payment`, from the payment, debits the rail's clearing account (1100) and credits the wallet with the
  whole amount, in the transaction that makes the payment completed. The rail's word that it did not (RJCT: its
  own rejection, AB05, AB06) makes the payment failed, with no entry.
- **Lost confirmation.** An accepted payment without an answer after 30 seconds (more than the rail's deadline)
  is asked about (pacs.028) by a worker job every 5 seconds, which applies the answer as the notice would have.
- **States.** received → accepted | rejected; accepted → completed | unapplied (ADR 37) | failed; completed |
  unapplied → returned (ADR 38). A trigger lets each step happen once, sets each step's columns once, keeps every
  other column fixed and refuses deletes.
- **Payment and entry.** The payment names its entry through a composite foreign key on the entry's identifier,
  organization, origin type and origin identifier, so the database checks that the entry exists, is of the
  organization and comes from this very payment. The ledger keeps one entry per payment (a unique index on the
  origin of entries of this kind). What the database cannot check without reading across schemas, and is
  therefore kept by code, is the converse (that every entry of this kind has a payment that names it) and that the
  entry's amount and accounts are the payment's.
- **Timing.** Metrics measure from the rail's acceptance of the payer's order to the ledger's answer and to the
  entry.

Option 1 moves money that may never arrive and makes every rejection two entries. Option 3 holds nothing real:
the money is not in the wallet until it settles.

## Consequences

- Balances only ever show settled money; an accepted payment is visible as such, with nothing credited.
- A payment the rail settled and whose notice is lost is credited a little later, by the worker, never twice.
- Accepting costs one insert and one update; crediting, one entry and one update.
