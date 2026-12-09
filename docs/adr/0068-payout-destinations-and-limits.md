# 68. Destinations copy the holder and never change; the bank decides on a code its directory does not list

[Español](../es/adr/0068-payout-destinations-and-limits.md)

- Status: accepted
- Date: 2026-11-26

## Context

A payout goes to a bank account of the wallet's holder. The bank needs the bank's code, the kind and number of the
account and the holder's name and document, and a batch built today must carry what the destination said when the
payout was asked for. The bank's directory of destination banks is the bank's to keep; the ledger reads it through its
adapter.

## Considered options

1. Editable destinations that read the holder's details when a batch is cut.
2. Destinations written once, with the holder's name and document copied when they are added, deactivated and never
   edited; the bank's name taken from its directory, and a code the directory does not list kept without a name.
3. Refuse every code the directory does not list.

## Decision

Option 2.

- **What it holds.** A wallet in COP may have several: the bank's four-digit code and, when the directory lists it, its
  name; savings or checking; a number of 6 to 20 digits; and the holder's name and identity document, copied when it is
  added. Without a document there is no destination (422 `payout-destination-document-required`). The same account is
  active once on a wallet (409 `payout-destination-already-exists`). They are added, listed and deactivated, never edited
  or deleted, so a batch always carries what the destination said.
- **The bank's code.** The panel offers the directory's banks. The API keeps a code the directory does not list without
  a name: the directory the ledger read may be older than the bank's, and the bank is the one that decides when it pays,
  rejecting such a payout with RC01.
- **Limits of this product.** A payout is from COP 1,000 to COP 50,000,000 (`ledger.payouts.min-amount`,
  `max-amount`), from an active wallet in COP to one of its active destinations. The number's length, the limits and
  the cutoff are rules of this product, not norms.

## Consequences

- A payout can be traced to the exact account and holder its file named.
- A destination with a wrong bank is accepted and rejected by the bank, visibly, with its reason.
- A holder who changes accounts adds a new destination and deactivates the old one.
