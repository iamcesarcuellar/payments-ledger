# 213. A rehearsal of the alerts against the real stack

[Español](../es/adr/0213-a-rehearsal-of-the-alerts-against-the-real-stack.md)

- Status: accepted; amends [ADR 143](0143-the-full-stack-under-test-is-a-compose-profile.md)
- Date: 2026-12-04

## Context

The alerts' tests with made-up series (ADR 212) prove the rules' arithmetic, not that the product sends the signals the
rules read when the fault really happens, nor that a notification leaves Prometheus, crosses Alertmanager and arrives.
An alert that never fired in front of anyone is a guess.

The real windows are hours long: a fault would have to last an hour for a fast alert to fire, and six for a slow one.

## Considered options

1. Trust the tests with made-up series.
2. A rehearsal on the stack under test: provoke each fault with what the product already has, under load, and require
   every alert to fire, reach the receiver and resolve, within limits; with the windows shortened by configuration and
   the rules unchanged.
3. The same rehearsal with the real windows, run for a day.

## Decision

Option 2, `make test-alerts` (`deploy/test/alerts.sh`), a phase of the stack under test run only when named.

- **The same rules and alerts.** Only two things change, by configuration: the windows of the objectives
  (`deploy/observability/windows/rehearsal.yaml` in place of `operating.yaml`: 1 and 3 minutes for the fast pair, 2 and
  6 for the slow one, 30 minutes for the objective's own), and the pace at which the services measure and judge
  (`deploy/observability/rehearsal.env`: metrics every 5 seconds, the health measured every 5 seconds with shorter
  thresholds for the outbox and the jobs). `ObservabilityAsCodeTest` checks that both windows' files record the same
  series.
- **Under load.** A runner of the stack's tests (`AlertRehearsalLoadTest`) keeps an organization moving money all along:
  entries, holds and captures, incoming payments through the rail, payouts and their batches.
- **Four rounds of faults**, each provoked with what the product already has, then taken away:
  1. the simulator stopped (the reconciliation cannot read its mailbox), a balance altered in the stack's own database
     (an invariant fails), a consumer's drill on (it refuses the load's payouts and batches, since no payment comes in
     without the simulator), and the topic of seals set to take no record as large as a seal's event, so that Kafka
     refuses the next seal of the load's entries and its lane stops; every event is then the product's own, with its
     fact, and the invariants hold again once the faults are gone; taken away: the simulator started, the balance
     restored, the drill off and the failed events reprocessed, the topic's limit given back and the lane cleared, as the
     runbooks say;
  2. the three workers stopped: the backlog grows and the jobs go bad; then started again: the events are delivered late;
  3. a surge of operations while the database is paused: the pools wait, the operations fail;
  4. the database paused and resumed in short stutters: the operations are slow.
- **What each alert must do.** Fire within 7 minutes of its fault, reach the local receiver (ADR 214) within 8, and,
  once the fault is taken away, resolve within 10 and say so at the receiver within 11. Between rounds the stack must be
  quiet: no alert pending or firing, and the receiver's last notification of every alert a resolution. Alertmanager
  notifies an alert that fires again only once it has sent the alert's resolution, at its group's next interval; a
  round that starts before would see an alert, fired as a side effect of the round before, fire again and never be
  notified, as a run of the rehearsal found. Waiting is always asking, every 5 seconds, within its limit, and a failure
  names the alert, what did not happen, which alerts were firing then and which the receiver was last told fire.
- **Its result** is a table in the run's summary: each alert, its severity, the fault provoked, when it fired, when the
  receiver had it, when it resolved and when the receiver had its resolution. The rehearsal fails if any of the sixteen
  alerts is missing from it.

Option 1 never proves a notification. Option 3 takes a day for each change of a rule.

## Consequences

- The rehearsal says that each alert fired and resolved, on this machine or in a run of the stack under test, with the
  fault provoked; not that a person was told.
- It takes about forty minutes and runs on demand, not in every CI run: the CI runs the rules' tests and the stack's
  checks of the signals the rules read.
- A new alert needs its fault in a round, or the rehearsal fails for its absence.
