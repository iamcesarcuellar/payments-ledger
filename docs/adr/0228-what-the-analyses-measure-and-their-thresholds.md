# 228. What the analyses of a change measure, with which traffic and which thresholds

[Español](../es/adr/0228-what-the-analyses-measure-and-their-thresholds.md)

- Status: accepted; amends [ADR 217](0217-the-observability-inside-the-local-cluster.md)
- Date: 2026-12-05

## Context

In the blue-green form ([ADR 225](0225-versions-change-blue-green-not-by-percentages.md)) a new version takes the
traffic only if it meets the objectives, and gives it back if it breaks one after the switch. The objectives and their
indicators are code (`deploy/observability/rules/objectives.yaml`, [ADR 209](0209-objectives-their-targets-and-their-windows.md)),
read from the Prometheus of the cluster's observability. Before the switch the new API has no traffic of its own;
after it, the traffic is everyone's.

## Considered options

- Thresholds: each objective's target itself (an error ratio above 0.1 % fails the money availability), or the
  fast-burn rate the alerts page at, 14.4 times the budget (above 1.44 %).
- Before the switch: no traffic, or test traffic of the change's own through an address the entrance does not reach.
- Without data: pass, or fail.

## Decision

**The test traffic.** The analysis before starts a Job (Argo Rollouts' Job provider) that sends small entries in COP,
two a second, to the new API through its preview Service, `payments-ledger-api-preview`, which no entrance reaches. It
writes in an organization of the checks' own, made once through the entrance by `deploy/cluster/version-checks.mjs`,
whose token can only record entries; the token and the two accounts are a Secret. A network policy lets the checks'
pod reach the API's pods on 8080 and nothing else, and nothing reach it. The Job fails only when its token or its
accounts are refused (the indicators judge the answers).

**What is measured.** The five indicators of the objectives:
- money availability and latency on the new API's pods alone (the instance's name carries the template's hash), over
  the eleven routes that move money;
- the delivery and the backlog of the events and the background work, for the whole system (the new worker consumes
  from birth, [ADR 230](0230-the-new-worker-consumes-from-birth.md)).

**The thresholds.** The fast-burn rates of the alerts, the same in operation and in the rehearsal:

| Indicator | Fails above |
|---|---|
| money-availability | 0.0144 |
| money-latency | 0.144 |
| event-delivery | 0.144 |
| event-backlog | 0.072 |
| background-work | 0.144 |

They were chosen over the targets because the analyses measure minutes of a few hundred requests: at the target, one
slow answer in a hundred entries would fail a version, and the rate a page wakes someone at is the one a version must
not reach.

**The windows.**
- Operating: the analysis before measures once, after 300 s of test traffic and 30 s for its last series to arrive;
  the analysis after measures every 60 s over 300 s, ten times, and one failure ends it.
- Rehearsal (`CLUSTER_ANALYSIS=rehearsal`, as the alerts' rehearsal shortens its windows,
  [ADR 213](0213-a-rehearsal-of-the-alerts-against-the-real-stack.md)): 60 s before; 15 s, 60 s and six measures after.
  The indicators and thresholds are the same.

**Without data.** Before the switch a money indicator without data fails: the new version has to show it meets it.
After the switch, and for the events' indicators, no data passes: without traffic there is nothing to judge.

**Who reads Prometheus.** The observability's network policy admits on 9090 only the controller's pods, by its labels
and its namespace.

## Consequences

- What the thresholds let through: a version whose errors or slow answers stay under the fast-burn rate, for example
  1 % of its operations failing, passes both analyses and spends its budget slowly, as the slow-burn alerts would show
  in hours. The analyses keep out a version that breaks an objective fast, not every regression.
- A request of the checks that gets no answer at all is counted by the Job, not by an indicator; a version that
  answers none fails the analysis before for lack of data, one that leaves some unanswered is not caught by it.
- The first sample of a series is lost to `rate()`, so a version's first errors can count less within a short window.
- In operation a change lasts about sixteen minutes once its pods are up: five and a half before the switch, ten after
  it; in the rehearsal, a minute and a half before and a minute and a half after.
