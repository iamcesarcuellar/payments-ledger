# 125. Property tests with a small harness of our own

[Español](../es/adr/0125-properties-with-a-harness-of-our-own.md)

- Status: accepted
- Date: 2026-11-28

## Context

Property tests need operations generated at random, a seed that reproduces a failure, generators that lean towards the
edges (zero, one, the largest amount, the limit), a counterexample that stays in the repository as a fixed case, and a
count of what was tried.

## Considered options

1. A property-testing library on its own test engine.
2. A harness of a few classes on JUnit, the engine the tests already use.

## Decision

Option 2. Only JUnit and AssertJ are used, in the versions that Spring Boot's parent manages; no other dependency enters.
The run has one seed (printed in its summary and given back with `SEED=` or `-Dledger.tests.seed=`); each property
derives its own from the run's seed and its name, and each case from the property's, so one case can be run again alone.
Generators pick an edge value with a fixed share of the draws. A failure prints the property, the case, its seed and the
operations that failed; that counterexample is then added to the property's fixed cases, which run before the random ones
in every run.

## Consequences

- Nothing to learn or update besides JUnit, and the same summary for every set.
- No automatic shrinking: a counterexample is reduced by hand before it becomes a fixed case.
- Property tests explore randomly generated cases and are not exhaustive.
