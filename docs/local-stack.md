# The local stack

The whole product on one machine: the API, the worker, the panel, the simulator of the rail and the bank, PostgreSQL and Kafka, each
in a container. You need Docker with Compose, and `make`.

| Command | What it does |
| --- | --- |
| `make demo` | builds and starts the stack, and loads the demo data; safe to repeat |
| `make up` | builds and starts the stack alone |
| `make down` | stops everything |
| `make clean` | removes the project's containers, volumes and built images; the shared base images stay |
| `make obs-up`, `make obs-down` | add the observability (Grafana, with the product's dashboards and alerts) and turn the telemetry on; take it away ([observability](operations/observability.md)) |

`make help` lists them all. The product also runs on a [local Kubernetes cluster](operations/cluster.md).

## What to open

| What | Where |
| --- | --- |
| The panel | <http://127.0.0.1:8701> |
| The API | <http://127.0.0.1:8700/api/v1>, and its OpenAPI document at `/api/v1/openapi` |
| The simulator's own API | <http://127.0.0.1:8702/api/v1/transfers> |
| Grafana, after `make obs-up` | <http://127.0.0.1:8703> |

In the panel, sign in as `demo@example.com`, `admin@example.com`, `operator@example.com` or `viewer@example.com`; the password is
`password`. They are synthetic sample accounts: outside the local stack, the local cluster and the tests, the API refuses to start
while they exist ([ADR 160](adr/0160-example-secrets-stop-the-start-outside-the-local-stack.md)).

[A walk through the panel](panel.md) goes through it, group by group.

## What the demo data has

Its four people are written into the database; the rest goes through the API and the simulator's, from a container that ends when it
is done. All of it is synthetic, and the rates are examples.

- **Demo Marketplace SAS** has three reconciled days: the first with no difference; the second with one difference of each kind put
  by the simulator (the amount mismatch resolved, the duplicate waiting for its approval, the rest open); and the third, whose late
  line closed its difference on its own.
- One of its payouts is left requested, so that its batch can be closed from the panel (the worker also cuts it at the cutoff,
  and `make demo` does not request it again once it is cut).
- Its webhook destination points at the simulator's test receiver, and is subscribed to every type of event offered to webhooks
  when it was created: a destination keeps the types it was created with, and `make demo` finds it again by its address.
- It has a read-only API token, `demo-backoffice`, whose secret was never kept.
- Both demo organizations end with their invariants evaluated.

## Operating it

Each of these commands also takes `ON=cluster`, to run on the [local cluster](operations/cluster.md); there, `make projection-rebuild`
asks first for its worker to be scaled to one replica.

**The events** ([the catalogue](events/README.md)):

- `make events` shows the consumers and the movements projection;
- `make projection-rebuild` rebuilds the projection from the start of its topic, and `make projection-fingerprint` prints its
  fingerprint;
- `make reprocess-failed CONSUMER=webhooks` (or `movements-projection`, or `reconciliation-movements`) applies once what a
  consumer's failed topic holds;
- `make drill-on CONSUMER=...` makes a consumer refuse events on purpose, on the local stack and on the local cluster only, and
  `make drill-off CONSUMER=...` ends it.

**The seals:** `make seals` shows what waits for a seal. `make seals-verify` recomputes every chain (`ORGANIZATION=<id>` for one),
prints the first seal of each that does not match and what changed, is missing or is extra, and ends with an error if anything does
not match.

**The invariants:** `make invariants` evaluates every organization of the database (`ORGANIZATION=<id>` for one), prints the rules
that fail or cannot be evaluated now with their numbers, and ends with an error if a rule fails ([invariants](invariants.md)).
