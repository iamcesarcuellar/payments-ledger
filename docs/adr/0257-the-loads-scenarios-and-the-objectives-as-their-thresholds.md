# 257. The load's scenarios, and the objectives as their thresholds

[Español](../es/adr/0257-the-loads-scenarios-and-the-objectives-as-their-thresholds.md)

- Status: accepted
- Date: 2026-12-07

## Context

A load says something a reader can use when it looks like the product's days: an ordinary one, a rush, everybody at the
same account, and the point where it gives way. And it needs a line between fine and not, which the run itself can tell.

## Considered options

1. A latency chosen for each scenario, as its threshold.
2. The product's objectives (ADR 209) as the thresholds of every scenario.
3. No threshold: figures only.

## Decision

Option 2. `make load` reads the objectives' targets from the rules Prometheus evaluates
(`deploy/observability/rules/objectives.yaml`): the ones of the operations that move money are k6's thresholds, the
others are judged from the stack's own signals. The stack is the one of `make test-stack`, its containers and limits, with
a durable database: its commits wait for the disk, as a ledger's must. As in that stack, the limit on how often one token may
ask (ADR 161) is out of the way: four tokens send the whole load.

- **The mix**: of each hundred requests, seventy transfers between wallets, five holds and their five captures, five
  payouts, ten payments through the simulated rail, and five reads, all through the API with each organization's token.
- **sustained**: 100 requests a second for five minutes. **spike**: 50 a second, four times that for half a minute, and
  50 again.
- **accounts**: 200 transfers a second for a minute, three times: between many wallets; with one end at the organization's
  bank account, which every transfer touches and which carries no limit (ADR 22); and with one end at a single wallet,
  which may not go negative and so takes its transfers one after the other. The two objectives of the operations that move
  money leave the last out: that they wait in line is what it is there to show.
- **steps**: the sustained mix for a minute at 100, 200, 300, 400, 600, 800 and 1,000 requests a second, until one breaks
  an objective.
- **After each, the product is checked**, not only the load: once every event has been applied, the ledger's own lines
  (`deploy/load/checks.sql`: no balance below its limit, every entry and every currency balanced, each balance the sum of
  its lines, the projection equal to the ledger, every event published and applied once, one entry for each key) and the
  invariants. The product's jobs tell events of their own at any moment, so the lines are read in one transaction with the
  events that wait in it (`deploy/load/checks.sh`): what is said of the events is judged when none waits, the rest always.

## Consequences

- A scenario that breaks an objective, or whose checks fail, fails the run; the steps are the exception, since breaking
  one is what they look for.
- A run in which k6 left out more than one request in a thousand fails too: it measured a smaller load than it says.
- What the figures say is of this mix and these sizes; another business would load the product another way.
