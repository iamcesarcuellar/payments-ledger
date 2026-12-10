# 148. Static analysis: every warning is an error, and a suppression says why

[Español](../es/adr/0148-static-analysis-every-warning-is-an-error.md)

- Status: accepted; amended by [ADR 187](0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md),
  [ADR 193](0193-the-chart-is-checked-without-a-cluster.md), [ADR 197](0197-the-local-environment-described-in-terraform.md),
  [ADR 253](0253-the-cloud-is-tested-without-an-account.md), [ADR 254](0254-the-cost-from-the-plan-and-public-prices.md),
  [ADR 258](0258-the-figures-their-raw-data-and-the-machines-sheet.md), [ADR 259](0259-the-benchmarks-of-the-core.md),
  [ADR 272](0272-a-short-front-page-that-leads-to-its-proofs.md), [ADR 273](0273-diagrams-as-text-generated-where-they-can-be.md),
  [ADR 277](0277-what-the-repository-keeps-of-the-captures.md), [ADR 278](0278-lists-that-come-from-the-code.md) and
  [ADR 279](0279-the-register-of-decisions-is-checked.md)
- Date: 2026-12-01

## Context

The code must pass a static analysis with no warning: Java's compiler and a defect analyzer, the format of the Java
sources, the panel's types, linter and format, and the files around the code (the Dockerfiles, the compose file, the
CI's workflows, the links of the documents and the OpenAPI document). The same command must run on a laptop and in the
CI, each tool in a container: nothing is installed on the host.

## Considered options

1. Each tool through its own build: Maven plugins and the panel's package scripts, each run when its build runs.
2. One make target that runs every check as a pinned tool in a container, every warning an error.

For Java's defect analyzer: Error Prone (a plugin of the compiler), SpotBugs (reads the bytecode) or PMD (rules over the
source). For the format of the Java sources: palantir-java-format or google-java-format, through Spotless.

## Decision

Option 2: `make lint` (`deploy/test/lint.sh`). Every check runs even when one before it failed, and the end names those
that failed; `LINT_ONLY=<check>,...` runs some of them. The CI's first job runs this same target (ADR 150).

- **Java.** The compiler runs with `-Xlint:all` and every warning fails the build, in every build of the backend and not
  only in `make lint`. Error Prone 2.53.0 runs inside the compiler in the profile `analysis`, its warnings errors as
  well: it sees the same types the compiler sees and costs no build of its own. SpotBugs would read the bytecode again
  and find much of what Error Prone finds; PMD is mostly about style, which the formatter settles.
- **Format.** Spotless with palantir-java-format for the Java sources: four spaces and 120 columns, the code's own style
  (google-java-format would rewrite every line to two spaces and 100 columns); Prettier for the panel. `make format`
  writes both; `make lint` only checks them.
- **The panel.** TypeScript in strict mode over its three projects (the application, its configuration and its tests);
  ESLint with typescript-eslint's rules that use the types and React's rules of hooks, with no warning allowed.
- **Around the code.** hadolint over the three Dockerfiles at its style threshold; `docker compose config` over every
  profile; actionlint over the workflows; lychee over every Markdown document, offline (the repository's own links and
  their anchors; outside addresses are not fetched); Spectral, with its OpenAPI rules, over `docs/api/openapi.json`,
  any finding a failure.
- **A warning is fixed in the code.** A suppression is allowed only with its reason written beside it, and each one is
  listed here:
  - Error Prone's `ArrayRecordComponent`, off for the whole backend (`backend/pom.xml`): the records that hold an array
    carry bytes from one call to the next (a file, a message, a body, a hash); none of them is a value whose equality
    the code relies on, and copying the bytes into a type of their own would only cost.
  - Error Prone leaves out the folders named `jmh_generated` (`backend/pom.xml`): JMH writes that code to measure the
    benchmarks (ADR 259) and does not mark it as generated, and nobody here can change it.
  - `ImmutableEnumChecker` on `Invariant.parts`: each constant passes `List.of`, which cannot change; Error Prone deems
    only Guava's lists immutable.
  - `unchecked` on `Idempotency.answer`: the body is the stored bytes of the first answer, whatever type the endpoint
    declares; the cast only names that type.
  - ESLint's rules that need types do not apply to `web/eslint.config.js`, which is JavaScript that no TypeScript
    project includes.
  - The panel's own rule that keeps `fetch` out of its code is off in `web/src/lib`, the one place where requests are
    made, so that a write asked for twice while on its way is sent once (ADR 146).
  - The shell scripts carry directives for ShellCheck only where words are split on purpose (`SC2086`, `SC2046`) or
    where another shell expands a variable (`SC2016`), each with its reason on the same line; `make lint` fails on a
    directive without one. ShellCheck itself is not one of the checks of `make lint`.

## Consequences

- A new warning of any of these tools fails the CI, and fixing it belongs to the change that brought it.
- Error Prone runs only in `make lint`: the other builds compile once, without it.
- The tools are pinned in `backend/pom.xml`, `web/package.json` and `compose.yaml`, and updated by hand (ADR 150).
- lychee does not fetch outside addresses: a link to another site that moves is not found by the CI.
- The format was applied once to every source, in a change of its own with nothing else in it.
