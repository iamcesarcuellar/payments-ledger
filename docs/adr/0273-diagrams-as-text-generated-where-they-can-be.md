# 273. Diagrams as text, generated where they can be

[Español](../es/adr/0273-diagrams-as-text-generated-where-they-can-be.md)

- Status: accepted; amends [ADR 148](0148-static-analysis-every-warning-is-an-error.md)
- Date: 2026-12-08

## Context

The documents had no diagram of the architecture. One that is drawn by hand is right on the day it is drawn; from then on nobody
knows, and a reader who finds it wrong once stops believing the rest.

## Considered options

1. Pictures exported from a drawing tool: nothing can check them.
2. A language of diagrams with a program of its own (PlantUML, Graphviz), and its pictures kept beside: one more program to run,
   and pictures that can differ from their source.
3. Mermaid in the Markdown itself, which GitHub draws, all of it by hand.
4. Mermaid, generated from the code where the code holds the answer, and by hand, with its names checked, where it does not.

## Decision

Option 4. `make diagrams` writes these, between their marks, in whatever document has them:

| Diagram | Where it comes from |
| --- | --- |
| `pieces`: what is deployed and who talks to whom | `compose.yaml`'s services and settings, and the panel's web server; the words are the script's |
| `modules`: which module uses which | the `pom.xml` of each module, without the arrows that others imply |
| `topics`: who writes each topic and who reads it | the catalogue of events, the classes that call the outbox, and the worker's consumers |
| `payment-states`, `payout-states` | the triggers of the database that let each step happen |

`make lint` (`diagrams`) fails when one of them is not what the code gives, or is in no document.

The others tell an idea: what surrounds the system, a payment's path, a change of version, the cloud. Right above each, a comment
names the files that its names come from (`<!-- names: ... -->`); the check fails when a name is not in its file, and when the
diagram says something that looks like a name of the code and is not listed.

No colour is written in them: GitHub gives them the reader's theme.

## Consequences

- A change of the modules, the topics, the states or the stack that leaves a diagram behind does not pass `make lint`.
- The script reads the code by patterns, not as a compiler does. A topic, an event, a consumer or a step between states that it cannot
  read makes it fail. An address of the stack written in a new form would be left out, and only whoever reads the diagram would see it.
- A diagram by hand can still tell a wrong story with the right names.
