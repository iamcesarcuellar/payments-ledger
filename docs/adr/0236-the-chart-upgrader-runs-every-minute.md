# 236. The charts' upgrade runs every minute, not only when the API starts

[Español](../es/adr/0236-the-chart-upgrader-runs-every-minute.md)

- Status: accepted; amends [ADR 16](0016-starter-chart-with-the-organization.md)
- Date: 2026-12-05

## Context

Each chart of accounts records the version of the starter catalogue it was written with, and the API brought every
chart up to the current version when it started ([ADR 16](0016-starter-chart-with-the-organization.md)). During a change
of version both versions run at once: the version before goes on creating organizations, with its older catalogue,
after the new version's API started. Their charts would stay a version behind until the next start of an API, which in
the blue-green form is the next change of version.

## Considered options

1. Leave them to the next start.
2. A migration of the database that adds the new accounts: the catalogue exists in code, once, and a migration would
   repeat it in SQL.
3. The API runs the same upgrade again at a fixed delay while it runs.

## Decision

Option 3. After its upgrade at start, the API runs it again every minute (`ledger.accounts.upgrade-charts-every`). It
takes the charts behind the catalogue in batches with `FOR UPDATE SKIP LOCKED`, so the APIs of both versions may run it
at once; an API of the version before, whose catalogue is older, finds nothing to do.

## Consequences

- An organization created by the version before during a change has the new version's chart within a minute.
- Each round reads the charts behind the catalogue; when there are none it costs that one read.
- `ChartCaughtUpTest`, one of the backend's edge cases, puts a chart one version back and requires the running API to
  bring it up to date without a restart.
