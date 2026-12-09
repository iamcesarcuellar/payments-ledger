# 172. An attempt that did not reach its destination tells nothing of why

[Español](../es/adr/0172-an-unreachable-attempt-tells-nothing-of-why.md)

- Status: accepted
- Date: 2026-12-02

## Context

A delivery's attempts are shown to the organization: an attempt that was not answered said whether the time ran out or
the connection failed, with the client's error text and how long it took. Those differences are what scanning a
network needs: a refused port answers at once, a filtered one waits; an error text names what was on the other side.
Even with destinations kept outside the network (ADR 170), a destination should not be a tool to learn about what
listens where.

## Considered options

1. Keep the detail, since only public addresses are reached now.
2. Show a single outcome, `unreachable`, with no status, no duration and no text, for every attempt that got no answer;
   keep the reason in the worker's log, for whoever runs the service.

## Decision

Option 2, applied when the API answers, so attempts recorded before the change are shown the same way. A new attempt
without an answer is recorded with a generic text, and the worker's log keeps only the kind of failure, never the
client's message. An attempt that was answered shows its status and its duration as before.

## Consequences

- An organization learns that its receiver was not reached, and must look at its own side to know why.
- `outcome` takes `delivered`, `http_error` or `unreachable`; `timeout` and `connection_error` are no longer shown, and
  `durationMs` is null for an unreachable attempt: declared in `docs/api/declared-changes.md`.
