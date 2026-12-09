# A background job is late, or an invariant fails

[Español](../../es/operations/runbooks/background-work.md)

For whoever operates the product: what the alerts below mean, how to confirm them, what to do and how to know it passed.

Alerts: `BackgroundWorkBudgetFastBurn`, `BackgroundWorkBudgetSlowBurn`

Severity: critical for the fast burn, warning for the slow burn.

## What it means

The worker runs the background jobs that the system's health measures: balance folding, hold expiry, sealing, settling
payments, returns and refunds with the rail, sending payout batches, webhook deliveries, the reconciliation's mailbox
and the evaluation of the invariants ([ADR 116](../../adr/0116-the-health-of-the-system.md)). The objective background-work judges time: 99 % of the time
over 28 days, no job may be bad and no invariant may fail in any organization ([objectives](../objectives.md)).

A job is bad when its oldest pending item has waited 10 minutes, when it is switched on and has not finished well for
10 minutes, or when its last measurement is older than a minute. It is in attention, which this objective does not
count, when it is switched off, failed last, or passes 2 minutes on either count.

- The fast burn fires when more than 14.4 % of the last hour and of the last 5 minutes had a job bad or an invariant
  failing.
- The slow burn fires above 6 %, over the last 6 hours and the last 30 minutes.

[Alerts](../alerts.md#from-the-objectives) says how fast each spends the 28-day budget.

Two jobs and the invariants have alerts of their own, which fire sooner and name the cause:
[Seals do not advance](seals-not-advancing.md), [Reconciliation does not run](reconciliation-not-running.md) and
[An invariant fails](invariant-failing.md).

## How to confirm

1. The panel's System health screen (<http://127.0.0.1:8701/health>) lists every job with its state, when it last
   finished well and last failed (the class of the failure only), what it has pending and since when; and the active
   organization's invariants.
2. Open Grafana at <http://127.0.0.1:8703>, folder Payments ledger: Ledger overview, then Background work.
3. In Explore, with Prometheus, the state of each job (0 ok, 1 attention, 2 bad), and how many organizations each rule
   fails in:

   ```
   max by (name) (ledger_health_state{part="job"})
   max by (invariant) (ledger_invariants_failing)
   ```

4. The worker's warnings and errors, in Explore, with Loki: `{service_name="ledger-worker"} | severity_text =~ "WARN|ERROR"`.

## What to do

- **A change of version just held**, on the local cluster's blue-green form (`make cluster-versions`), and the jobs or
  an invariant went bad with it: [go back by hand](../versions.md#going-back-by-hand), then look into the new version
  by its signals, which carry `service_version`.
- **Every job is bad at once, with old measurements**: the worker is away, or cannot reach the database.
  `docker compose ps --all worker postgres` and `docker compose logs --since=15m worker`; `make up` starts what stopped.
- **The jobs that talk to the rail or the bank are bad** (settling payments, returns and refunds, payout batches, the
  reconciliation's mailbox): the simulator does not answer, or a fault is switched on in the panel's Simulator section.
  `docker compose ps --all simulator`; switch off a fault nobody meant.
- **One job fails at each run**: its last failure on the health screen and the worker's log say why. A defect is fixed
  in the code; the job takes its pending work again at its next run.
- **A job is switched off** in its settings: its work waits, and the job is bad once the oldest item it counts as
  pending has waited 10 minutes. The evaluation of the invariants then counts none, and the reconciliation's mailbox
  and the payout batches count only files already taken from the rail and batches already closed. Whoever switched it
  off switches it on again.
- **Sealing, the reconciliation or an invariant**: their own runbooks, linked above.

## How to know it passed

- Every job shows Good on the System health screen, or Attention for a reason known.
- `max(ledger_health_state{part="job"})` is under 2, and `sum(ledger_invariants_failing)` is 0.
- The fast burn resolves once less than 14.4 % of its last 5 minutes were bad; the slow burn, once less than 6 % of its
  last 30 minutes were. In Explore, with Loki, `{service_name="alert-receiver"} |= "BackgroundWorkBudget"` shows the
  resolution.

## What not to do

- Do not switch a job off, or raise the health's thresholds, to quiet the alert.
- Do not do a job's work by hand in the database: expiring holds, folding balances, marking files or deliveries.
- Do not turn the alert off.
