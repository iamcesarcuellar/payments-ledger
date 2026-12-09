# 136. Sessions are deleted a week after they end

[Español](../es/adr/0136-old-sessions-are-deleted.md)

- Status: accepted
- Date: 2026-11-28

## Context

A session ends when it is revoked (sign-out, or a member removed) or when it passes its idle or absolute limit (ADR 4).
An ended session is refused at once, but its row stayed in `identity.sessions` for good.

## Considered options

1. Keep every session.
2. Delete them when they end.
3. Delete them a while after they end, from the worker.

## Decision

Option 3. The worker deletes, every hour and in batches, the sessions that were revoked, or whose absolute limit
passed, more than a retention ago (`ledger.identity.sessions.purge.retention`, a week by default), in explicit SQL from
identity's `jobs` package; the API never does. The week keeps a recent session at hand for whoever looks into a sign-in.

## Consequences

- The table holds the sessions of the last weeks, not of every day the product ran.
- A deleted session answers as an ended one always did: 401.
