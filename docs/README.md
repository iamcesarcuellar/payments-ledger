# The documents

What there is to read, by what you came for. [The front page](../README.md) is the summary of all of it.

## To evaluate it

| Document | What it answers |
| --- | --- |
| [What the product does](product.md) | What runs today, area by area, and where the limits are |
| [A walk through the panel](panel.md) | What it looks like, in pictures |
| [Architecture](architecture.md) | What it is made of, in diagrams, most of which come from the code |
| [What is simulated](simulators.md) | What the rail and the bank are, and what they are not |
| [What the database guarantees](guarantees.md) | The rules that the database enforces by itself, each with a test that tries to break it |
| [Testing](testing.md) | How each thing is tested, what each set of tests can claim, and how much of the code they run |
| [The product, measured](performance/README.md) | How long it takes to answer, what it uses and what gives way first; and [what each JVM takes](performance/jvm.md) |
| [Chaos](operations/chaos.md) | What happens when a piece dies |
| [Security](security/README.md) | What there is, what there is not, the threat model and the controls with their tests |
| [Roadmap](roadmap.md) | What it does not do yet, and what it would take |

## To use its API

| Document | What it answers |
| --- | --- |
| [The local stack](local-stack.md) | How to have one to call, with its demo data |
| [API guide](api/README.md) | Signing in, tokens, amounts, idempotency, pages and errors, with examples that are run as they are written |
| [openapi.json](api/openapi.json) | Every operation, with its fields |
| [Problems](api/problems.md) | Every type of error that the API documents, and what it means |
| [Declared changes](api/declared-changes.md) | What changed in the API in a way that could break whoever uses it |
| [Events](events/README.md) | Every event with its body, their topics, keys and order |
| [Webhooks](events/webhooks.md) | How they arrive, and how to verify one |
| [Reconciliation](reconciliation.md) | The settlement file, the five types of difference and the proof of balance |

## To operate it

| Document | What it answers |
| --- | --- |
| [The local stack](local-stack.md) | The everyday commands, on one machine |
| [A walk through the panel](panel.md) | What each screen is for |
| [The local cluster](operations/cluster.md) | The product on Kubernetes, from creating the cluster to destroying it |
| [The chart](operations/chart.md) | What it installs, and what each value does |
| [Changes of version](operations/versions.md) | How a new version takes the traffic, and what to do when it does not |
| [The images](operations/images.md) | How they are built, patched and inventoried. None has been published yet |
| [Observability](operations/observability.md) | The dashboards, the traces and the logs; [the signals](operations/signals.md), one by one |
| [Objectives](operations/objectives.md) and [alerts](operations/alerts.md) | What the service aims at, what warns when it is at risk, and [what to do then](operations/runbooks) |
| [Invariants](invariants.md) | The rules that the product checks on its own data |
| [After the database goes back](operations/restore.md) | What to do when the database is restored from an earlier copy |
| [The cloud](operations/cloud.md) | How it would run on AWS, [how it would first be deployed](operations/cloud-deployment.md) and [what it would cost](operations/cloud-cost.md). Never applied |

## To understand a decision

| Document | What it answers |
| --- | --- |
| [The decisions](adr/README.md) | Every one, numbered, with what else was considered and what it costs |

If you read only five, start with why [the money path is written in SQL](adr/0013-explicit-sql-on-the-money-path.md), how
[busy accounts do not block the rest](adr/0022-balances-and-hot-accounts.md), how
[events leave through an outbox](adr/0070-transactional-outbox-by-polling.md), how
[each has one effect](adr/0076-consumers-with-an-inbox-and-manual-commits.md), and why
[versions change blue-green](adr/0225-versions-change-blue-green-not-by-percentages.md).
