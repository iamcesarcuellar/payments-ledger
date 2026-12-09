# 231. The API changes first; the panel, the worker and the simulator after it held

[Español](../es/adr/0231-the-api-changes-first-then-the-panel.md)

- Status: accepted
- Date: 2026-12-05

## Context

The panel is a separate application that talks to the API only over HTTP: its web server forwards `/api` to the
API's Service ([ADR 190](0190-the-charts-shape-and-what-it-leaves-outside.md)). During a change the panel and the API of
different versions may meet: a page loaded from one version calls the API of the other. Sessions live in the database
and the CSRF token is a cookie the client sends back, so a session survives a switch of either.

## Considered options

1. Switch the four services together: a panel of the new version may call an API that is then undone, and talk to the
   version before after all.
2. The panel first: a new panel would call the API before, which does not know what the new one added.
3. The API first; the panel, the worker and the simulator only once the API's change has held.

## Decision

Option 3. The API's Rollout switches by itself once its analysis before holds; the panel's, the worker's and the
simulator's wait, their new pods up beside the ones that serve, until the change command tells them to switch, once the
API's analysis after has held too (`versions.sh`, [ADR 234](0234-the-commands-of-the-changes-of-version.md)). If the
API's change is undone, they never switch. A panel of the version before may meet the new API for the length of the
change; a new panel never meets an API that may still be undone.

The API never breaks what it published: the contracts' check compares every change's OpenAPI document with main's.

## Consequences

- The rehearsal's good change stops once the API's change held and the panel's has not, and checks it: the panel of
  the version before, with a session the API before gave, reads every published read without a parameter through its
  forwarding, which now reaches the new API, each answering as it did before, and writes once
  (`deploy/test/versions/panel.mjs`, [ADR 233](0233-the-rehearsals-fault-and-its-checks.md)).
- The panel's readiness still does not follow the API's: the analyses measure the API.
- A change ends a little later: the panel, the worker and the simulator switch after the analysis after.
