# 211. Dashboards as code

[Español](../es/adr/0211-dashboards-as-code.md)

- Status: accepted; amends [ADR 143](0143-the-full-stack-under-test-is-a-compose-profile.md)
- Date: 2026-12-04

## Context

Whoever operates the product needs to see in one screen whether it is healthy, and where it broke when it is not.
Dashboards built by hand in Grafana's screen live in its database: they are lost with the container, differ between
machines, and nobody reviews them. A panel can also show nothing for months because the query names a metric that was
renamed, and nobody notices until the day it is needed.

## Considered options

1. Build them in Grafana and export them now and then.
2. Write them as JSON in the repository, provisioned by Grafana at its start, read-only, and checked mechanically
   against a running stack.
3. Generate them from code (a library of panels).

## Decision

Option 2. Six dashboards in `deploy/observability/grafana/dashboards`, in Grafana's folder *Payments ledger*, each
answering one question:

| Dashboard | Its question |
|---|---|
| Ledger overview | Is it healthy? The objectives, the budget left and how fast it burns, the alerts firing, the worst state of each part. |
| Money path | Do the operations that move money work, and are they quick? By route and status, with their latency and exemplars. |
| Events | Do the facts reach their readers? The outbox, Kafka as the consumers see it, each consumer's lag, retries, failures and delay, the projection. |
| Background work | Does the work that runs by itself run and keep up? Each job's state, what waits and for how long, the invariants. |
| Dependencies | How are the database and Kafka? The pools, the statements, the calls to the simulated rail and bank. |
| Processes | How is each process? Memory, garbage collection, processor, threads, files and logs, by service and instance. |

Grafana provisions them from the files when it starts, with no step by hand, and allows no change to be saved: a
person may explore and change a panel on the screen, and the change is gone with the page. The repository is the only
copy. The overview is Grafana's home.

`deploy/test/dashboards.mjs` is the mechanical check, run by `make test-stack` after the stack's tests and by `make
test-dashboards` after the demo's load, against the stack's own observability container: every dashboard is served;
every panel has a title, a description and a unit; every query parses in Prometheus, names only metrics, labels and
values of a label that Prometheus has, and answers with data through Grafana. Right after the demo's load a series
appears only at its service's next export, a rate only after two, and a recording at Prometheus's next evaluation: the
check asks again every five seconds until each query holds, for at most three minutes, and then fails naming what did
not arrive. It looks at no picture.

Option 1 drifts from the repository at the first edit. Option 3 adds a tool and a language for six files.

## Consequences

- A metric renamed in the code fails the check of the panels that read it, in the same change.
- A panel whose data comes only during a fault (the alerts firing, a failed event) counts it with `or vector(0)`, so it
  shows zero, not "no data", on a healthy stack; the check still requires the metric's name and labels to exist.
- The dashboards read Prometheus only; traces and logs are reached from them through exemplars and Grafana's Explore.
