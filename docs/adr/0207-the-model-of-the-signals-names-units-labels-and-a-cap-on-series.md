# 207. The model of the signals: names, units, labels and a cap on series

[Español](../es/adr/0207-the-model-of-the-signals-names-units-labels-and-a-cap-on-series.md)

- Status: accepted; amends [ADR 143](0143-the-full-stack-under-test-is-a-compose-profile.md); amended by [ADR 232](0232-the-signals-name-the-version-that-emits-them.md)
- Date: 2026-12-04

## Context

The services already emitted many signals, each module through a metrics class of its own, besides the libraries'
instruments (ADR 9). Read from the code, they named 189 instruments: 165 of the product (143 of the ledger's services, 22
of the simulated rail and bank) and 24 of the libraries (the JVM, the HTTP server and clients, JDBC, the connection
pools, Kafka's template, the scheduled tasks, the logging). Of them, 88 were counters, 35 gauges, 16 timers and
distribution summaries, and 50 observations, each a timer and a span; the logs carried 74 fields. Nothing read them: no
dashboard, no alert, and not the panel, whose health screen reads the database. One counter was read by a test.

Their labels were chosen metric by metric, with no written list, and nothing counted them. A label that took a value
per customer or per payment would have grown the series without bound, carried a customer's data into the operator's
store, and been noticed only when that store slowed down; the calls to the simulated bank already named a file's
identifier in their address.

What an operator lacked, for four questions:

- **Can money move?** The requests' timer counted and summed, with no buckets: nothing said how many answered within a
  time, and nothing singled out the operations that move money.
- **Do the events arrive in time?** The outbox's oldest event and each consumer's lag were measured, not the delay
  between a fact and its effect.
- **Is what runs by itself up to date?** Each job wrote its last run to the database, and only the panel judged it; no
  signal said it.
- **What does the product depend on, and how is it?** The pools, Kafka's clients and the calls to the rail and the bank
  were measured; PostgreSQL, Kafka and the web server emit only their logs.

## Considered options

1. Keep the names and labels as each module chose them, and write them down.
2. One model for every signal: OpenTelemetry's names and units, a closed list of labels with a bound on each, a list of
   what is never a label, and a cap on the series, all checked against what the stack under test exports.
3. Name the metrics in Prometheus's own form in the code, units and suffixes in the names.

## Decision

Option 2. The catalogue of signals ([signals](../operations/signals.md)) holds the model's lists.

- **Names and units.** An instrument is named with dots: under `ledger.` in the ledger's services, under `rail.` and
  `bank.` in the simulator; the libraries' keep their names (`http.server.request.duration`, `jvm.*`, `hikaricp.*`,
  `jdbc.query`, `tasks.scheduled.execution`, `spring.kafka.template`). Its unit is declared on the instrument, never in
  its name: seconds for every duration (`base-time-unit: seconds`), bytes for sizes. Prometheus adds the suffixes. The
  observations follow OpenTelemetry's semantic conventions (`management.observations.conventions: open-telemetry`).
- **The resource.** Every series carries `service.name`, `service.namespace`, `service.instance.id` (the container's or
  the pod's host name, so that two replicas never write the same series) and `deployment.environment.name`. Prometheus
  makes these four labels, and no other attribute of the resource.
- **Labels.** A label is allowed when its values come from a closed list the code holds: an enumeration, a route or an
  address template, a constant list of names. The catalogue names each label with the most values it may take on one
  metric. Never a label: anything that identifies a customer or what is theirs (ADR 208), that is an organization, a
  user, a person's name, document, phone or address, an account, a wallet, a payment, an entry, a key or an
  idempotency key; nor an amount, a path or a whole address, free text, an exception's message, or a time.
- **Buckets** only where an objective reads them (ADR 209): the requests of the eleven operations that move money, from
  0.05 s to 5 s, and the delay of an event's delivery, from 1 s to 300 s. Every other timer exports its count, its sum
  and its maximum.
- **Addresses as templates.** An outgoing call is made with its address template and its values, so that the client's
  measurement names the template (`/bank/v1/outbox/{fileId}`), never a file's identifier.
- **A cap on series**: 2,500 at once for one process, 12,000 for the whole stack under test. After one whole run on the
  development machine, chaos included, the stack under test had exported 3,544 series, 3,502 of them still at its end
  from six processes, the most from one 931. `SignalsTest` counts them after every other test of the stack, and
  fails when a process or the stack passes its cap; when a label is not in the catalogue, or takes on one metric more
  values than the catalogue allows; when a metric exported is not in the catalogue; or when one the catalogue names was
  never exported, unless the catalogue says it appears only on its first event, and then the code must still name it.

Option 1 leaves the series to grow unseen. Option 3 ties the code to one store and to its suffixes.

## Consequences

- A label that could grow with the business fails the check of the stack under test before it reaches an operator's
  store, and the cap holds for any number of organizations (ADR 208).
- A new instrument or label needs its row in the catalogue, or the check fails; a row whose signal the code no longer
  emits fails it too.
- Some bounds of the catalogue are estimates, for sets the code does not close (exception classes, status codes, the
  JVM's collectors); the catalogue says which.
- The check counts what one run exported. That it found no label beyond its bound says that run's values kept to the
  catalogue, not that no other run could produce more.
