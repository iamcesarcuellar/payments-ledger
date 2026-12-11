# 302. Dependabot proposes version updates once a month

[Español](../es/adr/0302-dependabot-proposes-version-updates-once-a-month.md)

- Status: accepted; amends [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md) and
  [ADR 187](0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md)
- Date: 2026-12-11

## Context

Dependabot read the repository's four ecosystems every Monday ([ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md),
[ADR 187](0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md)): Maven, the panel's packages, the images'
bases with FFmpeg's pin, and GitHub's actions. None of its pull requests is merged: each update is applied by hand on a
branch, goes through the CI and reaches main by a fast-forward. Each round asks for a branch, a run of the CI and a
review, and with version 1.0.0 out, nobody attends the repository every week: a round that waits is overtaken by the
next one, and the requests left open age against a main that moves.

The updates that close a vulnerability do not depend on that calendar. Dependabot's security updates are switched on in
the repository's settings and come when an alert is raised, and `make audit` fails every push on a known finding of
high or critical severity ([ADR 182](0182-what-a-finding-breaks-and-how-an-exception-is-kept.md)).

## Considered options

1. Keep the weekly round.
2. A monthly round, with the same groups, limits and held-back updates.
3. No version updates: each dependency updated by hand when someone thinks of it.

## Decision

Option 2. In `.github/dependabot.yml`, each ecosystem is read once a month, on the first day, at 06:00 in Bogotá, with
its group (`backend`, `panel`, `images` and `actions`) and at most two open requests; the updates held back keep their
reasons and their review dates (ADR 182, 204). Security updates stay switched on, apart from this calendar.

## Consequences

- A new version of a dependency, an action or a base waits up to a month to be proposed. A vulnerability does not wait
  for it: its alert, its security update and `make audit` come when it is published.
- A base's system patches arrive with its next digest at most a month later, unless a finding fails `make audit`
  first (ADR 187).
- The rule of ADR 204 stays: a new Java arrives through a change made for it, never through a routine update.
