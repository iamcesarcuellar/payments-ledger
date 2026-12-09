# 212. Alerts by the spending of the budget, and a few by cause

[Español](../es/adr/0212-alerts-by-the-spending-of-the-budget-and-a-few-by-cause.md)

- Status: accepted; amends [ADR 143](0143-the-full-stack-under-test-is-a-compose-profile.md)
- Date: 2026-12-04

## Context

An alert should wake a person only for what threatens what the users need, and should say what to do. Alerts on every
cause one can think of (a queue above a number, a pool above a share) fire on harmless moments, and miss the cause
nobody thought of. The objectives (ADR 209) say what the users need and how much of a bad month the product can afford.

A few faults the product already knows are worth an alert of their own, because they stop work silently and their fix
is known: a lane of the outbox stopped at an event Kafka refused (ADR 137), a consumer that keeps failed events, the
database's connections exhausted, an invariant that fails, seals that do not advance, a reconciliation that did not run.

## Considered options

1. Alerts on thresholds of causes only.
2. An alert when an objective's error ratio over a window exceeds its target.
3. Alerts on the rate at which each objective's error budget is spent, over two windows each, plus a few alerts of cause
   for the known faults.

## Decision

Option 3, in `deploy/observability/rules/alerts.yaml`.

- **Spending of the budget**, for each of the five objectives:
  - *fast* (`critical`): the error ratio over the last hour and over the last 5 minutes are both above 14.4 times the
    budget's ratio: at that pace the 28 days' budget is gone in under two days, and one hour of it spends 2 % of it;
  - *slow* (`warning`): over the last 6 hours and the last 30 minutes, both above 6 times: gone in under five days, 5 %
    of it in six hours.
  The long window keeps a short burst from firing; the short one lets the alert resolve soon after the fault ends. They
  fire without a pending time: the windows already require the fault to last.
- **Causes**, each from a signal that exists:

  | Alert | Severity | Fires when |
  |---|---|---|
  | `OutboxLaneStopped` | critical | a lane of the outbox is stopped, for a minute |
  | `ConsumerRefusingEvents` | warning | a consumer keeps events in its failed topic, for a minute |
  | `DatabaseConnectionsExhausted` | critical | requests of a service wait for a connection of its pool, for a minute |
  | `InvariantFailing` | critical | an invariant fails for at least one organization, at once |
  | `SealsNotAdvancing` | warning | the sealing job is bad in the system's health, for a minute |
  | `ReconciliationNotRunning` | warning | the reconciliation's mailbox job is bad in the system's health, for a minute |

- Each alert carries its severity, its meaning in one sentence (`summary`) and its runbook (`runbook_url`), a page of
  `docs/operations/runbooks` that says what the alert means, how to confirm it, what to do, how to know it is over and
  what not to do. `ObservabilityAsCodeTest` fails on an alert without a runbook, a runbook without an alert, a runbook
  without its five parts, or a `make` target a runbook or a guide names that the Makefile does not have.
- The rules are tested with made-up series (`deploy/observability/rules-tests/alerts-test.yaml`, run by `make
  test-alert-rules` and first in `make test-stack`): every alert fires when its fault is there, stays quiet when it is
  not, and stops once it ends. They also fire, reach the receiver and resolve against the real stack (ADR 213).

No alert reads a log line or a level: PostgreSQL logs an error for every refusal by a constraint, such as an ordinary
`insufficient-funds`, and the clients of Kafka warn at every reconnection, so an alert on errors in the logs would fire
on ordinary work. Some known faults have no alert of their own because an objective already sees them: an account
whose folding stopped (ADR 132) leaves its deltas pending and ageing, so the balance-folding job turns bad and
background-work's budget burns, and the Background work dashboard shows the gauge `ledger.balances.folding.stopped`; a
Kafka that is away leaves the outbox ageing, which event-backlog's budget sees. The turnover limit of ADR 132 is the
range of a 64-bit integer, in minor units: nothing measures an account's approach to it, and the database refuses an
entry that would pass it.

Option 1 pages for moments the users never noticed. Option 2 fires late on a sharp fault and early on a slow one.

## Consequences

- Sixteen alerts in all; a new objective brings its two, and a new known fault one of cause with its runbook.
- A fault that spends the budget pages even when no alert of cause names it.
- `critical` asks for someone now; `warning` for someone today. Where they go is the receiver's matter (ADR 214).
