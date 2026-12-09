# What is simulated

[Español](es/simulators.md)

What stands in for the outside world, for whoever runs the product or weighs what it claims. The instant-payment rail, the bank and
the webhook test receiver of the local stack are simulators that live in this repository.
Every organization, person, document, key and amount is synthetic. Nothing connects to any bank, payment rail or institution, and
nothing has run in production.

The example citizenship card numbers of the demo and the guides have ten digits and start with 999, above the numbers issued to people so far.
The example mobile numbers start with 399, the prefix that Colombia's numbering plan keeps for tests. That makes a match with a real
person unlikely, not impossible ([ADR 151](adr/0151-example-documents-and-mobiles-in-ranges-set-apart.md)).

The rail's messages, its settlement files and the bank's files take the structure of ISO 20022. No official schema
file is part of the repository: they are validated against the official schemas only when a person downloads those
schemas ([testing](testing.md#the-official-iso-20022-schemas),
[ADR 153](adr/0153-the-official-iso-20022-schemas-are-checked-by-hand.md)).

## The simulated instant-payment rail

The rail is modelled on the public architecture of Bre-B, the interoperable instant-payment system of the Banco de la República,
operating since 6 October 2025: a centralized key directory (DICE) and an operational mechanism for settlement (MOL), which settles
each order gross and in real time with central bank money. Like Bre-B, it knows five kinds of key (the identity document's number,
the mobile number, the email address, an alphanumeric identifier that starts with @ and the code of a merchant's establishment),
shows the payer the payee's masked name before confirming, gives a transfer 20 seconds at most and caps it at 1,000 UVB, COP
12,110,000 in 2026 (the UVB of 2026 is COP 12,110 by Resolución 3488 de 2025 of the Ministerio de Hacienda y Crédito Público).
Sources: banrep.gov.co, its frequently asked questions on Bre-B and the technical document "Bre-B: Sistema de Pagos Inmediatos
Interoperado de Colombia" (February 2026).

It is a simulator of this repository and nothing more: it does not implement Bre-B's technical annexes, connects to nothing real and
does not use the Bre-B seal.

- **Its messages** take the structure of ISO 20022 (pacs.008, pacs.002, pacs.004 and pacs.028) in versions the
  simulator chose; nothing here claims that Bre-B uses those messages or versions.
- **Its QR codes** take the structure of EMV QRCPS in merchant-presented mode (EMV® is a registered trademark in the U.S. and other
  countries and an unregistered trademark elsewhere. The EMV trademark is owned by EMVCo, LLC.) with an identifier of the simulator's
  own: no real payment app can pay them ([ADR 41](adr/0041-qr-codes.md)). Where the panel shows one, it says that it is for the
  simulated rail only.
- **Its own API** has no authentication: it is a tool for the local stack, the local cluster and demonstrations.

See [ADR 34](adr/0034-the-simulated-rail.md).

### Its settlement day

The simulated rail has a settlement date of its own, which moves one calendar day each time the day is closed by hand,
from the panel or its API, and never back. Each close leaves every organization enrolled in it a settlement file, and
the simulator can put differences in an organization's next file on purpose. The file is this simulator's own: it
comes from no real system and every piece of its data is synthetic.
[Reconciliation](reconciliation.md#the-settlement-day-and-its-file) describes the day, the file and
[the differences put on purpose](reconciliation.md#differences-put-on-purpose). See
[ADR 88](adr/0088-the-rail-settlement-day-and-its-file.md) and
[ADR 97](adr/0097-differences-the-simulator-puts-on-purpose.md).

## The simulated bank

The bank that pays the payouts is, like the rail, a simulator of this repository, inside the same simulator service: it connects to no
bank and no clearing house, and every piece of its data is synthetic. Its destination banks are fictitious, as their names say: 9001
Banco Simulado Uno, 9002 Banco Simulado Dos and 9003 Cooperativa Simulada Tres.

A batch rail answers later than an instant one: the simulated bank answers each batch when its business day is closed, by hand from
the panel or its own API. Its business date is always a weekday and moves to the next one at each close, never back; it models no
holidays. Its decisions depend only on the data, so each outcome can be reached on purpose:

- a destination bank outside its directory, or an account number ending in 0001, 0004 or 0006, is rejected;
- an organization's account at the bank without enough balance rejects what does not fit;
- an account ending in 0090 is paid, and returned at the next close.

Its faults delay a report by one close, publish it twice, publish it only when asked, or return what was paid.

Its files take the structure of ISO 20022: the batch is a pain.001.001.09 (CustomerCreditTransferInitiation), the
status report a pain.002.001.10 (CustomerPaymentStatusReport) and the return of a payout already paid a camt.054.001.08
(BankToCustomerDebitCreditNotification). They are written and read by this repository's own code from the public
definitions. The reasons of a rejection or a return are external codes of ISO 20022, with the meaning ISO gives them,
which [the payout events](events/README.md#payouts) list; in the reports, ACSC is paid and RJCT is rejected.

Like the rail's, its own API has no authentication. See [ADR 63](adr/0063-the-simulated-bank-day.md) and
[ADR 67](adr/0067-the-simulated-bank.md).

## Their own API

The simulator service answers four kinds of routes (`http://127.0.0.1:8702` on the local stack): under `/api/v1`, with no
authentication, the panel's Simulator section and whoever drives the rail and the bank by hand; under `/rail/v1` and
`/bank/v1`, the ledger's calls to the rail and to the bank, each with its signature; and under `/webhooks`, the test
receivers that take the ledger's webhooks. None of them is part of the product's API, and they have no OpenAPI document:
this list is read from their code, and `make lint` fails when it is not what the code maps today
([ADR 290](adr/0290-the-catalogue-of-errors-and-the-simulators-routes-come-from-the-code.md)).

<!-- list: simulator-api -->
| Operation | What it does |
| --- | --- |
| `GET /api/v1/bank` | The bank's business date and its last close |
| `GET /api/v1/bank/accounts` | The accounts of the bank's clients, the ledger's organizations |
| `GET /api/v1/bank/accounts/{participantId}` | One client's account; a participant without one yet is answered 404 until its first deposit or batch |
| `GET /api/v1/bank/banks` | The destination banks the bank pays to, fixed and fictitious |
| `GET /api/v1/bank/batches` | The batches the bank received, of one participant or of all |
| `GET /api/v1/bank/batches/{batchId}` | One batch, with its transactions as the bank decided them |
| `GET /api/v1/bank/day-closes` | The closes of the bank's business day, at most `limit` (20 unless it says) |
| `POST /api/v1/bank/day-closes` | Closes the business day: decides the day's batches, returns what is due, publishes the files and moves the date |
| `GET /api/v1/bank/deposits` | The deposits into the clients' accounts, of one participant or of all |
| `POST /api/v1/bank/deposits` | Deposits into a participant's account, opening it the first time: 201 with the deposit; the same reference and amount again answer 200 with the same deposit, and another amount 409 |
| `GET /api/v1/bank/faults` | The bank's faults, each with its mode |
| `PUT /api/v1/bank/faults/{kind}` | Switches a fault of the bank: off, for the next batch (`next`) or until switched off (`on`) |
| `GET /api/v1/bank/files` | Every file the bank received and published, newest first, of one participant or of all |
| `GET /api/v1/bank/files/{fileId}/content` | A published file's bytes, the same as when they were written; a batch file the bank received carries holders' documents and accounts, and is answered as no file of this console |
| `GET /api/v1/directory` | The rail's directory of keys, newest first, each holder's name masked as a payer sees it |
| `GET /api/v1/directory/resolve` | What a payer sees of a key (`type` and `value`) before confirming: the participant, the account and the holder's masked name |
| `GET /api/v1/faults` | The rail's faults, each with its mode |
| `PUT /api/v1/faults/{kind}` | Switches a fault of the rail: off, for the next operation (`next`) or until switched off (`on`), with its seconds or its copies |
| `GET /api/v1/participants` | The rail's participants: the ledger's organizations it enrolled, and the external participant that pays them |
| `POST /api/v1/participants` | Enrolls a ledger organization once, with its signing key: the same reference with the same key answers 200 with the participant, and with another key is refused; the key is never shown back |
| `GET /api/v1/positions` | Each participant's settled totals; its net position is what it received minus what it sent |
| `POST /api/v1/qr-codes/read` | Reads a QR code's content and, when it names an active key, resolves it |
| `GET /api/v1/returns` | The rail's returns, at most `limit` (50 unless it says) |
| `GET /api/v1/settlement` | The settlement date, how many days were closed, and the last close |
| `GET /api/v1/settlement/day-closes` | The closes of the settlement day, at most `limit` (20 unless it says) |
| `POST /api/v1/settlement/day-closes` | Closes the settlement day: writes every participant's file of the date, publishes it and moves the date on |
| `GET /api/v1/settlement/differences` | The differences put in the files of one participant, of one file, or of all; newest file first |
| `GET /api/v1/settlement/faults` | The mailbox's faults, each with its mode |
| `PUT /api/v1/settlement/faults/{kind}` | Switches a fault of the mailbox: off, for the next close (`next`) or until switched off (`on`) |
| `GET /api/v1/settlement/files` | The settlement files of one participant, or of all, newest first |
| `GET /api/v1/settlement/files/{fileId}` | One settlement file, with its lines and the differences put in it |
| `GET /api/v1/settlement/files/{fileId}/content` | A settlement file's bytes, the same as when it was written |
| `GET /api/v1/settlement/positions` | Each ledger participant's position at the rail and in its last file, or one participant's (`participantId`) |
| `GET /api/v1/settlement/requests` | What is asked of each participant's next file |
| `PUT /api/v1/settlement/requests/{participantId}` | Asks for the participant's next file so many lines of each kind of difference (0 to 50 each), which the close that builds the file takes; all zero takes the request back |
| `GET /api/v1/transfers` | The rail's transfers, newest first; `before` is the `acceptedAt` of the last transfer of the previous page |
| `POST /api/v1/transfers` | Sends a payment from the external participant; the rail answers at once with the transfer, rejected or pending while it delivers it |
| `GET /api/v1/transfers/{transferId}` | One transfer, as it stands |
| `GET /api/v1/webhook-receivers` | The webhook test receivers, each with its address, whether it has a secret, its faults and how many deliveries it received |
| `PUT /api/v1/webhook-receivers/{name}` | Creates the receiver with this secret, or replaces its secret |
| `PUT /api/v1/webhook-receivers/{name}/faults` | Sets the receiver's faults: answer 500 to the next `failNext` deliveries, and wait `slowSeconds` before answering the next `slowNext` |
| `GET /api/v1/webhook-receivers/received` | What the receivers received, newest first, of one receiver or of all |
| `GET /bank/v1/banks` | The banks the simulated bank pays to, fixed and fictitious, for the ledger |
| `POST /bank/v1/batch-status` | How one of the client's batches stands, by its message identifier: received, or processed with its report published or not yet; a report the bank held back is published now, and a batch it never received is answered 404 |
| `POST /bank/v1/files` | Receives a batch file: 201 the first time, 200 with the same receipt for the same message and bytes, 409 `bank-file-conflict` for the same message with other bytes, 400 `bank-file-invalid` for a file the bank cannot read |
| `POST /bank/v1/outbox` | The client's outbox after the cursor `after` (0 from the start), oldest first, at most `limit` files |
| `GET /bank/v1/outbox/{fileId}` | One published file of the client's outbox, its bytes; 404 when it is not one |
| `POST /rail/v1/keys` | Registers a key for one of the participant's accounts: 201 the first time, 200 again, 409 when another account has it |
| `POST /rail/v1/keys/cancellations` | Takes one of the participant's keys out of the directory; a key that is not there is answered as absent |
| `POST /rail/v1/returns` | Returns a settled transfer the participant received, decided at once and answered with a pacs.002: ACSC when settled, RJCT with its reason otherwise; the faults of a return act here |
| `GET /rail/v1/statements/{fileId}` | One of the participant's settlement files, its bytes, the same every time; 404 when it is not one of its files |
| `POST /rail/v1/statements/mailbox` | The participant's mailbox of settlement files after the cursor `after` (0 from the start), oldest first, at most `limit` |
| `POST /rail/v1/status-requests` | How one of the participant's operations stands, as a pacs.002; 404 when the rail has no such operation of it |
| `POST /webhooks/{name}` | Takes a webhook the ledger delivers to a test receiver, reached only from inside the stack; its answer depends on the signature and on the receiver's faults |
<!-- /list -->
