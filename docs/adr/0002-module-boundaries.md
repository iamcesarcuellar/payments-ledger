# 2. Module boundaries: Maven modules now, architecture tests on top

[Español](../es/adr/0002-module-boundaries.md)

- Status: accepted; amended by [ADR 67](0067-the-simulated-bank.md), [ADR 90](0090-settlement-files-through-a-mailbox-one-effect-each.md) and [ADR 142](0142-contracts-live-in-the-repository-and-are-compared-with-main.md)
- Date: 2026-11-26

## Context

Eight domain modules (identity, accounts, ledger, payments, payouts, pricing, reconciliation,
webhooks) share one JVM inside `ledger-api`. Without enforcement, any class can reach any other, and
the money path ends up depending on administrative code or the other way round.

## Considered options

1. Packages only, with naming conventions.
2. Spring Modulith, verifying package-level modules inside one artifact.
3. One Maven module per domain, plus architecture tests (ArchUnit) for the rules Maven cannot express.

## Decision

Option 3. Each domain is a Maven module under `backend/domain/`; a module can only use what its
`pom.xml` declares, so an undeclared dependency does not compile. Inside a module, the top-level
package is its public API, `internal` holds the implementation and `web` the HTTP adapters.
Architecture tests will check what the compiler cannot: no access to another module's `internal`
package, no cycles, and services that only assemble modules.

## Consequences

- The coarse boundary holds from the first commit, at compile time and for free.
- The fine-grained rules wait for the architecture tests; until then they rest on review.
- Modules that have no code yet are declared and empty, so their place exists before their content.
