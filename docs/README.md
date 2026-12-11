# The documents

[Español](es/README.md)

What there is to read, by what you came for. [The front page](../README.md) sums up the product.

## To evaluate it

| Document | What it answers |
| --- | --- |
| [Version 1.0.0](releases/1.0.0.md) | What the first version brings, what it measured, and what it is not |
| [What the product does](product.md) | What runs today, area by area, and where the limits are |
| [A walk through the panel](panel.md) | What it looks like, in pictures |
| [Architecture](architecture.md) | What it is made of, in diagrams, most of which come from the code |
| [What is simulated](simulators.md) | What the rail and the bank are, and what they are not |
| [What the database guarantees](guarantees.md) | The rules that the database enforces by itself, each with a test that tries to break it |
| [Testing](testing.md) | How each thing is tested, what each set of tests can claim, and how much of the code they run |
| [The product, measured](performance/README.md) | How long it takes to answer, what it uses and what gives way first; and [what each JVM takes](performance/jvm.md) |
| [Chaos](operations/chaos.md) | What happens when a piece dies |
| [Security](security/README.md) | What there is, what there is not, the threat model and the controls with their tests |
| [Roadmap](roadmap.md) | What it does not do, and what it would take |
| [Glossary](glossary.md) | What each word of the product means, and its name in the code |

## To use its API

| Document | What it answers |
| --- | --- |
| [The local stack](local-stack.md) | How to have one to call, with its demo data |
| [API guide](api/README.md) | Signing in, tokens, the permissions of each role, amounts, idempotency, pages and errors, with examples that are run as they are written |
| [API reference](api/reference/README.md) | Every operation: what it does, who may call it, its fields, its errors, and an example recorded from a call |
| [openapi.json](api/openapi.json) | Every operation, with its fields |
| [Problems](api/problems.md) | Every type of error that the API documents, and what it means |
| [Declared changes](api/declared-changes.md) | What changed in the API in a way that could break whoever uses it |
| [Events](events/README.md) | Every event with its body, their topics, keys and order |
| [Webhooks](events/webhooks.md) | How they arrive, and how to verify one |
| [Reconciliation](reconciliation.md) | The settlement file, the five types of difference and the proof of balance |

## To operate it

| Document | What it answers |
| --- | --- |
| [The local stack](local-stack.md) | The product on one machine: what to open, its demo data and how to operate it |
| [Commands](commands.md) | Every command that `make help` lists, by what you want to do |
| [Configuration](operations/configuration.md) | Environment variables that the services read, with their defaults |
| [Background jobs](operations/jobs.md) | What runs by itself, how often, and what happens when it fails |
| [A walk through the panel](panel.md) | What each screen is for |
| [The local cluster](operations/cluster.md) | The product on Kubernetes, from creating the cluster to destroying it |
| [The chart](operations/chart.md) | What it installs, and what each value does |
| [Changes of version](operations/versions.md) | How a new version takes the traffic, and what to do when it does not |
| [The images](operations/images.md) | How they are built, patched, inventoried and published |
| [Observability](operations/observability.md) | The dashboards, the traces and the logs; [the signals](operations/signals.md), one by one |
| [Objectives](operations/objectives.md) and [alerts](operations/alerts.md) | What the product aims at, what warns when it is at risk, and [what to do then](operations/runbooks) |
| [Invariants](invariants.md) | The rules that the product checks on its own data |
| [After the database goes back](operations/restore.md) | What to do when the database is restored from an earlier copy |
| [The cloud](operations/cloud.md) | Its AWS environment, as code that was never applied; [the steps to deploy it](operations/cloud-deployment.md) and [the estimate of its cost](operations/cloud-cost.md) |

## To understand a decision

| Document | What it answers |
| --- | --- |
| [Twenty decisions to read first](adr/read-first.md) | Twenty decisions, each with what was at stake when it was taken |
| [The decisions](adr/README.md) | Every one, by topic and by number, with what else was considered and what it costs |

## To change it

| Document | What it answers |
| --- | --- |
| [Contributing](../CONTRIBUTING.md) | How a change reaches main, and how a decision, a migration or an event is added |
| [The Spanish style sheet](spanish-style.md) | How the Spanish of the documents and the panel is written, and how it is kept with the English |
| [Security policy](../SECURITY.md) | How to report a vulnerability |
