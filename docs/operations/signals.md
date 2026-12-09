# Signals

This page lists every signal the three services emit (ledger-api, ledger-worker and rail-simulator): their metrics, the spans of their traces and their log records. It also lists the labels the metrics carry and who reads each one.

The services always write their logs as JSON to standard output. They always carry the trace context across HTTP, the outbox and Kafka. Metrics, traces and log records leave the services over OTLP only while their export is on (ADR 210). `make obs-up` sets `LEDGER_TELEMETRY`, which compose passes to the services as `TELEMETRY_EXPORT_ENABLED`, the switch `ledger.telemetry.export-enabled`. With it off, no metric is pushed, no span is recorded and no log record is converted for an exporter. While it is on, metrics are pushed every 15 seconds (`TELEMETRY_METRICS_STEP`), with time in seconds.

Names and units follow OpenTelemetry's conventions (ADR 207). An instrument is named with dots and declares its unit separately. Prometheus, which stores the metrics, changes the name:

- it turns the dots into underscores;
- it adds the unit as a suffix, unless the name already holds the unit's word;
- it adds `_total` to counters.

So `jvm.memory.used` is `jvm_memory_used_bytes`, and `ledger.events.outbox.published` is `ledger_events_outbox_published_total`. A timer such as `hikaricp.connections.acquire` becomes `hikaricp_connections_acquire_seconds_bucket`, `_count` and `_sum`, with its recent maximum in `hikaricp_connections_acquire_max_seconds`. The tables below give each instrument's name as the code registers it, and each label as Prometheus shows it.

The panel's health screen does not read these metrics: it reads the database. The gauge `ledger.health.state` exports the same states, from the same computation (ADR 218).

## Labels

This table lists every label key a metric of the services may carry. At most is the largest number of distinct values the code allows the label on any one metric; for a resource label, it is what one Prometheus holds. Some sets are open in principle, such as exception names, status codes and the JVM's collectors. For those, At most is an estimate, and the row says so. The resource labels are on every series of every metric.

| Label | At most | What it holds |
|---|---|---|
| `account` | 3 | On the reconciliation's adjustments: the account on the other side of the rail's clearing account: unidentified_rail_funds, reconciliation_adjustments or other. Never a wallet or a customer's account. |
| `action` | 4 | On jvm.gc.pause: what the pause did, as the JVM names it (end of minor GC, end of major GC and the like). An estimate for the collectors the JVM may pick. |
| `answer` | 3 | On ledger.payouts.bank.answers: what the bank said about a transaction of its file. |
| `area` | 1 | On jvm.memory.usage.after.gc: the memory area, always heap. |
| `cause` | 15 | On jvm.gc.pause: why the collector paused, as the JVM names it. An estimate for the collectors the JVM may pick. |
| `channel` | 3 | On rail.transfers.received: how the payer ordered the transfer: by key, by static QR or by dynamic QR. |
| `client_name` | 3 | On http.client.requests: the host an outgoing call went to. The API and the worker call the simulator, and the simulator calls the API. |
| `code_function` | 15 | On tasks.scheduled.execution: the scheduled method: purge, evaluate, measure, foldPending, expireDue, sealWaiting, settleUnfinished, resolveAwaiting, resolvePending, exchange, cutoff, readMailboxes, reconcile, sendDue or sweep. |
| `code_namespace` | 18 | On tasks.scheduled.execution: the class of the scheduled method: the 17 job classes of the worker and the simulator's DeadlineSweeper. |
| `compiler` | 1 | On jvm.compilation.time: the JIT compiler's name. |
| `concept` | 3 | On the pricing's charges: what a charge is: the fee, the VAT on the fee or a withholding. |
| `consumer` | 3 | The event consumer: movements-projection, webhooks or reconciliation-movements. |
| `copy` | 2 | On rail.settlement.files.published: first, or repeated for the second copy of a file published twice. |
| `credential` | 4 | On ledger.identity.requests: what a request carried: session, token, token_invalid or none. |
| `currency` | 2 | The currency: COP or USD. |
| `cutoff` | 2 | On the payout batches: how the batch was cut: scheduled, by the worker, or manual, at once by a member. |
| `deployment_environment_name` | 1 | Resource attribute deployment.environment.name, on every series: the stack's environment, from ledger.environment (unnamed when unset). One per stack. |
| `entry_kind` | 11 | The kind of a journal entry: manual, reversal, hold_capture, incoming_payment, payment_return, payout_request, payout_cancellation, payout_settlement, payout_rejection, payout_return or reconciliation_adjustment. |
| `error` | 20 | On the timers of observations: none, or the simple class name of the exception that ended the operation. An estimate of the exception classes that leave an observed operation. |
| `error_type` | 20 | On http.server.request.duration: the kind of error that ended the request, or none. An estimate, as for error. |
| `exception` | 20 | On the libraries' timers (http.client.requests, spring.data.repository.invocations, tasks.scheduled.execution, spring.kafka.template): none, or the simple class name of the exception thrown. An estimate. |
| `file_type` | 2 | On ledger.payouts.bank.apply: the kind of bank file applied. |
| `format` | 2 | On the reports: which of the 2 formats the report was asked in. |
| `gc` | 3 | On jvm.gc.pause: the collector's name. An estimate for the collectors the JVM may pick. |
| `holder_kind` | 2 | On ledger.accounts.wallets.created: whose wallet it is: a customer's or a merchant's. |
| `how` | 4 | How something ended. On ledger.reconciliation.differences.closed: adjusted, late or reversed. On bank.files.published: how the simulated bank published the file. |
| `http_request_method` | 9 | On http.server.request.duration: the request's method: GET, HEAD, POST, PUT, PATCH, DELETE, OPTIONS, TRACE, or _OTHER for any other. |
| `http_response_status_code` | 25 | On http.server.request.duration: the status the service answered. An estimate of the statuses the handlers and the error mapping produce. |
| `http_route` | 162 | On http.server.request.duration: the route template that matched, never the path. It is one of: the 106 paths of the API document (docs/api/openapi.json, under /api/v1 and /rail/v1); the 2 routes that serve that document; the simulator's 49; /error. When no template matched, it is NOT_FOUND, REDIRECTION, root or UNKNOWN, except for a POST to one of the 11 operations that move money, which keeps that operation's route (TelemetryConfiguration). |
| `id` | 3 | On jvm.buffer.count, jvm.buffer.memory.used and jvm.buffer.total.capacity: the buffer pool: direct, mapped, or mapped non-volatile memory. |
| `instance` | 50 | Set by Prometheus from service.instance.id, on every series. Each process of each service is one value. Restarts in a cluster add new values until the retention drops them. |
| `invariant` | 9 | The ledger's invariant: entries-balance, balances-match-lines, held-matches-holds, available-not-negative, one-event-per-fact, projection-matches-ledger, operations-have-entries, reconciliation-explained or seal-chain-verifies. |
| `jdbc_datasource_driver` | 1 | On jdbc.query: the JDBC driver, PostgreSQL's. |
| `jdbc_datasource_name` | 3 | On jdbc.query: the data source's name, one per service. |
| `jdbc_datasource_pool` | 3 | On jdbc.query: the connection pool's name, one per service. |
| `job` | 3 | Set by Prometheus from service.namespace and service.name, on every series: payments-ledger/ledger-api, payments-ledger/ledger-worker or payments-ledger/rail-simulator. |
| `jvm_memory_pool_name` | 8 | On jvm.memory.committed, jvm.memory.limit, jvm.memory.used and jvm.memory.used_after_last_gc: the memory pool. That is the collector's heap pools, the metaspace, the compressed class space or a segment of the code cache. |
| `jvm_memory_type` | 2 | On the same jvm.memory instruments: heap or non_heap. |
| `jvm_thread_state` | 6 | On jvm.thread.count: new, runnable, blocked, waiting, timed_waiting or terminated. |
| `key_type` | 5 | On ledger.payments.keys: the type of an instant-payment key. |
| `kind` | 6 | A kind from a closed list. The fault on rail.faults.applied and bank.faults.applied. The difference on rail.settlement.differences. The limit on ledger.identity.requests.limited: session, token or origin. |
| `le` | 8 | Prometheus's bucket bound, on the bucket series of timers and histograms. It is +Inf alone, with two exceptions. http.server.request.duration on the 11 operations that move money has 0.05, 0.1, 0.25, 0.5, 1, 2.5, 5 and +Inf. ledger.events.delivery.delay has 1, 5, 10, 30, 60, 300 and +Inf. |
| `level` | 5 | On logback.events: trace, debug, info, warn or error. |
| `main_application_class` | 3 | On application.ready.time and application.started.time: the service's main class. |
| `manual` | 2 | On ledger.webhooks.attempts: true when a person asked for the attempt, false when the schedule made it. |
| `message` | 3 | On ledger.payments.rail.messages.repeated: which of the rail's messages came again. |
| `method` | 50 | On spring.data.repository.invocations: the repository method's name, an estimate for the methods of its 6 repositories. On http.client.requests: the HTTP method. |
| `name` | 13 | On ledger.health.state: the part's name. Today there are 13: outbox, the 3 consumers, the movements projection and 8 jobs (balance-folding, hold-expiry, sealing, invariant-evaluation, payment-resolution, payout-batches, reconciliation-mailbox, webhook-delivery). On spring.kafka.template: the template's bean name. On jdbc.connections: the data source's name. |
| `operation` | 3 | The operation a count is about, from a closed list. On ledger.holds.rejected: place, capture or release. Also on ledger.payments.rail.status.queries, rail.directory.keys and rail.faults.applied. |
| `origin` | 4 | Where something came from. On ledger.accounts.created: system, custom or wallet. On ledger.holds.created and ledger.holds.resolved: what placed the hold. |
| `outcome` | 9 | How an operation ended, from each metric's closed list. The longest list is that of ledger.reports.served: served, invalid-parameter, statement-account-required, account-not-found, wallet-not-found, report-period-too-long, report-too-many-rows, permission-denied, wallet-not-a-merchant. On the libraries' timers it is SUCCESS, CLIENT_ERROR, SERVER_ERROR, REDIRECTION, INFORMATIONAL, ERROR or UNKNOWN. |
| `part` | 4 | On ledger.health.state: outbox, consumer, projection or job. |
| `path` | 1 | On disk.free and disk.total: the directory whose disk is measured, the process's working directory. |
| `pool` | 3 | On the hikaricp instruments: the connection pool, named after its service (ledger-api, ledger-worker, rail-simulator). On jvm.memory.usage.after.gc: long-lived. |
| `pricing_setting` | 7 | On ledger.pricing.change: which pricing setting changed. |
| `reason` | 15 | Why something was refused, rejected, returned, revoked or disabled. Each metric has its own closed list of codes, of 15 at most. Never free text. |
| `report` | 3 | On the reports: statement, trial_balance or merchant_settlement. |
| `repository` | 6 | On spring.data.repository.invocations: the repository interface. |
| `result` | 2 | On spring.kafka.template: success or failure. On ledger.seals.verifications: whether the chain of seals verified. |
| `route` | 23 | On ledger.idempotency.requests: the method and route template of a write that accepts an Idempotency-Key (23 of them). Never its path. |
| `runtime` | 1 | On jvm.info: the Java runtime's name. |
| `sealed_by` | 3 | On ledger.seals.created: what asked for the seal, from a closed list of 3. |
| `service_instance_id` | 50 | Resource attribute service.instance.id, on every series: the process's host name (its container's or its pod's), or a random identifier when it has none. Each process of each service is one value. Restarts in a cluster add new values until the retention drops them. |
| `service_name` | 3 | Resource attribute service.name, on every series: ledger-api, ledger-worker or rail-simulator. |
| `service_namespace` | 1 | Resource attribute service.namespace, on every series: payments-ledger. |
| `service_version` | 4 | Resource attribute service.version, on every series: the commit the service's image was built from (unknown when the image was built without one). One value per process, so it adds no series of its own. Two run at once only during a change of version, the one serving and the one waiting (ADR 232), and each change adds a value that stays until the retention drops it: four is what the rehearsal of the changes of version (make test-versions) leaves in one Prometheus, its first version and three new ones. |
| `setting` | 7 | On ledger.pricing.changes: which pricing setting changed. |
| `state` | 4 | On spring.data.repository.invocations: the invocation's state. On ledger.payouts.bank.status.queries: what the bank said about a batch. |
| `status` | 20 | On http.client.requests: the answer's status code, or CLIENT_ERROR or IO_ERROR when there was none (20 is an estimate). On ledger.payouts.steps: the payout's status. On ledger.invariants.results: holds, not_evaluable or fails. |
| `telemetry_sdk_language` | 1 | Resource attribute on target_info only: the language of the library that exports the metrics. |
| `telemetry_sdk_name` | 1 | Resource attribute on target_info only: the name of the library that exports the metrics. |
| `telemetry_sdk_version` | 1 | Resource attribute on target_info only: the version of the library that exports the metrics. |
| `topic` | 16 | The Kafka topic. On the outbox's counters: one of the 6 topics of facts (ledger.movements.v1 and its siblings for holds, payments, payouts, reconciliation and seals). On ledger.events.consumed: the 4 topics of facts the consumers read, plus each consumer's retry topics (ledger.{consumer}.retry.1 to 3) and failed topic (ledger.{consumer}.failed). |
| `trigger` | 3 | On the invariants' evaluations: what started one: request, job or command. |
| `type` | 34 | A type from a closed list. On ledger.events.outbox.written: the event type (34). On the reconciliation's differences: the difference type. On ledger.payouts.bank.files.received and bank.files.published: the file type. |
| `uri` | 14 | On http.client.requests: the URI template of the outgoing call, never the expanded address. There are 5 for the rail's directory and returns, 5 for the bank, 2 for the settlement mailbox and 2 for the simulator's deliveries to participants. |
| `url_scheme` | 2 | On http.server.request.duration: http or https. |
| `vendor` | 1 | On jvm.info: the Java runtime's vendor. |
| `version` | 1 | On jvm.info: the Java runtime's version. |

## Never a label

No metric label ever holds a value that identifies a customer or anything of theirs (ADR 208). No span attribute holds an address that does either (ADR 215). Such a label would make a new series for every value and grow without bound. It would also copy personal and financial data into a store kept for operations. These are never labels:

- an organization: its identifier or its name;
- a user or a member: their identifier, name or e-mail address;
- a person: a name, a phone number, a birth date;
- a document: an identity or tax document's number, or a settlement file's name;
- an account number: a bank account's, or the identifier of a ledger account;
- a payment: the identifier of a payment, refund, return or payout, or its end-to-end reference;
- an entry: the identifier of a journal entry or of one of its lines;
- a wallet: its identifier or its holder;
- a key: a payment key, which is a document number, a mobile number, an e-mail address, an alphanumeric identifier or a merchant code, or an Idempotency-Key;
- a URL with identifiers in it: a route is a template (/api/v1/payments/{paymentId}/refunds), never a path;
- a token: an API token, a session, a secret or a signature.

Amounts are never labels either: they are counted as values. Apart from the resource labels and the rows whose bound is an estimate, a label takes its values from a closed list, such as an enumeration, the route templates or class names. A new label, or a longer list, gets its bound written in the table above.

## Metrics

There is one row per instrument:

- Type is counter, gauge, timer or histogram.
- Unit is the declared unit: s, By, {event} or 1. It is — when the instrument has none, or has one outside that list (see the notes below the table).
- Labels lists the instrument's own labels. The resource labels are on every series and are not repeated: service_name, service_namespace, service_instance_id, service_version, deployment_environment_name, job and instance.
- Emitted by names the class or the library that registers the instrument, and says which services emit it.
- Read by names the objectives and alerts that read the instrument, says dashboards when one does (listed below the table), or says nobody.

| Metric | Type | Unit | Labels | Emitted by | Read by |
|---|---|---|---|---|---|
| `application.ready.time` | gauge | s | `main_application_class` | Spring Boot's startup metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `application.started.time` | gauge | s | `main_application_class` | Spring Boot's startup metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `bank.days.closed` | counter | — | — | BankMetrics, rail-simulator (appears on its first event) | nobody |
| `bank.deposits` | counter | — | — | BankMetrics, rail-simulator (appears on its first event) | nobody |
| `bank.faults.applied` | counter | — | `kind` | BankMetrics, rail-simulator (appears on its first event) | nobody |
| `bank.files.published` | counter | — | `how`, `type` | BankMetrics, rail-simulator (appears on its first event) | nobody |
| `bank.files.received` | counter | — | `outcome` | BankMetrics, rail-simulator (appears on its first event) | nobody |
| `bank.messages.refused` | counter | — | `reason` | BankMetrics, rail-simulator (appears on its first event) | nobody |
| `bank.transactions.decided` | counter | — | `outcome`, `reason` | BankMetrics, rail-simulator (appears on its first event) | nobody |
| `bank.transactions.returned` | counter | — | `reason` | BankMetrics, rail-simulator (appears on its first event) | nobody |
| `disk.free` | gauge | By | `path` | Spring Boot's disk space metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `disk.total` | gauge | By | `path` | Spring Boot's disk space metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `hikaricp.connections` | gauge | — | `pool` | HikariCP's pool metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `hikaricp.connections.acquire` | timer | s | `pool`, `le` | HikariCP's pool metrics, ledger-api, ledger-worker and rail-simulator | dashboards |
| `hikaricp.connections.active` | gauge | — | `pool` | HikariCP's pool metrics, ledger-api, ledger-worker and rail-simulator | dashboards |
| `hikaricp.connections.creation` | timer | s | `pool`, `le` | HikariCP's pool metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `hikaricp.connections.idle` | gauge | — | `pool` | HikariCP's pool metrics, ledger-api, ledger-worker and rail-simulator | dashboards |
| `hikaricp.connections.max` | gauge | — | `pool` | HikariCP's pool metrics, ledger-api, ledger-worker and rail-simulator | dashboards |
| `hikaricp.connections.min` | gauge | — | `pool` | HikariCP's pool metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `hikaricp.connections.pending` | gauge | — | `pool` | HikariCP's pool metrics, ledger-api, ledger-worker and rail-simulator | DatabaseConnectionsExhausted, dashboards |
| `hikaricp.connections.timeout` | counter | — | `pool` | HikariCP's pool metrics, ledger-api, ledger-worker and rail-simulator | dashboards |
| `hikaricp.connections.usage` | timer | s | `pool`, `le` | HikariCP's pool metrics, ledger-api, ledger-worker and rail-simulator | dashboards |
| `http.client.requests` | timer | s | `client_name`, `error`, `exception`, `method`, `outcome`, `status`, `uri`, `le` | Spring's RestClient observations. In ledger-api and ledger-worker: SimulatorRail, SimulatorBank and SimulatorSettlementFiles. In rail-simulator: ParticipantClient. (appears on its first event) | dashboards |
| `http.server.request.duration` | timer | s | `error`, `error_type`, `http_request_method`, `http_response_status_code`, `http_route`, `outcome`, `url_scheme`, `le` | Spring MVC's server observations under the OpenTelemetry conventions, ledger-api and rail-simulator. Buckets only for the 11 operations that move money (MoneyOperations, TelemetryConfiguration). (appears on its first event) | money-availability, money-latency, MoneyAvailabilityBudgetFastBurn, MoneyAvailabilityBudgetSlowBurn, MoneyLatencyBudgetFastBurn, MoneyLatencyBudgetSlowBurn, dashboards |
| `jdbc.connections.active` | gauge | — | `name` | Spring Boot's data source metrics, only in a service whose pool was open when the metrics were bound | nobody |
| `jdbc.connections.idle` | gauge | — | `name` | Spring Boot's data source metrics, only in a service whose pool was open when the metrics were bound | nobody |
| `jdbc.connections.max` | gauge | — | `name` | Spring Boot's data source metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jdbc.connections.min` | gauge | — | `name` | Spring Boot's data source metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jdbc.query` | timer | s | `error`, `jdbc_datasource_driver`, `jdbc_datasource_name`, `jdbc_datasource_pool`, `le` | datasource-micrometer's query observations, ledger-api, ledger-worker and rail-simulator. Only statements inside a trace (TelemetryConfiguration). | dashboards |
| `jvm.buffer.count` | gauge | — | `id` | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jvm.buffer.memory.used` | gauge | By | `id` | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jvm.buffer.total.capacity` | gauge | By | `id` | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jvm.class.count` | gauge | — | — | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jvm.class.loaded` | counter | — | — | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jvm.class.unloaded` | counter | — | — | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jvm.compilation.time` | counter | — | `compiler` | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jvm.cpu.count` | gauge | — | — | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jvm.cpu.recent_utilization` | gauge | 1 | — | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | dashboards |
| `jvm.cpu.time` | counter | — | — | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jvm.gc.live.data.size` | gauge | By | — | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jvm.gc.max.data.size` | gauge | By | — | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jvm.gc.memory.allocated` | counter | By | — | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jvm.gc.memory.promoted` | counter | By | — | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jvm.gc.overhead` | gauge | 1 | — | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jvm.gc.pause` | timer | s | `action`, `cause`, `gc`, `le` | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | dashboards |
| `jvm.info` | gauge | — | `runtime`, `vendor`, `version` | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jvm.memory.committed` | gauge | By | `jvm_memory_pool_name`, `jvm_memory_type` | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | dashboards |
| `jvm.memory.limit` | gauge | By | `jvm_memory_pool_name`, `jvm_memory_type` | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | dashboards |
| `jvm.memory.usage.after.gc` | gauge | 1 | `area`, `pool` | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jvm.memory.used` | gauge | By | `jvm_memory_pool_name`, `jvm_memory_type` | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | dashboards |
| `jvm.memory.used_after_last_gc` | gauge | By | `jvm_memory_pool_name`, `jvm_memory_type` | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jvm.thread.count` | gauge | — | `jvm_thread_state` | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jvm.threads.daemon` | gauge | — | — | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jvm.threads.live` | gauge | — | — | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | dashboards |
| `jvm.threads.peak` | gauge | — | — | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `jvm.threads.started` | counter | — | — | Micrometer's JVM metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `ledger.accounts.chart.upgrade` | timer | s | `error`, `le` | ChartUpgrader, ledger-api, at each start, then every minute (ADR 236) | nobody |
| `ledger.accounts.created` | counter | — | `origin` | AccountsMetrics, ledger-api (appears on its first event) | nobody |
| `ledger.accounts.wallets.created` | counter | — | `currency`, `holder_kind` | AccountsMetrics, ledger-api (appears on its first event) | nobody |
| `ledger.balances.deltas.folded` | counter | — | — | BalanceFolder, ledger-worker | dashboards |
| `ledger.balances.deltas.oldest.age` | gauge | s | — | BalanceFolder, ledger-worker | dashboards |
| `ledger.balances.deltas.pending` | gauge | — | — | BalanceFolder, ledger-worker | dashboards |
| `ledger.balances.fold` | timer | s | `error`, `le` | BalanceFolder, ledger-worker | nobody |
| `ledger.balances.folding.stopped` | gauge | — | — | BalanceFolder, ledger-worker | dashboards |
| `ledger.entries.lines.recorded` | counter | — | `entry_kind` | LedgerMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.entries.record` | timer | s | `entry_kind`, `error`, `le` | PostingService, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.entries.recorded` | counter | — | `entry_kind` | LedgerMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.entries.rejected` | counter | — | `reason` | LedgerMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.events.consumed` | counter | — | `consumer`, `outcome`, `topic` | EventProcessor, ledger-worker (appears on its first event) | nobody |
| `ledger.events.consumer.failed` | gauge | — | `consumer` | LagMonitor, ledger-worker | ConsumerRefusingEvents, dashboards |
| `ledger.events.consumer.lag` | gauge | — | `consumer` | LagMonitor, ledger-worker | dashboards |
| `ledger.events.consumer.retrying` | gauge | — | `consumer` | LagMonitor, ledger-worker | dashboards |
| `ledger.events.delivery.delay` | timer | s | `consumer`, `le` | EventProcessor, ledger-worker. Not recorded during a rebuild. (appears on its first event) | event-delivery, EventDeliveryBudgetFastBurn, EventDeliveryBudgetSlowBurn, dashboards |
| `ledger.events.outbox.lanes.stopped` | gauge | — | — | OutboxRelay, ledger-api | OutboxLaneStopped, dashboards |
| `ledger.events.outbox.oldest.age` | gauge | s | — | OutboxRelay, ledger-api | dashboards |
| `ledger.events.outbox.pending` | gauge | — | — | OutboxRelay, ledger-api | dashboards |
| `ledger.events.outbox.published` | counter | — | `topic` | OutboxRelay, ledger-api (appears on its first event) | nobody |
| `ledger.events.outbox.purge` | timer | s | `error`, `le` | OutboxPurge, ledger-worker | nobody |
| `ledger.events.outbox.purged` | counter | — | — | OutboxPurge, ledger-worker | nobody |
| `ledger.events.outbox.republished` | counter | — | `topic` | OutboxRelay, ledger-api (appears on its first event) | nobody |
| `ledger.events.outbox.written` | counter | — | `topic`, `type` | Outbox, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.health.state` | gauge | — | `name`, `part` | HealthMetrics, from SystemHealth's computation, ledger-api, only while export is on | event-backlog, background-work, SealsNotAdvancing, ReconciliationNotRunning, EventBacklogBudgetFastBurn, EventBacklogBudgetSlowBurn, BackgroundWorkBudgetFastBurn, BackgroundWorkBudgetSlowBurn, dashboards |
| `ledger.holds.capture` | timer | s | `error`, `le` | HoldingService, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.holds.created` | counter | — | `currency`, `origin` | LedgerMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.holds.expire` | timer | s | `error`, `le` | HoldExpirer, ledger-worker | nobody |
| `ledger.holds.expiry.oldest.age` | gauge | s | — | HoldExpirer, ledger-worker | dashboards |
| `ledger.holds.expiry.pending` | gauge | — | — | HoldExpirer, ledger-worker | dashboards |
| `ledger.holds.place` | timer | s | `error`, `le` | HoldingService, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.holds.rejected` | counter | — | `operation`, `reason` | LedgerMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.holds.release` | timer | s | `error`, `le` | HoldingService, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.holds.resolved` | counter | — | `origin`, `outcome` | LedgerMetrics and HoldExpirer, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.idempotency.keys.purged` | counter | — | — | IdempotencyKeyPurge, ledger-worker | nobody |
| `ledger.idempotency.purge` | timer | s | `error`, `le` | IdempotencyKeyPurge, ledger-worker | nobody |
| `ledger.idempotency.requests` | counter | — | `outcome`, `route` | Idempotency, ledger-api (appears on its first event) | nobody |
| `ledger.identity.password.changes` | counter | — | `outcome` | MeController, ledger-api | nobody |
| `ledger.identity.registrations` | counter | — | `outcome` | AuthController, ledger-api | nobody |
| `ledger.identity.requests` | counter | — | `credential` | CredentialAuthenticationFilter, ledger-api (appears on its first event) | nobody |
| `ledger.identity.requests.limited` | counter | — | `kind` | RequestLimitFilter, ledger-api (appears on its first event) | nobody |
| `ledger.identity.sessions.purge` | timer | s | `error`, `le` | SessionPurge, ledger-worker | nobody |
| `ledger.identity.sessions.purged` | counter | — | — | SessionPurge, ledger-worker | nobody |
| `ledger.identity.sign.ins` | counter | — | `outcome` | AuthController, ledger-api | nobody |
| `ledger.identity.tokens.created` | counter | — | — | ApiTokenService, ledger-api (appears on its first event) | nobody |
| `ledger.identity.tokens.refused` | counter | — | `reason` | ApiTokenService, ledger-api (appears on its first event) | nobody |
| `ledger.identity.tokens.rejected` | counter | — | `reason` | ApiTokenService, ledger-api (appears on its first event) | nobody |
| `ledger.identity.tokens.revoked` | counter | — | `reason` | ApiTokenService, ledger-api (appears on its first event) | nobody |
| `ledger.invariants.evaluate` | timer | s | `error`, `trigger`, `le` | InvariantEvaluator, in ledger-api (request) and ledger-worker (job, command) | nobody |
| `ledger.invariants.evaluations` | counter | — | `outcome`, `trigger` | InvariantEvaluator, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.invariants.failing` | gauge | — | `invariant` | InvariantJob, ledger-worker | background-work, InvariantFailing, BackgroundWorkBudgetFastBurn, BackgroundWorkBudgetSlowBurn, dashboards |
| `ledger.invariants.results` | counter | — | `invariant`, `status` | InvariantEvaluator, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.payments.incoming.answer.duration` | timer | s | `le` | PaymentsMetrics, ledger-api (appears on its first event) | nobody |
| `ledger.payments.incoming.awaiting` | gauge | — | — | PendingPaymentResolver, ledger-worker | dashboards |
| `ledger.payments.incoming.awaiting.oldest.age` | gauge | s | — | PendingPaymentResolver, ledger-worker | dashboards |
| `ledger.payments.incoming.decided` | counter | — | `outcome`, `reason` | PaymentsMetrics, ledger-api (appears on its first event) | nobody |
| `ledger.payments.incoming.entry.duration` | timer | s | `le` | PaymentsMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.payments.incoming.resolved` | counter | — | `outcome`, `reason` | PaymentsMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.payments.keys` | counter | — | `key_type`, `outcome` | PaymentsMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.payments.keys.settle` | timer | s | `error`, `le` | KeyRegistrationJanitor, ledger-worker | nobody |
| `ledger.payments.rail.messages.rejected` | counter | — | `reason` | PaymentsMetrics, ledger-api (appears on its first event) | nobody |
| `ledger.payments.rail.messages.repeated` | counter | — | `message` | PaymentsMetrics, ledger-api (appears on its first event) | nobody |
| `ledger.payments.rail.status.queries` | counter | — | `operation`, `outcome` | PaymentsMetrics, ledger-worker (appears on its first event) | nobody |
| `ledger.payments.receive` | timer | s | `error`, `le` | IncomingPaymentService, ledger-api (appears on its first event) | nobody |
| `ledger.payments.refund.send` | timer | s | `error`, `le` | PaymentRefundService, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.payments.refunds.requested` | counter | — | — | PaymentsMetrics, ledger-api (appears on its first event) | nobody |
| `ledger.payments.refunds.resolved` | counter | — | `outcome` | PaymentsMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.payments.release.holds` | counter | — | `outcome` | PaymentsMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.payments.resolve.awaiting` | timer | s | `error`, `le` | PendingPaymentResolver, ledger-worker | nobody |
| `ledger.payments.resolve.refunds` | timer | s | `error`, `le` | PendingRefundResolver, ledger-worker | nobody |
| `ledger.payments.resolve.returns` | timer | s | `error`, `le` | PendingReturnResolver, ledger-worker | nobody |
| `ledger.payments.return.send` | timer | s | `error`, `le` | PaymentReturnService, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.payments.returns.requested` | counter | — | — | PaymentsMetrics, ledger-api (appears on its first event) | nobody |
| `ledger.payments.returns.resolved` | counter | — | `outcome` | PaymentsMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.payments.settle` | timer | s | `error`, `le` | IncomingPaymentService, ledger-api (appears on its first event) | nobody |
| `ledger.payouts.answer.duration` | timer | s | `outcome`, `le` | PayoutsMetrics, ledger-worker (appears on its first event) | nobody |
| `ledger.payouts.bank.answers` | counter | — | `answer`, `outcome` | PayoutsMetrics, ledger-worker (appears on its first event) | nobody |
| `ledger.payouts.bank.apply` | timer | s | `error`, `file_type`, `le` | BankExchange, ledger-worker (appears on its first event) | nobody |
| `ledger.payouts.bank.exchange` | timer | s | `error`, `le` | BankExchangeJob, ledger-worker | dashboards |
| `ledger.payouts.bank.files.received` | counter | — | `outcome`, `type` | PayoutsMetrics, ledger-worker (appears on its first event) | nobody |
| `ledger.payouts.bank.files.retries` | counter | — | — | PayoutsMetrics, ledger-worker (appears on its first event) | nobody |
| `ledger.payouts.bank.files.sent` | counter | — | `outcome` | PayoutsMetrics, ledger-worker (appears on its first event) | nobody |
| `ledger.payouts.bank.reports.recovered` | counter | — | — | PayoutsMetrics, ledger-worker (appears on its first event) | nobody |
| `ledger.payouts.bank.status.queries` | counter | — | `state` | PayoutsMetrics, ledger-worker (appears on its first event) | nobody |
| `ledger.payouts.bank.take` | timer | s | `error`, `le` | BankExchange, ledger-worker | dashboards |
| `ledger.payouts.batch.amount` | histogram | — | `cutoff`, `le` | PayoutsMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.payouts.batch.send` | timer | s | `error`, `le` | BankExchange, ledger-worker (appears on its first event) | nobody |
| `ledger.payouts.batch.size` | histogram | — | `cutoff`, `le` | PayoutsMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.payouts.batches.cut` | timer | s | `cutoff`, `error`, `le` | BatchService, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.payouts.batches.unanswered` | gauge | — | — | PayoutsMetrics, ledger-api (registered, stays at zero) and ledger-worker (measured) | dashboards |
| `ledger.payouts.batches.unsent` | gauge | — | — | PayoutsMetrics, ledger-api (registered, stays at zero) and ledger-worker (measured) | dashboards |
| `ledger.payouts.in_transit.amount` | gauge | — | — | PayoutsMetrics, ledger-api (registered, stays at zero) and ledger-worker (measured) | nobody |
| `ledger.payouts.request` | timer | s | `error`, `le` | PayoutService, ledger-api (appears on its first event) | nobody |
| `ledger.payouts.returns.waiting` | gauge | — | — | PayoutsMetrics, ledger-api (registered, stays at zero) and ledger-worker (measured) | dashboards |
| `ledger.payouts.steps` | counter | — | `reason`, `status` | PayoutsMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.payouts.to_return.amount` | gauge | — | — | PayoutsMetrics, ledger-api (registered, stays at zero) and ledger-worker (measured) | nobody |
| `ledger.payouts.to_return.count` | gauge | — | — | PayoutsMetrics, ledger-api (registered, stays at zero) and ledger-worker (measured) | nobody |
| `ledger.pricing.change` | timer | s | `error`, `pricing_setting`, `le` | PriceService, ledger-api (appears on its first event) | nobody |
| `ledger.pricing.changes` | counter | — | `setting` | PricingMetrics, ledger-api (appears on its first event) | nobody |
| `ledger.pricing.charge` | timer | s | `error`, `le` | ChargingService, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.pricing.charges.amount` | counter | — | `concept`, `currency` | PricingMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.pricing.charges.applied` | counter | — | `concept` | PricingMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.pricing.charges.undone` | counter | — | `concept` | PricingMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.pricing.charges.undone.amount` | counter | — | `concept`, `currency` | PricingMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.pricing.fee.reduced` | counter | — | — | PricingMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.pricing.undo` | timer | s | `error`, `le` | ChargingService, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.pricing.withholdings.cut` | counter | — | — | PricingMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.projection.movements.behind` | gauge | s | — | MovementProjection, ledger-worker | dashboards |
| `ledger.projection.movements.missing` | gauge | — | — | MovementProjection, ledger-worker | dashboards |
| `ledger.projection.movements.rebuilds` | counter | — | `outcome` | MovementProjection, ledger-worker (appears on its first event) | nobody |
| `ledger.reconciliation.adjustments` | counter | — | `account` | ReconciliationMetrics, ledger-api (appears on its first event) | nobody |
| `ledger.reconciliation.adjustments.amount` | counter | — | `account` | ReconciliationMetrics, ledger-api (appears on its first event) | nobody |
| `ledger.reconciliation.approve` | timer | s | `error`, `le` | ResolutionService, ledger-api (appears on its first event) | nobody |
| `ledger.reconciliation.differences.closed` | counter | — | `how`, `type` | ReconciliationMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.reconciliation.differences.oldest.age` | gauge | s | — | ReconciliationMetrics, measured by ReconciliationMonitor, ledger-worker | dashboards |
| `ledger.reconciliation.differences.opened` | counter | — | `type` | ReconciliationMetrics, ledger-worker (appears on its first event) | nobody |
| `ledger.reconciliation.file.wait` | timer | s | `le` | ReconciliationMetrics, ledger-worker (appears on its first event) | nobody |
| `ledger.reconciliation.files` | counter | — | `outcome` | ReconciliationMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.reconciliation.files.waiting` | gauge | — | — | ReconciliationMetrics, measured by ReconciliationMonitor, ledger-worker | dashboards |
| `ledger.reconciliation.lines.matched` | counter | — | — | ReconciliationMetrics, ledger-worker (appears on its first event) | nobody |
| `ledger.reconciliation.mailbox.read` | timer | s | `error`, `le` | MailboxService, ledger-api and ledger-worker | dashboards |
| `ledger.reconciliation.mailboxes` | timer | s | `error`, `le` | ReconciliationJob, ledger-worker | nobody |
| `ledger.reconciliation.propose` | timer | s | `error`, `le` | ResolutionService, ledger-api (appears on its first event) | nobody |
| `ledger.reconciliation.reconcile` | timer | s | `error`, `le` | ReconciliationEngine, ledger-worker | nobody |
| `ledger.reconciliation.resolutions` | counter | — | `outcome` | ReconciliationMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.reconciliation.unexplained` | gauge | — | — | ReconciliationMetrics, measured by ReconciliationMonitor, ledger-worker | nobody |
| `ledger.reconciliation.unexplained.organizations` | gauge | — | — | ReconciliationMetrics, measured by ReconciliationMonitor, ledger-worker | dashboards |
| `ledger.reports.duration` | timer | s | `format`, `report`, `le` | ReportMetrics, ledger-api (appears on its first event) | nobody |
| `ledger.reports.read` | timer | s | `error`, `format`, `report`, `le` | ReportController and SettlementController, ledger-api (appears on its first event) | nobody |
| `ledger.reports.rows` | histogram | — | `format`, `report`, `le` | ReportMetrics, ledger-api (appears on its first event) | nobody |
| `ledger.reports.served` | counter | — | `format`, `outcome`, `report` | ReportMetrics, ledger-api (appears on its first event) | nobody |
| `ledger.reports.size` | histogram | By | `format`, `report`, `le` | ReportMetrics, ledger-api (appears on its first event) | nobody |
| `ledger.seals.created` | counter | — | `sealed_by` | SealService, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.seals.entries` | histogram | — | `le` | SealService, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.seals.entries.late` | counter | — | — | SealService, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.seals.entries.waiting` | gauge | — | — | SealingJob, ledger-worker | dashboards |
| `ledger.seals.entries.waiting.oldest.age` | gauge | s | — | SealingJob, ledger-worker | dashboards |
| `ledger.seals.seal` | timer | s | `error`, `le` | SealService, ledger-api and ledger-worker | nobody |
| `ledger.seals.verifications` | counter | — | `result` | SealService, ledger-api and ledger-worker (appears on its first event) | nobody |
| `ledger.seals.verify` | timer | s | `error`, `le` | SealService, ledger-api and ledger-worker | nobody |
| `ledger.webhooks.attempts` | counter | — | `manual`, `outcome` | WebhooksMetrics, ledger-worker (appears on its first event) | nobody |
| `ledger.webhooks.deliveries` | counter | — | `outcome` | WebhooksMetrics, ledger-worker (appears on its first event) | nobody |
| `ledger.webhooks.delivery.time` | timer | s | `le` | WebhooksMetrics, ledger-worker (appears on its first event) | nobody |
| `ledger.webhooks.endpoints.disabled` | counter | — | `reason` | WebhooksMetrics, ledger-api and ledger-worker (appears on its first event) | nobody |
| `logback.events` | counter | {event} | `level` | Micrometer's Logback metrics, ledger-api, ledger-worker and rail-simulator | dashboards |
| `process.files.max` | gauge | — | — | Micrometer's process metrics, ledger-api, ledger-worker and rail-simulator | dashboards |
| `process.files.open` | gauge | — | — | Micrometer's process metrics, ledger-api, ledger-worker and rail-simulator | dashboards |
| `process.start.time` | gauge | s | — | Micrometer's process metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `process.uptime` | gauge | s | — | Micrometer's process metrics, ledger-api, ledger-worker and rail-simulator | dashboards |
| `rail.directory.keys` | counter | — | `operation`, `outcome` | SimulatorMetrics, rail-simulator (appears on its first event) | nobody |
| `rail.faults.applied` | counter | — | `kind`, `operation` | SimulatorMetrics, rail-simulator (appears on its first event) | nobody |
| `rail.messages.refused` | counter | — | `reason` | SimulatorMetrics, rail-simulator (appears on its first event) | nobody |
| `rail.returns.resolved` | counter | — | `outcome`, `reason` | SimulatorMetrics, rail-simulator (appears on its first event) | nobody |
| `rail.settlement.close` | timer | s | `error`, `le` | SettlementDay, rail-simulator (appears on its first event) | nobody |
| `rail.settlement.days.closed` | counter | — | — | SettlementMetrics, rail-simulator (appears on its first event) | nobody |
| `rail.settlement.differences` | counter | — | `kind`, `outcome` | SettlementMetrics, rail-simulator (appears on its first event) | nobody |
| `rail.settlement.files.published` | counter | — | `copy` | SettlementMetrics, rail-simulator (appears on its first event) | nobody |
| `rail.settlement.lines` | counter | — | — | SettlementMetrics, rail-simulator (appears on its first event) | nobody |
| `rail.settlement.mailbox.reads` | counter | — | `outcome` | SettlementMetrics, rail-simulator (appears on its first event) | nobody |
| `rail.transfer.process` | timer | s | `error`, `le` | TransferProcessor, rail-simulator (appears on its first event) | nobody |
| `rail.transfers.duration` | timer | s | `outcome`, `le` | SimulatorMetrics, rail-simulator (appears on its first event) | nobody |
| `rail.transfers.received` | counter | — | `channel` | SimulatorMetrics, rail-simulator (appears on its first event) | nobody |
| `rail.transfers.resolved` | counter | — | `outcome`, `reason` | SimulatorMetrics, rail-simulator (appears on its first event) | nobody |
| `spring.data.repository.invocations` | timer | s | `exception`, `method`, `repository`, `state`, `le` | Spring Data's repository metrics, ledger-api (appears on its first event) | nobody |
| `spring.kafka.template` | timer | s | `exception`, `name`, `result`, `le` | Spring Kafka's auto-configured KafkaTemplate, ledger-worker. Registered at start and never sent through, because the services build their Kafka clients by hand, so it stays at zero. | nobody |
| `system.cpu.usage` | gauge | 1 | — | Micrometer's system metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `system.load.average.1m` | gauge | — | — | Micrometer's system metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `tasks.scheduled.execution` | timer | s | `code_function`, `code_namespace`, `error`, `exception`, `outcome`, `le` | Spring's scheduling observations, ledger-worker and rail-simulator | dashboards |
| `tomcat.sessions.active.current` | gauge | — | — | Micrometer's Tomcat metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `tomcat.sessions.active.max` | gauge | — | — | Micrometer's Tomcat metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `tomcat.sessions.alive.max` | gauge | s | — | Micrometer's Tomcat metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `tomcat.sessions.created` | counter | — | — | Micrometer's Tomcat metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `tomcat.sessions.expired` | counter | — | — | Micrometer's Tomcat metrics, ledger-api, ledger-worker and rail-simulator | nobody |
| `tomcat.sessions.rejected` | counter | — | — | Micrometer's Tomcat metrics, ledger-api, ledger-worker and rail-simulator | nobody |

How the table works:

- **Timers and histograms.** A timer is exported as a histogram in seconds, plus a gauge of its recent maximum: Prometheus shows X_seconds_bucket, X_seconds_count, X_seconds_sum and X_max_seconds. A histogram measures something other than time, such as rows, payouts or bytes. It is exported the same way, with its own unit or none.
- **Units outside the list.** Unit — covers an instrument with no unit, or one whose unit falls outside s, By, {event} and 1:
  - buffers (jvm.buffer.count), classes (the jvm.class instruments), threads (jvm.thread.count and the jvm.threads instruments);
  - milliseconds (jvm.compilation.time), nanoseconds (jvm.cpu.time);
  - files (the process.files instruments), sessions (the tomcat.sessions instruments, except alive.max), connections (the jdbc.connections instruments).

  Prometheus adds such a unit as a suffix when the name lacks the word, as in jvm_class_count_classes or jvm_compilation_time_milliseconds_total. Amounts of money are counted in the minor unit of their currency and carry no unit. Unit 1 marks a fraction between 0 and 1.
- **Lazy instruments.** An instrument marked "(appears on its first event)" is registered by the code that records the event, so it has no series until the first such event happens: its absence is not a zero. Some unmarked instruments still have no series at start:
  - the timers of jobs appear at the job's first run, or at the first organization it handles; the gauges of LagMonitor, MovementProjection, ReconciliationMetrics and InvariantJob appear at their first measurement, in the worker;
  - ledger.health.state appears only while export is on.
- **target_info** is not an instrument. Prometheus builds it from each service's resource, with the telemetry_sdk labels.
- **Readers.** The readers are of three kinds:
  - objectives, by name (deploy/observability/rules/objectives.yaml, docs/operations/objectives.md);
  - alerts, by name (deploy/observability/rules/alerts.yaml); an objective's burn-rate alerts read its metric through the objective's recorded series;
  - dashboards, those of deploy/observability/grafana/dashboards/ (ADR 211).

Which dashboard reads what:

- ledger-overview (Ledger overview): ledger.health.state, ledger.events.delivery.delay, and, through the recorded series of the objectives, http.server.request.duration and ledger.invariants.failing.
- ledger-money (Money path): http.server.request.duration, http.client.requests.
- ledger-events (Events): ledger.health.state, ledger.events.outbox.pending, ledger.events.outbox.oldest.age, ledger.events.outbox.lanes.stopped, ledger.events.consumer.lag, ledger.events.consumer.retrying, ledger.events.consumer.failed, ledger.events.delivery.delay, ledger.projection.movements.missing, ledger.projection.movements.behind.
- ledger-jobs (Background work): ledger.health.state, ledger.invariants.failing, ledger.reconciliation.unexplained.organizations, ledger.reconciliation.files.waiting, ledger.reconciliation.differences.oldest.age, ledger.balances.folding.stopped, ledger.balances.deltas.pending, ledger.balances.deltas.oldest.age, ledger.balances.deltas.folded, ledger.seals.entries.waiting, ledger.seals.entries.waiting.oldest.age, ledger.holds.expiry.pending, ledger.holds.expiry.oldest.age, ledger.payments.incoming.awaiting, ledger.payments.incoming.awaiting.oldest.age, ledger.payouts.batches.unsent, ledger.payouts.batches.unanswered, ledger.payouts.returns.waiting, tasks.scheduled.execution.
- ledger-processes (Processes): process.uptime, process.files.open, process.files.max, logback.events, jvm.memory.used, jvm.memory.committed, jvm.memory.limit, jvm.gc.pause, jvm.cpu.recent_utilization, jvm.threads.live, http.server.request.duration.
- ledger-dependencies (Dependencies): hikaricp.connections.active, hikaricp.connections.idle, hikaricp.connections.max, hikaricp.connections.pending, hikaricp.connections.timeout, hikaricp.connections.acquire, hikaricp.connections.usage, jdbc.query, http.client.requests, ledger.payouts.bank.exchange, ledger.payouts.bank.take, ledger.reconciliation.mailbox.read, ledger.events.consumer.lag, ledger.events.outbox.pending, ledger.events.outbox.oldest.age.

## Traces

A trace follows one operation across the services: HTTP between them, the outbox, Kafka and the consumers. The W3C `traceparent` travels in HTTP headers, in a column of the outbox row and in a Kafka record header. A service honours a `traceparent` that comes in, so a call from one service to another continues the caller's trace, except a webhook's delivery, which carries none.

Spans by kind:

- **SERVER.** One span per HTTP request a service serves, named `{METHOD} {route}`, as in `POST /api/v1/entries`.
  - Attributes: `http.request.method`, `http.route`, `http.response.status_code`, `url.scheme`, `error.type` and the observation's key `outcome`.
  - A failed request adds an exception event.
  - Requests to `/actuator` are not observed.
- **CLIENT, over HTTP.** One span per call made with Spring's RestClient: to the simulated rail, to the simulated bank, to the rail's settlement mailbox, and the simulator's deliveries to participants.
  - Attributes: `method`, `uri` (the template), `status`, `client.name`, `outcome` and `exception`.
- **CLIENT, to the database.** One span `query` per SQL statement run inside a trace.
  - Attributes: `jdbc.query[n]`, the statement with its placeholders, never the bound values; `jdbc.row-affected`; `jdbc.datasource.name`, `jdbc.datasource.driver` and `jdbc.datasource.pool`.
  - Statements outside any operation make no span: the relay's polls and the measurements of the system's health.
- **CLIENT, `deliver webhook`.** One span per delivery attempt of a webhook. Webhook deliveries make no HTTP client span besides this one.
  - Attributes: `ledger.webhooks.event.type`; `ledger.webhooks.delivery.id`, the delivery's own identifier; `http.response.status_code`, which is none when no answer came; `ledger.webhooks.outcome`: delivered, http_error or connection_error.
  - Never the endpoint's URL or host.
- **PRODUCER, `publish {topic}`.** One span each time the relay sends an event that was written with a `traceparent`. Its parent is the span that was current when the event was written, whose `traceparent` is stored with the outbox row.
  - Attributes: `messaging.system` (kafka), `messaging.destination.name` and `messaging.message.id` (the event's identifier).
- **CONSUMER, `process {topic}`.** One span each time a consumer handles a record, the child of the producer's span through the record's `traceparent` header when it carries one.
  - Attributes: `messaging.system`, `messaging.destination.name`, `messaging.consumer.group.name`, `messaging.message.id`, and `ledger.events.outcome`: applied, duplicate, ignored, failed, or undone when the records of one read, applied together, were undone.
- **INTERNAL.** One span per observation of the product, named by its contextual name:
  - entries: record entry, reverse entry, record capture entry;
  - holds: place hold, capture hold, release hold, expire holds;
  - balances and seals: fold balance deltas, seal entries, verify seals;
  - reports: read statement, read trial balance, read merchant settlement;
  - purges: purge idempotency keys, purge sessions, purge published events;
  - other jobs: evaluate invariants, upgrade charts;
  - payments: receive incoming payment, settle incoming payment, send payment return, send payment refund, resolve awaiting payments, resolve pending returns, resolve pending refunds, settle unfinished keys;
  - pricing: charge incoming payment, undo payment charges, change price;
  - payouts: request payout, cut payout batches, exchange files with the bank, send payout batch, take bank files, apply bank file;
  - reconciliation: read the rail's mailboxes, read the rail's mailbox, reconcile a settlement file, propose an adjustment, approve an adjustment;
  - simulator: process transfer, close settlement day.

  Their attributes are the observation's low-cardinality keys: `entry.kind`, `report`, `format`, `trigger`, `pricing.setting`, `cutoff` and `file.type`. A scheduled method makes a span `task {bean}.{method}`, with `code.namespace`, `code.function`, `outcome` and `exception`.

Removed before export: `url.path`, `url.full`, `url.query`, `http.url` and `http.target`. The observation filter of TelemetryConfiguration removes every attribute on its list ADDRESSES (ADR 215): a path names wallets, payments and people, and the route template is kept in its place.

Sampling:

- With export on, every span is recorded (parent-based, always on), and the collector's tail sampling (deploy/observability/otelcol.yaml) decides which traces it keeps.
- With export off, no span is recorded. The trace context still travels, so the logs keep their identifiers.
- Spring Security's observations are off.

## Logs

- **Standard output.** Every service writes one JSON object per line to standard output, in Spring Boot's ECS structured format. It does so always, whether export is on or off.
  - Fields: `@timestamp`, `log.level`, `log.logger`, `process.pid`, `process.thread.name`, `service.name`, `service.version` (the commit the image was built from, as in the telemetry's resource: `unknown` outside an image), `message` and `ecs.version`.
  - When an exception is logged, also `error.type`, `error.message` and `error.stack_trace`.
  - `traceId` and `spanId` while a span is in scope, export on or off. They are the same identifiers the spans carry, so a log line leads to its trace.
  - No other context, key-value pairs or markers are added.
- **OTLP.** Only while export is on, the services also send each record to the collector, with these fields:
  - its timestamp and observed timestamp, its severity number and text, and its body;
  - the logger's name as the instrumentation scope;
  - the trace id, span id and trace flags of the span in scope;
  - `exception.type`, `exception.message` and `exception.stacktrace`;
  - the service's resource attributes.

  The records carry no code or thread attributes and no context map: `captureCodeAttributes` and `captureExperimentalAttributes` are off.
- **Migration jobs.** The migration jobs are plain programs, not services. They log under the names ledger-migrations and rail-migrations, without trace or span identifiers, and export nothing over OTLP.

## The rest of the stack

Apart from Alertmanager's notifications, which the observability container's collector keeps as logs, the other parts of the stack send nothing to that container. Each that runs in a container writes its logs to the container's output, which `docker compose logs` shows (and `kubectl logs` in the cluster), and none exports a metric. What the operator sees of them, the services measure from their side:

| Part | What it emits | Where the dashboards see it |
|---|---|---|
| PostgreSQL | its server log | the services' pools (`hikaricp.*`), their statements (`jdbc.query`) and the SQL spans of each trace |
| Kafka | its broker log | the outbox the relay reads (`ledger.events.outbox.*`), each consumer's lag (`ledger.events.consumer.*`), and the `publish` and `process` spans |
| The web server of the panel (nginx) | its access and error logs | nothing: the panel calls the API, whose requests are measured (`http.server.request.duration`) |
| The panel, in the browser | nothing | the same requests to the API |
| Alertmanager | its own log | the notifications it sends, kept by the local test receiver (`service_name="alert-receiver"` in Loki) |

## Series

At most 2,500 series at once from one process, and 12,000 from the whole stack under test (ADR 207). `SignalsTest`
counts them at the end of `make test-stack`, after every other test of the stack, chaos included, and checks each label
against its bound above. Measured once on the development machine
([ADR 207](../adr/0207-the-model-of-the-signals-names-units-labels-and-a-cap-on-series.md)): 3,544 series over the whole run, 3,502 of them still
at its end from six processes, the most from one process 931. That is what one run produced, not what any run must.
During a change of version both versions' processes export at once, each with its own `service_version`: the rehearsal
of the changes of version counts the product's series in the cluster's Prometheus every 15 s over its good change and the
minute before it, and prints in the run's summary the most at once from the product and from one process.
