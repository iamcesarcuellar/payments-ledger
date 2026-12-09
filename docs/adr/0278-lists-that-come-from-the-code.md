# 278. The documents' lists that come from the code are written by a command and checked

[Español](../es/adr/0278-lists-that-come-from-the-code.md)

- Status: accepted; amends [ADR 148](0148-static-analysis-every-warning-is-an-error.md)
- Date: 2026-12-08

## Context

The documents named 32 of the 53 environment variables that the services read, gave no background job's interval, had no
table of the permissions of each role, and described the commands in `make help`, in the guide of the local stack and in
the guide of the tests, each with its own words.
A list written by hand is right on the day it is written; the next variable, job, permission or command leaves it behind,
and nothing says so.

## Considered options

1. Lists by hand, and a review before each version: the review finds what it looks for, and the lists drift in between.
2. Lists generated whole from the code: what a variable governs, what a job does and what happens when it fails are not in
   the code in words a reader can use.
3. Lists whose columns that the code holds are written by a command, and whose columns that only a person can write are
   kept from one run to the next; a check that fails when the code and the list differ, or when a row lacks what a person
   writes.

## Decision

Option 3. `make reference` (`deploy/docs/reference.mjs`, plain Node in the pinned image, with no network) writes, between
their marks:

| List | Document | From the code | By hand |
| --- | --- | --- | --- |
| `configuration` | `docs/operations/configuration.md` | every variable that the services' settings files or code name, or that compose, the chart, the chart's values for the local cluster or an image gives them: who reads it, the setting it gives, its default and who sets it | what it governs |
| `jobs` | `docs/operations/jobs.md` | every scheduled job: where it runs, how often, and the setting of its interval | what it does, and what happens when it fails |
| `permissions` | `docs/api/README.md` | every permission with its description, the roles that hold it, and whether a token may | nothing |

And it copies the words of `make help` into `docs/commands.md`, whose grouping is written by hand. `make lint`
(`reference`) fails when a list is not what the code gives, when a row lacks its words by hand, when a command of
`make help` is not in `docs/commands.md` once, when a document names a command that the Makefile does not have, when a
topic or a type of event of `EventCatalog` is not in `docs/events/README.md` with its version and its topic, when a
dashboard is not in `docs/operations/observability.md`, and when no chain of links leads from `docs/README.md` to a
document.

A secret is said to exist, with what it is for; its value is never written, and the default of a secret is written as such.

## Consequences

- A new variable, job, permission, command, event or dashboard does not pass `make lint` until its place says it, and a
  new document does not pass until the index, or a document that the index reaches, links it.
- The script reads the code by patterns, as `make diagrams` does (ADR 273): Spring's relaxed binding, `${NAME:default}`,
  `@Scheduled` and `@ConditionalOnProperty`. A variable that the code reads in a way it does not know is left out, and a
  class of the shared module that reads the environment itself makes it fail until it is told which service runs it.
- What a person writes, what a variable governs or what a job does, can still be wrong; the check only sees that it is
  there.
