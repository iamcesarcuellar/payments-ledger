# 142. Contracts live in the repository and are compared with main

[Español](../es/adr/0142-contracts-live-in-the-repository-and-are-compared-with-main.md)

- Status: accepted; amends [ADR 2](0002-module-boundaries.md) and [ADR 80](0080-event-schemas-in-the-repository.md)
- Date: 2026-12-01

## Context

Four things leave the system and are relied on by clients: the HTTP API under `/api/v1`, the events' bodies, the
webhooks' deliveries and the problem types of its errors. The API described itself only while it ran; the events'
schemas were checked only against the events the in-process tests produced; nothing compared what a branch publishes
with what main publishes, so an incompatible change could reach main unnoticed.

## Considered options

1. Review each change by hand.
2. A hosted schema registry or API comparison service.
3. Every contract as a file of the repository, written or checked by a command, and compared with main's by free tools
   run in containers.

## Decision

Option 3: no paid service, no external registry.

- **The API.** `make openapi` writes `docs/api/openapi.json` from what the API serves, with its keys in order so that a
  change shows as a readable diff. A test of the full stack checks that the API serves exactly that file.
  `make test-contracts` compares it with main's using oasdiff (Apache-2.0, a pinned image) and fails on every change of
  level error or warning that `docs/api/declared-changes.md` does not declare; an optional field removed from a response,
  which oasdiff reports only as information, is raised to an error (`deploy/test/oasdiff-levels.txt`). An incompatible
  change is one an existing client
  would notice: an operation, parameter, response field or enum value removed or renamed, a request made stricter (a
  new required field or parameter, a narrower type or range), or a response made looser in a way a client must handle.
  The guide's section "What changes within /api/v1" says the same in words.
- **The events.** Every event the tests produce, in the test application and in the full stack, is validated against
  its schema of `docs/events/schemas` (JSON Schema 2020-12). The compatibility check compares each schema version that
  main has with the branch's: a version may only gain optional fields. Anything else needs a new version of the type,
  or a line in `docs/events/declared-changes.txt` that names the path and says why.
- **The problems.** `docs/api/problems.md` and the code must name the same types. A run of every set of tests counts
  the types it provoked and fails when a documented one was never provoked, or when the API answered one the
  catalog does not have; the few that only the full stack can provoke are provoked by its own tests. A type no
  request of today's configuration can reach (`access-denied`, the answer to an access refusal of the security
  filters, which no rule produces today) is listed in the tests with its reason, and a unit test checks that its
  answer is the documented one.
- **The webhooks.** Both examples of verification in `docs/events/webhooks.md`, the Java one and the shell one, are run
  by a test of the full stack against a real delivery, and must accept it and refuse it once one byte changes.
- **The boundaries.** An architecture test keeps each domain module to its own package, its events and the seams the
  decisions name, and each module's SQL to its own schema.

## Consequences

- An incompatible change fails the CI unless it is declared, with a date and a reason, or published as a new version.
- The documents in the repository are what the CI checks, so they cannot drift from the code without a red run.
- What counts as incompatible in the API is what oasdiff reports as an error or a warning, with the levels this
  repository raises where oasdiff's own would let a client notice a change. A report that is not a real break is
  declared with its reason, not hidden.
- The first comparison has nothing to compare against: main publishes no document yet, and the check says so.
- Only a failed test of the schemas is an incompatible change of the events: a run that stops before its tests (Maven
  not fetched, the code not compiled), or that ends without running any, compared nothing, and the command fails saying
  so. It checks these verdicts first, against a stand-in for Docker (`deploy/test/contracts-verdicts.sh`).
