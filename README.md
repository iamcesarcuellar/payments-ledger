# payments-ledger

A double-entry ledger and payments engine for a wallet or marketplace in Colombia, API first: balanced, immutable journal entries; balances that never go overdrawn under concurrency; instant payments and bank payouts; fees with their taxes; every fact published as an event; and a daily reconciliation.

**Under construction.** What runs today: three Java services (API, worker and rail simulator), the React panel, PostgreSQL and Kafka, sign-in, organizations with members and roles, each organization's chart of accounts in COP and USD (a starter chart of the product's own, not Colombia's PUC or any official catalogue), customer and merchant wallets as ledger accounts, manual journal entries and their reversals, holds that set money aside until they are captured (all or part, once), released or expire, balances whose available part (balance minus what is held) the database keeps from going negative, idempotent writes through the `Idempotency-Key` header, and OpenTelemetry traces, metrics and logs. Payments, payouts and fees do not move money yet.

## Run it

You need Docker with Compose and `make`. `make demo` builds and starts the stack and loads the demo data through the API from a one-off container (safe to repeat); `make down` stops everything; `make obs-up` adds Grafana with the telemetry, and `make obs-down` removes it.

- Panel: <http://127.0.0.1:8701>. Sign in as `demo@example.com`, `admin@example.com`, `operator@example.com` or `viewer@example.com`; the password is `password`.
- API: <http://127.0.0.1:8700/api/v1> (OpenAPI document at `/api/v1/openapi`) · Simulator: <http://127.0.0.1:8702/actuator/health> · Grafana: <http://127.0.0.1:8703>

## What is simulated

The instant-payment rail and the bank are simulators that live in this repository. Every organization, person and figure is synthetic; nothing connects to any bank, payment rail or institution, and nothing is deployed anywhere. Decisions are recorded in [docs/adr](docs/adr/README.md). MIT licensed: see [LICENSE](LICENSE) and [NOTICE](NOTICE).
