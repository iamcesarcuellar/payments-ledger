# payments-ledger

A double-entry ledger and payments engine for a wallet or marketplace in Colombia, API first: balanced, immutable journal entries; balances that never go overdrawn under concurrency; instant payments and bank payouts; fees with their taxes; every fact published as an event; and a daily reconciliation.

**Under construction.** What runs today: three Java services (API, worker and rail simulator), the React panel, PostgreSQL and Kafka, sign-in, organizations with members and roles, each organization's chart of accounts in COP and USD (a starter chart of the product's own, not Colombia's PUC or any official catalogue), customer and merchant wallets as ledger accounts with their holders' identity documents, manual journal entries and their reversals, holds that set money aside until they are captured (all or part, once), released or expire, balances whose available part (balance minus what is held) the database keeps from going negative, idempotent writes through the `Idempotency-Key` header, and OpenTelemetry traces, metrics and logs. Incoming payments arrive through the simulated instant-payment rail: wallets take payment keys and QR codes, the ledger accepts or rejects each order in seconds, credits the wallet only when the rail confirms that it settled, and returns a payment when asked; each message of the rail has one effect, however often it arrives. Payouts and fees do not move money yet.

## Run it

You need Docker with Compose and `make`. `make demo` builds and starts the stack and loads the demo data through the API from a one-off container (safe to repeat); `make down` stops everything; `make obs-up` adds Grafana with the telemetry, and `make obs-down` removes it.

- Panel: <http://127.0.0.1:8701>. Sign in as `demo@example.com`, `admin@example.com`, `operator@example.com` or `viewer@example.com`; the password is `password`. The Simulator section sends payments to the demo wallets' keys and QR codes and switches the rail's faults.
- API: <http://127.0.0.1:8700/api/v1> (OpenAPI document at `/api/v1/openapi`) · Simulator: <http://127.0.0.1:8702/api/v1/transfers> · Grafana: <http://127.0.0.1:8703>

## What is simulated

The instant-payment rail and the bank are simulators that live in this repository. Every organization, person, document, key and figure is synthetic; nothing connects to any bank, payment rail or institution, and nothing is deployed anywhere. Decisions are recorded in [docs/adr](docs/adr/README.md). MIT licensed: see [LICENSE](LICENSE) and [NOTICE](NOTICE).

### The simulated instant-payment rail

The rail is modelled on the public architecture of Bre-B, the interoperable instant-payment system of the Banco de la República, operating since 6 October 2025: a centralized key directory (DICE) and an operational mechanism for settlement (MOL), which settles each order gross and in real time with central bank money. Like Bre-B, it knows five kinds of key (the identity document's number, the mobile number, the email address, an alphanumeric identifier that starts with @ and the code of a merchant's establishment), shows the payer the payee's masked name before confirming, gives a transfer 20 seconds at most and caps it at 1,000 UVB, COP 12,110,000 in 2026 (the UVB of 2026 is COP 12,110 by Resolución 3488 de 2025 of the Ministerio de Hacienda y Crédito Público). Sources: banrep.gov.co, its frequently asked questions on Bre-B and the technical document "Bre-B: Sistema de Pagos Inmediatos Interoperado de Colombia" (February 2026).

It is a simulator of this repository and nothing more: it does not implement Bre-B's technical annexes, connects to nothing real and does not use the Bre-B seal. Its messages take the structure of ISO 20022 (pacs.008, pacs.002, pacs.004 and pacs.028) in versions the simulator chose; nothing here claims that Bre-B uses those messages or versions, and no official schema file is part of the repository. Its QR codes take the structure of EMV QRCPS in merchant-presented mode (EMV® is a registered trademark in the U.S. and other countries and an unregistered trademark elsewhere. The EMV trademark is owned by EMVCo, LLC.) with an identifier of the simulator's own: real payment apps cannot read them, and the panel says so where they are shown. Its own API has no authentication: it is a tool for the local stack only. See [ADR 34](docs/adr/0034-the-simulated-rail.md).
