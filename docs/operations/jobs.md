# Background jobs

[Español](../es/operations/jobs.md)

Every job that runs by itself: where it runs, how often, what it does and what happens when it fails. For whoever operates
the services or reads the panel's System health screen.

`make reference` writes the first four columns from the code: each scheduled method, the setting of its interval and the
setting that switches it on in each service. `make lint` fails when the code and the table differ; the last two columns
are written by hand ([ADR 278](../adr/0278-lists-that-come-from-the-code.md)). An interval is a duration of ISO 8601
(`PT5S`, five seconds); a cutoff, a cron expression with its time zone.

The worker runs the jobs that move money or keep the ledger ([ADR 27](../adr/0027-worker-runs-module-jobs.md)).
A run that fails is logged, as a warning of the job or as an error of the scheduler, and the job runs again at its next
interval. The worker measures each of its jobs for the
System health screen and for the objective of background work
([ADR 116](../adr/0116-the-health-of-the-system.md)): [its runbook](runbooks/background-work.md) says when a job counts as
late, and what to do.

<!-- list: jobs -->
| Job | Runs in | Every | Setting | What it does | If it fails |
| --- | --- | --- | --- | --- | --- |
| `BalanceFolder` | ledger-worker | PT1S | `ledger.balances.folding.interval` | Folds into the balances the deltas that entries leave on the accounts not updated in place: those that may go negative ([ADR 22](../adr/0022-balances-and-hot-accounts.md)). | Reads stay exact, as they add what is still pending. An account whose batch would pass the turnover limit stops folding for good, and the others go on ([ADR 132](../adr/0132-the-turnover-limit-of-accounts-moved-by-deltas.md)). |
| `BankExchangeJob` | ledger-worker | PT5S | `ledger.payouts.jobs.interval` | Exchanges files with the simulated bank: sends the batches cut, takes the files it published and applies them once, and asks about the batches it has not answered ([ADR 62](../adr/0062-files-through-an-outbox-and-a-status-query.md)). | Each step goes on when another fails; the next run takes up what was left. |
| `BatchCutoffJob` | ledger-worker | `0 0 15 * * MON-FRI`, America/Bogota | `ledger.payouts.cutoff` | Cuts the payout batches of every organization with requested payouts ([ADR 61](../adr/0061-batches-with-a-fixed-file-and-a-cutoff.md)). | An organization whose cut fails keeps its payouts requested for the next cutoff, or until a member closes the batch at once. |
| `ChartUpgrader` | ledger-api | PT1M | `ledger.accounts.upgrade-charts-every` | Brings every organization's chart of accounts up to the current starter chart, at start and every minute: organizations that the version before created receive the accounts added since ([ADR 236](../adr/0236-the-chart-upgrader-runs-every-minute.md)). | A round that fails is logged and the next one tries again; when the round at start fails, the API does not start. |
| `DeadlineSweeper` | rail-simulator | PT2S | none: fixed in the code | Rejects for time the simulated rail's transfers still pending some seconds past their deadline: `AB06` when the order did not reach the creditor before the deadline, `AB05` when it did. | A transfer that cannot be ended is logged and left for the next sweep; the others go on. |
| `DeliverySender` | ledger-worker | PT1S | `ledger.webhooks.jobs.interval` | Sends the webhook deliveries whose attempt is due, each signed, and records every attempt ([ADR 81](../adr/0081-webhooks.md)). | A destination that fails gets the delivery again after a growing wait, up to the attempts allowed; then the delivery ends failed. After a number of failed deliveries in a row, the destination is disabled. |
| `HealthMetrics` | ledger-api, when `TELEMETRY_EXPORT_ENABLED` is `true` | PT15S | `ledger.health.metrics.interval` | Turns the system's health, as the panel's health screen computes it, into the gauge `ledger.health.state` ([ADR 218](../adr/0218-the-panel-and-the-dashboards-read-one-computation-of-health.md)). | The next measurement tries again. |
| `HoldExpirer` | ledger-worker | PT5S | `ledger.holds.expiry.interval` | Expires the holds whose date has come, the release schedule's among them, and returns what they held ([ADR 30](../adr/0030-hold-expiry.md)). | Until a hold is marked expired its money stays held: a late run keeps money apart longer, and never spends it. |
| `IdempotencyKeyPurge` | ledger-worker | PT5M | `ledger.idempotency.purge.interval` | Deletes the expired idempotency keys, in batches. | A key past its lifetime already counts as unused; only its row waits. |
| `InvariantJob` | ledger-worker | PT30S | `ledger.invariants.job.interval` | Evaluates the invariants of the organizations with activity since their last evaluation, and of those where a rule failed, until every rule holds ([ADR 115](../adr/0115-invariants.md)). | The next run tries again. A rule that fails has an alert of its own ([runbook](runbooks/invariant-failing.md)). |
| `JobStatusMonitor` | ledger-worker | PT5S | `ledger.health.jobs.monitor.interval` | Measures every job of the worker for the health: what it has pending and since when, and when it last finished well and last failed. | The measurements stop growing newer, and the health calls them old. |
| `KeyRegistrationJanitor` | ledger-worker | PT30S | `ledger.payments.jobs.key-interval` | Finishes the payment-key registrations and cancellations that a crash or a silent rail left half done: such a key ends in neither the ledger nor the rail's directory ([ADR 40](../adr/0040-payment-keys-and-holder-documents.md)). | The key stays half done until the next run. |
| `LagMonitor` | ledger-worker | PT10S | `ledger.events.consumers.lag-interval` | Measures how far behind each consumer is, and what the movements projection does not show yet, for the API and the gauges ([ADR 85](../adr/0085-consumer-lag-measured-by-the-worker.md)). | The last measurement stays until the next one. |
| `OutboxPurge` | ledger-worker | PT10M | `ledger.events.outbox.purge.interval` | Deletes from the outbox the events published longer ago than the retention, seven days by default; Kafka keeps every fact ([ADR 78](../adr/0078-fact-topics-never-expire-projections-rebuilt-by-replay.md)). | The published events stay in the outbox longer. |
| `PendingPaymentResolver` | ledger-worker | PT5S | `ledger.payments.jobs.interval` | Asks the rail about the accepted payments whose confirmation did not arrive in time, and applies the answer as the notice would have ([ADR 36](../adr/0036-one-effect-per-rail-message.md)). | The payment stays pending for a later run or for the rail's notice; an answer is applied once. |
| `PendingRefundResolver` | ledger-worker | PT5S | `ledger.payments.jobs.interval` | Settles the refunds that the rail left without an answer: asks how each one ended, or sends the same message again when the rail never got it ([ADR 65](../adr/0065-refunds-are-partial-returns-that-keep-the-charges.md)). | The money stays apart until a later run settles it. |
| `PendingReturnResolver` | ledger-worker | PT5S | `ledger.payments.jobs.interval` | Settles the returns that the rail left without an answer, in the same way ([ADR 38](../adr/0038-returns-with-a-hold.md)). | The money stays apart until a later run settles it. |
| `ReconciliationJob.readMailboxes` | ledger-worker | PT30S | `ledger.reconciliation.jobs.mailbox-interval` | Reads the rail's mailbox of each organization: the settlement files that the rail leaves there. | The other mailboxes are read all the same, and the next run reads every one again. |
| `ReconciliationJob.reconcile` | ledger-worker | PT2S | `ledger.reconciliation.jobs.interval` | Reconciles the settlement files that are ready, and measures what waits and what nothing explains. | Each step goes on when another fails; the next run takes up what was left. |
| `SealingJob` | ledger-worker | PT10S | `ledger.seals.sealing.interval` | Seals the entries that wait for a seal, organization by organization, in seals of at most the configured size ([ADR 106](../adr/0106-seals-by-membership-not-by-ranges.md)). | The entries wait, and the alert [Seals do not advance](runbooks/seals-not-advancing.md) fires. |
| `SessionPurge` | ledger-worker | PT1H | `ledger.identity.sessions.purge.interval` | Deletes the sessions that expired or were revoked longer ago than the retention, seven days ([ADR 136](../adr/0136-old-sessions-are-deleted.md)). | An expired or revoked session is refused whether or not it is deleted; only its row waits. |
<!-- /list -->

## What runs without a schedule

Two pieces of work run all the time, on threads of their own, and are measured as lags rather than as jobs:

- **The outbox relay**, in the API, publishes the outbox to Kafka; with Kafka away, it waits longer between rounds, and
  requests never wait for it ([the events](../events/README.md)).
- **The consumers**, in the worker, read the topics and apply each event once; an event that fails goes to the retry
  topics and then to the failed topic ([the events](../events/README.md)).
