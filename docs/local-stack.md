# The local stack

[Español](es/local-stack.md)

The whole product on one machine, for whoever wants to run it: the API, the worker, the panel, the simulator of the rail and the bank,
PostgreSQL and Kafka, each in a container. You need Docker with Compose, and `make`.

`make demo` builds and starts the stack and loads the demo data, and is safe to repeat; `make down` stops everything. The other
commands, [the observability's](commands.md#watch-it) among them, are in [their group](commands.md#run-it-on-this-machine). The
product also runs on a [local Kubernetes cluster](operations/cluster.md).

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
- Its words are English. The captures in Spanish write them in Spanish, on a stack of their own
  ([ADR 284](adr/0284-the-demo-data-and-the-captures-in-each-language.md)).

## Operating it

The operations of the events, the seals and the invariants are in [their group](commands.md#operate-it); each also runs
on the [local cluster](operations/cluster.md#step-by-step) with `ON=cluster`, and
[the catalogue of events](events/README.md#consumers) says what the operations of the events do. `make seals-verify`
prints the first seal of each chain that does not match, and what changed, is missing or is extra; `make invariants`
prints the rules that fail or cannot be evaluated now, with their numbers ([invariants](invariants.md)).
