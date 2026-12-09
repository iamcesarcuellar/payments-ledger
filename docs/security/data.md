# People's data

[Español](../es/security/data.md)

What the product keeps about people, in which tables, who sees it, how long it stays, and how a request to correct or
erase it would be handled when the ledger itself never changes. It describes the product as this repository builds it,
for whoever operates it to start from; it is not a legal opinion and claims conformance with no law or standard. Every
value of the demo, the tests and the simulators is synthetic.

## What is kept, and where

| Whose | What | Tables |
| --- | --- | --- |
| Users | E-mail address, display name, password hash (Argon2id, or bcrypt until their next sign-in; ADR 157) | `identity.users` |
| Invited people | E-mail address, kept after the invitation is accepted or cancelled | `identity.invitations` |
| Users | Sessions, as a SHA-256 digest of their token, with their times | `identity.sessions` |
| Anyone who fails to sign in or gives a wrong current password, and anyone who registers | Counts of failed sign-ins and of registrations, under digests of the address and of the client, never either one (ADR 155, 156, 205) | `identity.attempts` |
| Users, and anyone who failed to sign in or was made to wait to register | Their sign-ins, failures, waits, sign-outs and password changes, and the changes of access and decisions on adjustments they made or that concern them, with the client's address whole (ADR 181, 205) | `identity.security_events` |
| Wallets' holders | Name, kind, the organization's reference for them, identity document type and number | `accounts.holders` |
| Wallets' holders | Their name, as the name of each of their wallets' ledger accounts | `accounts.accounts` |
| Wallets' holders | Payment keys: a mobile number, an e-mail address, the holder's document, or an alphanumeric key made from up to ten letters of their name | `payments.wallet_keys` |
| Payers | Name, account and bank as the rail's message brings them; the key they paid to | `payments.incoming_payments` |
| Holders of payout destinations | Name, document type and number, bank, account type and number | `payouts.destinations` |
| Holders of payout destinations | The same, inside each batch file sent to the bank | `payouts.batches` (`file_content`) |
| Merchants | Through their holder: their document, on the withholding summary | `accounts.holders` |
| Callers of a write | The masked answer, for 24 hours, to replay it (ADR 24, 180) | `common.idempotency_keys` |
| The rail's simulated directory | Each key's value, its holder's name and the reference of its account at the participant | `rail.directory_keys` |
| The rail's simulated transfers | Payer's and payee's names and accounts, the key | `rail.transfers` |
| The simulated bank | Each received batch's holders' names, documents and accounts; the batch files themselves | `bank.transactions`, `bank.files` |

The organization's own data (its name, its withholding agent's legal name, NIT and address) is a company's, not a
person's, and is kept in `identity.organizations` and `pricing.withholding_agents`. Free texts an organization writes (an
entry's or a hold's description, a reconciliation adjustment's note, a webhook's description, a token's name) carry
whatever its people type; the product writes no person into them.

What the product writes no person's data into: the ledger's entries, lines, holds, balances, seals and movements (since
ADR 180 their descriptions name a payment by the rail's identifier and a destination by its bank); the events, on Kafka,
in the outbox and in the webhooks' deliveries, which carry identifiers, statuses, reasons and amounts, never a person's
name, document or bank account; the reconciliation's settlement files and differences; and the logs (ADR 179).

## Who sees it

- **Through the API and the panel**, a member or a token sees what the permission of each resource allows (the
  [permissions](../api/README.md)), within its own organization (ADR 8). Identity documents and bank accounts are
  masked whoever asks, in every answer and in a replay of one: a holder's document, the value of a payment key that is a
  document (in the keys and in the payments to them), a payer's account, and a destination's account and its holder's
  document. A mask is four asterisks, then the last characters, at most four and never more than half of the value
  (`****0123`). They are whole only on a merchant's withholding summary with `personal.data.view` (owners and admins,
  and a token granted it), in the batch file with `payout.batches.close`, and in a key's QR code with `keys.manage`
  (ADR 180). Names, mobile numbers and e-mail keys are shown as registered. Members' e-mail addresses are seen with
  `members.view`; the security trail, with its addresses, by owners and admins in person.
- **The services' database roles** read what their code needs (ADR 176): the API's and the worker's roles read the
  ledger's schemas; the simulator's role reads only its own, and no role of the ledger reads the simulator's.
- **The simulator's console** shows its directory, transfers and batches with documents and accounts masked, and serves
  none of the batch files its bank received.
- **Whoever administers the database, or holds a backup**, reads every value whole: personal data is not encrypted
  field by field (ADR 175); the storage's encryption is the operator's.

## How long it stays

The product deletes on its own only what serves a moment: an idempotency key and its masked answer after 24 hours, a
session a week after it expired or was revoked, an account's count of failed sign-ins when the account next signs in, a
count of failed sign-ins or of registrations once its wait is over and its last attempt is more than a week old, and the
outbox's events a week after they were published. Everything else stays for as long as the database keeps it: the
product sets no retention for holders, payments, payouts, destinations, users, invitations or the security trail. How
long each must be kept, and when it must go, is the operator's to decide, against the rules that apply to them.

## Correcting or erasing a person

The ledger never changes: its entries and their lines refuse any update or deletion, and the seals would show a change
to a sealed entry (ADR 21, 106, 109). That is why the product writes no one's data into the ledger: what identifies a
person lives in rows of its own, outside it, and the ledger refers to them only by identifiers. Correcting or erasing a
person never touches an entry: the entries keep balancing and the seals keep verifying, and what a person typed into an
entry's description stays there.

- **Correcting.** The API corrects no person in this version. A holder's document is given once and no other replaces
  it (ADR 40); a payout destination is never edited, a
  wrong one is deactivated and a new one created; a member's name is the one they registered; and a payer's name and
  account are what the rail's message said, kept as evidence of it. A correction is an operator's procedure, under the
  database's administrator: a holder's name, and the names of its wallets' accounts, are columns the database lets
  change; a document once given changes only with its trigger set aside.
- **Erasing.** No service's role may delete those rows, by design, and the tables that keep their rows as written
  refuse it to everyone but the administrator. An erasure is an operator's procedure, under the database's
  administrator: replace the person's fields (name, document, account, key, e-mail address) by texts that name no one
  and meet each column's checks, where the database lets them change, and decide, with their own rules, whether the
  rows kept as written (a holder's document once given, a wallet's payment keys, a payment's payer, a destination, a
  batch file sent to the bank, the security trail, the simulator's tables) must be erased or kept as evidence; changing
  those takes setting their trigger aside for the change. Backups keep the values until they expire.
- **The local stack's database**: entries recorded before ADR 180 keep the synthetic payers' and holders' names their
  descriptions carried then; the demo loads no real person.
