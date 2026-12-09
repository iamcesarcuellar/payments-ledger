# 268. What the CI runs of the measures

[Español](../es/adr/0268-what-the-ci-runs-of-the-measures.md)

- Status: accepted; amends [ADR 203](0203-the-clusters-commands-and-the-deployment-rehearsal.md)
- Date: 2026-12-07

## Context

The load, the benchmarks and the chaos experiments are commands like any other, and one that nobody runs stops working
without anybody knowing. The CI's machines change from one run to the next (ADR 237): a figure measured there says which
machine it got. They have four processors and 16 GB, and the whole set takes more than an hour.

## Considered options

1. Nothing: the commands run by hand, on a machine.
2. The measures in the CI, with thresholds: a slow runner would break a change that is not slow.
3. A small load and one short experiment inside the jobs there are, to see that the commands run; what they measure, judged
   by nothing.

## Decision

Option 3.

| Where | What | What fails it |
| --- | --- | --- |
| `make test-web` (Panel) | ten requests a second for fifteen seconds, on the stack under test that its other tests just used (`load.sh trial`) | the command, or a check of the product after it: never how long anything took |
| `make test-cluster` (Deployment rehearsal) | the experiment `relay` on the cluster of one node, with ten requests a second for forty seconds | the command, or a check of the money or of the events after it |
| `make lint` (Static analysis) | the benchmarks, compiled; and the documents' figures against the data kept (ADR 258) | a benchmark that does not compile, a figure that the data do not give |

Both loads go into jobs that end well before the longest one, so that a run of the CI takes what it took.

What the CI does not run, and the command that runs it on a machine:

| What | Command |
| --- | --- |
| The load's scenarios and its steps | `make load` |
| The benchmarks | `make benchmarks` |
| The experiments, on three nodes with three brokers, and whether they would notice | `make chaos` |
| The database back to a copy of it | `make chaos-restore` |

## Consequences

- A change that breaks a command of the measures is seen before it reaches main; one that makes the product slower is not.
- No figure of the CI is published, or compared with a laptop's.
- The three brokers and the three nodes are exercised only when somebody runs them.
