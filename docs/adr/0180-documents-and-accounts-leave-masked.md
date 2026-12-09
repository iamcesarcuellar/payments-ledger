# 180. Documents and accounts leave masked

[Español](../es/adr/0180-documents-and-accounts-leave-masked.md)

- Status: accepted; amends [ADR 56](0056-the-withholding-summary.md) and [ADR 67](0067-the-simulated-bank.md)
- Date: 2026-12-02

## Context

Every reader with the right to see a wallet, a payout or a payment received its people's identity documents and bank
accounts whole: a holder's document, a destination's account and its holder's document, a payer's account, the value
of a document key. The idempotency store kept those answers whole, to replay them. The simulator's console showed its
directory, its transfers and the batches the bank received with the same values, and served the batch files the bank
received, which carry them all. And the ledger's entries and holds named the payer or the destination's holder in
their descriptions: an entry never changes (ADR 21), so a name written there could never be corrected or erased.

## Considered options

1. Whole for owners and admins, masked for the other roles and for tokens.
2. Masked in every answer, whoever asks; whole only where the work needs the value whole, each place behind a
   permission.
3. Masked by default, with a parameter that asks for the whole value, behind a permission.

## Decision

Option 2. Most work never needs the whole value: a person tells two accounts apart by their last digits. A role that
sees everything whole would show it on every screen of the people who most use the panel, and a parameter would make
every answer a place to look for it.

- **The mask.** Four asterisks for what is hidden, then the last characters: at most four, and never more than half of
  the value, so that neither the hidden part nor the length is told (`9990000123` is `****0123`).
- **Masked.** The documents of wallets' holders; the values of document keys, in the keys and in the payments to them
  (a mobile number or an e-mail key is shown as registered: the holder publishes it to be paid); destinations'
  accounts and their holders' documents, in the destinations and in the payouts; payers' accounts. The simulator
  masks the same values in its directory, its resolutions, its transfers and the batches its bank received.
- **Whole, and where.** A merchant's document on its withholding summary, a certificate the merchant needs with its
  number, with the new permission `personal.data.view` (owners and admins; a token may be granted it). The batch file
  for the bank, which the bank must read whole, with `payout.batches.close`. A key's QR code, which a payer's app
  reads, with `keys.manage`. The simulator's console serves the files its bank published, and no longer the files it
  received: their whole copy is the ledger's.
- **Replays.** The idempotency store keeps the masked answer, so a replay is masked too.
- **The ledger names no one.** Entries and holds name an incoming payment by the rail's identifier of it, and a payout's
  destination by its bank; the payer's name and account and the destination's holder stay in their own rows, which can
  be corrected or erased (`docs/security/data.md`).

## Consequences

- The values change and the shapes do not: each answer that changed is declared in `docs/api/declared-changes.md`,
  and the API's guide says which fields are masked and where they are whole.
- The panel shows what the API sends; the withholding summary says when its number is masked and who sees it whole.
- A mask is not anonymity: four digits next to a name may still point to someone. It lowers what a screen, a capture
  or a stored answer exposes.
- Entries written before this version keep the names their descriptions carried.
- The demo loader can no longer read a document key's whole value from the API: it keeps its own copy, finds each
  destination by its bank and its last four digits, and finds a payment it sent before by its end-to-end identifier,
  so a database loaded before the examples moved to their ranges (ADR 151) loads again without error.
