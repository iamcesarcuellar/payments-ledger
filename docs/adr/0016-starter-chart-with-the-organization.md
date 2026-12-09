# 16. The starter chart is written with the organization, and a versioned catalogue upgrades old charts

[Español](../es/adr/0016-starter-chart-with-the-organization.md)

- Status: accepted; amended by [ADR 236](0236-the-chart-upgrader-runs-every-minute.md)
- Date: 2026-11-26

## Context

Every organization needs its system accounts from its first moment: a wallet created a second after
registration must find its wallet group. Organizations are created by the identity module, which
must not depend on accounts. Later work will add system accounts, and organizations that exist by
then must receive them too.

## Considered options

1. Identity calls the accounts module directly when it creates an organization.
2. An after-commit event, with the chart written in a transaction of its own.
3. An event published inside the creating transaction and answered synchronously by accounts, plus a
   catalogue version per chart that the API brings up to date when it starts.

## Decision

Option 3. Identity publishes `OrganizationCreated` from the one place where organizations are born
(registration and creation both go through it), after flushing its rows. Accounts answers with a
plain `@EventListener`, in the same transaction: it writes the chart row and every system account.
If that fails, the organization is not created either.

The catalogue is a list in code (`StarterChart`) with a version number. Each chart row records the
version it holds. To add a system account, a change appends it to the list and raises the version; when
the API starts, before it takes traffic, it locks outdated charts in batches (`FOR UPDATE SKIP
LOCKED`, so several instances can start together) and adds whatever each one lacks. The migration
that created the accounts schema registered every existing organization at version 0, so they got
the whole starter chart the same way. Codes reserved to system accounts (ADR 14) mean an added
account never collides with one an organization created.

## Consequences

- No organization exists without its chart, and identity knows nothing about accounts.
- The catalogue exists once, in code; no migration repeats it in SQL.
- An organization created by an older instance during a rolling deployment gets the new accounts at
  the next start of the API, not at once.
- Organizations must be created through identity's services: a row inserted by hand gets no chart.
