# 141. A period that does not start before it ends is refused

[Español](../es/adr/0141-a-period-that-does-not-start-before-it-ends-is-refused.md)

- Status: accepted
- Date: 2026-12-01

## Context

Lists and reports take a period [from, to). The reports, the summary of an account's movements and the entries list
refused a period that did not start before it ended, each with its own sentence; the lists of movements, payments and
payouts took it and answered an empty page. A client could not tell a period it wrote backwards from a period with
nothing in it.

## Considered options

1. Answer an empty page everywhere: a period that ends before it starts holds nothing.
2. Refuse it everywhere, with one problem.

## Decision

Option 2. Every list and report that takes a period refuses one whose `from` is not before its `to` with the same
problem: `400 invalid-parameter` on the parameter `to`, with one sentence, through one check in the common module. A
list whose `to` is absent has no end and takes any `from`; a summary or a report whose `to` is absent ends now, so its
`from` must be before now.

## Consequences

- A period written backwards is told at once, whichever list or report reads it.
- A client that sent such periods to a list and expected an empty page now gets 400.
