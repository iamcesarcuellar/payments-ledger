# 288. The reference's examples are recorded calls

[Español](../es/adr/0288-the-reference-examples-are-recorded-calls.md)

- Status: accepted
- Date: 2026-12-09

## Context

A reference shows each operation with an example: the call, as it can be copied, and what the API answers. An example
written by hand says what its writer believed, and it drifts from the API the first time a field changes. The examples
must come from calls that happened, against the API as it is, with the demo data; and they are kept in the repository, so
two recordings must give the same files, or every recording would rewrite them all. No secret of a real system may appear
in them.

## Considered options

1. Examples written by hand in the annotations (`@ExampleObject`), beside the descriptions.
2. Examples taken from the end-to-end tests, as a side effect of their runs.
3. A command that records one call of each operation against the stack under test with the demo data, in a fixed order,
   and writes what it saw with what changes from one run to the next made fixed; and a check that each saved example
   still matches its schema.

## Decision

Option 3. `make examples` builds the images, starts the stack under test, loads the demo data, and runs a recorder in the
demo's container (plain Node, no package). The recorder calls the API as the panel calls it, through the panel's web
server with a person's session and its CSRF token, and with an API token where an operation takes one; it creates what
it needs (an organization of its own, a token with every scope it can grant, a member to invite, a wallet, a hold, a
payout and its batch, a proposal), so that each operation is called on something that exists. The worker's sealing and
the invariants' evaluation run once an hour while it records, so that it is the recorder that seals and evaluates. It
writes one file for each group of the API, in `docs/api/examples`: for each operation (`METHOD path`), its request
(method, path, credential, `Organization-Id`, headers and body) and its response (status, type and body).

The system's health is a picture of a live system: its events spread over the partitions of each topic by their
accounts' identifiers, which the API draws at random. So its example is recorded first, on the stack before the demo
data, when no event has been published yet, with the session of the owner of an organization registered for it, once
the worker has measured every consumer and every job.

Before writing, it makes them fixed: each identifier the run created becomes `019ae000-0000-7000-8000-` with its number of
appearance (the demo's fixed identifiers stay), and so do a message's or a trace's hexadecimal identifier and a page's
cursor, each with a numbered fake. Each instant moves to 2 December 2026. An instant of the recording becomes the
instant of the call it falls in, ten minutes into the hour plus five seconds for each call before it, so that what the
system does in the background while the recorder waits for it lands in the same call every time. An instant of the demo
data's loading becomes five minutes into the hour; one before the demo data becomes its rank among those; a midnight or
a whole hour keeps its distance from the recording's; and an expiry or a period's end keeps its distance from the
instant it is counted from. An instant that says when the worker last measured something becomes the hour's last
second, a webhook delivery's own instants become its event's, and an age is counted again from the instants it joins. A
duration measured in the background (how late a difference closed, how long a delivery's attempt took) becomes a fixed
one, and a merchant code, which the ledger draws at random, a fixed one too. Each secret becomes one that says it is not
real (`plt_EXAMPLE-not-a-real-token-1`), and each hash a fixed pattern. Before the reports and the deliveries, the
recorder waits until the worker measures every consumer caught up, so that what they show does not depend on how fast
the events travelled. Besides the operations, it records the errors a client meets most: a field that is not valid,
a missing permission, the same key with another body, and funds that do not reach. An operation it does not call, or
calls only to show its commonest error, carries its reason in the file: the rail's two operations take a signature only
the rail holds.

`make lint` fails when an example's request or response does not match its schema in the document, when an error is not
a problem of the catalogue with its status, and when an operation has no example of a call that worked and no reason.
Recording is not the CI's work: it needs the stack, and the CI checks the saved files.

## Consequences

- An example shows what the API answered: the reference shows its status, which the document does not yet say for every
  operation.
- A change to a schema that the saved examples no longer meet fails `make lint` until `make examples` records them again;
  a change of what the API answers without one of its schema shows only when they are recorded again.
- Recording takes minutes and needs the development stack down: it runs when the API changes, not on every change.
- Two recordings write the same files; the answers as they came are kept in `target/examples-raw`, to see what a
  difference between two recordings comes from.
- The health example shows a quiet system, every offset at zero; the dashboard and the invariants show the demo's.
- The examples carry synthetic data, set in Medellín, from the demo.
