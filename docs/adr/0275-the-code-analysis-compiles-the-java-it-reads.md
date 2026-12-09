# 275. The code analysis compiles the Java it reads

[Español](../es/adr/0275-the-code-analysis-compiles-the-java-it-reads.md)

- Status: accepted; amends [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md),
  [ADR 256](0256-load-with-k6-and-the-core-with-jmh.md) and [ADR 259](0259-the-benchmarks-of-the-core.md)
- Date: 2026-12-08

## Context

GitHub's code analysis (CodeQL) read the Java without building it. For the types of the libraries it ran the Maven wrapper,
which downloads Maven from Maven's public repository, and that repository refuses the runners' shared addresses for minutes at
a time (ADR 150). When the download failed, the analysis went on without the libraries and ended green, and where it could not
tell what a call does it saw an alert: five, in the tests' code, that the next run on the same commit did not have. It happened
in five of twelve runs. Main does not move with an alert that its branch brings (ADR 271), so a false one costs what a true one
does.

## Considered options

1. Leave it unbuilt, with Maven already on the runner, and fail when the analysis's log says that it went on without the
   libraries: it downloads them with a client of its own, from the repository that refuses it, and the wording of a log is the
   only sign that it could not.
2. Change the five lines of the tests that it marks: the next analysis without libraries marks others.
3. Compile the Java where the analysis sees it.

## Decision

Option 3. On the runner, `codeql.yml` compiles every Java file of the repository while the analysis watches the compiler, and
the analysis reads what was compiled:

- **With what is already there**: the runner's own JDK 25, and the Maven repository that the CI's static analysis keeps on main
  (ADR 224), which holds Maven and every library of the product, of its tests and of its benchmarks. What that lacks comes from
  the CI's mirror.
- **A missing library is a failure**: the code does not compile, and the analysis does not run.
- **Nothing is left out**: Maven compiles the modules with their tests and the benchmarks, and the compiler the two files that
  are in no module (ADR 233). After the analysis, a step fails if there is a Java file of the repository that it did not read.

The TypeScript is read as before: it needs no building. The rules are the same ones, over the same folders.

## Consequences

- An alert on a branch is about the branch's code, not about what could be downloaded that minute.
- The compilation runs on the runner, not in a container as the CI's jobs do (ADR 150): the analysis sees only the compilers of
  the machine it runs on.
- A Java file outside Maven's modules fails the analysis until `codeql.yml` compiles it too.
