# 209. Objectives, their targets and their windows

[Español](../es/adr/0209-objectives-their-targets-and-their-windows.md)

- Status: accepted
- Date: 2026-12-04

## Context

The services emit many signals (ADR 207), and none says whether the product does what its users need: that an
operation that moves money works and is quick, that every fact reaches the readers of its events in time, and that the
work nobody asks for keeps running. Without a written target, an alert can only fire on a cause somebody thought of
beforehand, and nobody can say how much of a bad hour the product can afford.

The product has had no real traffic, so a target cannot come from what it achieved. It has to come from what its users
need and from what its design allows.

## Considered options

1. An objective of availability and of latency for every route of the API.
2. Few objectives, said from the side of whoever uses the product, each with an indicator computed from signals that
   exist, a target, a window and an error budget.
3. No written objectives: alerts on causes only.

On the window: seven days (a quiet week hides a bad one), a calendar month (its length varies), or 28 days rolling.

## Decision

Option 2, with a window of 28 days rolling: four whole weeks, every weekday counted the same number of times. Five
objectives, written as recording rules in `deploy/observability/rules/objectives.yaml` and in words in
`docs/operations/objectives.md`; `ObservabilityAsCodeTest` fails when the two disagree.

| Objective | Indicator: good / judged | Target | Error budget in 28 days |
|---|---|---|---|
| `money-availability` | requests to the operations that move money answered without a 5xx / those requests, without the 4xx | 99.9 % | 0.1 %: all of them failing for 40 min 19 s |
| `money-latency` | of those answered 2xx, the ones within 0.5 s at the server | 99 % | 1 %: 6 h 43 min |
| `event-delivery` | events a consumer applied within 30 s of their recording / events applied, outside a rebuild | 99 % | 1 % |
| `event-backlog` | moments, every 15 s, with the outbox and every consumer neither in attention nor bad / moments measured | 99.5 % | 0.5 %: 3 h 21 min 36 s |
| `background-work` | moments with no background job bad and no invariant failing / moments measured | 99 % | 1 %: 6 h 43 min |

Why these:

- **The operations that move money** are the eleven POST routes `MoneyOperations` names (recording, reversing, holding,
  capturing and releasing, refunding and returning, paying out and cancelling, and the rail's two messages). Reads are
  not judged: they move no money, and a slow read shows on the dashboard of the money path. The caller's own errors
  (4xx) are not judged either: a client that sends a wrong amount does not spend the budget. A request to one of these
  routes that ends before its controller is chosen, refused at the door by an authentication that cannot reach the
  database for instance, keeps the route it was sent to: its server error counts as the failed operation its caller saw.
  The rehearsal of the alerts found the gap, with the database paused: every operation failed at the door, under the
  route `UNKNOWN`, and the objective spent nothing.
- **99.9 %** for answering without an error of the server: a failed operation is a payment that did not happen. A higher
  target would claim more than one database and one Kafka, without a standby, can promise; a lower one would let the
  money path fail for hours a month unnoticed.
- **Half a second at the server, 99 % of the time**: an operation that moves money is a few short statements in a fixed
  lock order (ADR 58, 66), and the hot accounts carry no balance constraint that would make them wait (ADR 22); half a
  second leaves room for the rail's side and a slow moment of the database. Its buckets
  (`MoneyOperations.BUCKETS`) put 0.5 s on a bound, so the indicator is exact, not interpolated.
- **30 seconds for an event to take effect**: the relay polls continuously (ADR 70) and the outbox's own threshold of
  attention is 30 seconds (the system's health, ADR 116); a statement line, a webhook or a reconciliation's movement
  later than that is late for whoever waits for it. The delay is measured by each consumer from the event's recording to its effect
  (`ledger.events.delivery.delay`), the relay's wait, Kafka and every retry included; a rebuild is left out, because it
  applies old events again on purpose.
- **Keeping up and the work that runs by itself** are judged by time, from the system's health as the panel computes it
  (ADR 218): 99.5 % of the time for the outbox and the consumers, which every write depends on, and 99 % for the jobs,
  whose thresholds already allow minutes. A moment nobody measured (the API down, or the observability container
  itself down) is not judged by these two; the alerts of cause and the dashboards of each service say that a service is
  gone.

The objectives are targets: nothing in the repository says they were met, and no figure of them is a measured
availability or latency.

## Consequences

- Each objective's error ratio is recorded over 5 minutes, 30 minutes, 1 hour and 6 hours, for the alerts (ADR 212),
  and over its 28 days, with the share of the budget left (`slo:error_budget:remaining`), for the overview dashboard.
- The money path's targets are measured at the server; the client's network and the panel's own speed are outside
  them.
- Changing a target is changing the rules, the document and this record together; the test keeps the first two alike.
