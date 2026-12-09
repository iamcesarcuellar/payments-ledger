# What is simulated

The instant-payment rail, the bank and the webhook test receiver of the local stack are simulators that live in this repository.
Every organization, person, document, key and amount is synthetic. Nothing connects to any bank, payment rail or institution, and
nothing has run in production.

The example citizenship card numbers of the demo and the guides have ten digits and start with 999, above the numbers issued to people so far.
The example mobile numbers start with 399, the prefix that Colombia's numbering plan keeps for tests. That makes a match with a real
person unlikely, not impossible ([ADR 151](adr/0151-example-documents-and-mobiles-in-ranges-set-apart.md)).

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

- **Its messages** take the structure of ISO 20022 (pacs.008, pacs.002, pacs.004 and pacs.028) in versions the simulator chose;
  nothing here claims that Bre-B uses those messages or versions, and no official schema file is part of the repository. They are
  validated against the official schemas only when a person downloads those schemas and runs `make test-iso20022` with them
  ([ADR 153](adr/0153-the-official-iso-20022-schemas-are-checked-by-hand.md)).
- **Its QR codes** take the structure of EMV QRCPS in merchant-presented mode (EMV® is a registered trademark in the U.S. and other
  countries and an unregistered trademark elsewhere. The EMV trademark is owned by EMVCo, LLC.) with an identifier of the simulator's
  own: no real payment app can pay them ([ADR 41](adr/0041-qr-codes.md)). Where the panel shows one, it says that it is for the
  simulated rail only.
- **Its own API** has no authentication: it is a tool for the local stack, the local cluster and demonstrations.

See [ADR 34](adr/0034-the-simulated-rail.md).

### Its settlement day

The simulated rail has a settlement date of its own, which moves one calendar day each time the day is closed by hand from the panel
or its API, and never back (it models no hours and no holidays). Each close leaves every organization enrolled in it a settlement file: the statement
of its position for that date, with a line per transfer it received and per return it sent.

The file is this simulator's own: it comes from no real system and every piece of its data is synthetic. It takes the structure of
ISO 20022, a camt.053.001.08 (BankToCustomerStatement) built from the public definitions, and is validated against the official schema
only when a person downloads that schema and runs `make test-iso20022` with it.

The simulator can put differences in an organization's next file on purpose (lines omitted, phantom, altered, duplicated or late), and
lists every one it put. See [ADR 88](adr/0088-the-rail-settlement-day-and-its-file.md) and
[ADR 97](adr/0097-differences-the-simulator-puts-on-purpose.md).

## The simulated bank

The bank that pays the payouts is, like the rail, a simulator of this repository, inside the same simulator service: it connects to no
bank and no clearing house, and every piece of its data is synthetic. Its destination banks are fictitious, as their names say: 9001
Banco Simulado Uno, 9002 Banco Simulado Dos and 9003 Cooperativa Simulada Tres.

A batch rail answers later than an instant one: the simulated bank answers each batch when its business day is closed, by hand from
the panel or its own API. Its business date is always a weekday and moves to the next one at each close, never back; it models no
holidays. Its decisions depend only on the data, so each outcome can be
reached on purpose:

- a destination bank outside its directory, or an account number ending in 0001, 0004 or 0006, is rejected;
- an organization's account at the bank without enough balance rejects what does not fit;
- an account ending in 0090 is paid, and returned at the next close.

Its faults delay a report by one close, publish it twice, publish it only when asked, or return what was paid.

Its files take the structure of ISO 20022: the batch is a pain.001.001.09 (CustomerCreditTransferInitiation), the status report a
pain.002.001.10 (CustomerPaymentStatusReport) and the return of a payout already paid a camt.054.001.08
(BankToCustomerDebitCreditNotification). They are written and read by this repository's own code from the public definitions, and are
validated against the official schemas only when a person downloads those schemas and runs `make test-iso20022` with them. The reasons
are external codes of ISO 20022, with the meaning ISO gives them: AC01 (incorrect account number), AC04 (closed account), AC06 (blocked
account), AM04 (insufficient funds), RC01 (incorrect bank identifier) and MS03 (reason not specified); in the reports, ACSC is paid and
RJCT is rejected.

Like the rail's, its own API has no authentication. See [ADR 63](adr/0063-the-simulated-bank-day.md) and
[ADR 67](adr/0067-the-simulated-bank.md).
