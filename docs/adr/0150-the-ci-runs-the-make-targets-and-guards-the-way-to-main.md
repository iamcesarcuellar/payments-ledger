# 150. The CI runs the repository's make targets, and guards the way to main

[Español](../es/adr/0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md)

- Status: accepted; amended by [ADR 182](0182-what-a-finding-breaks-and-how-an-exception-is-kept.md),
  [ADR 187](0187-image-bases-pinned-by-digest-and-patched-by-a-new-base.md), [ADR 189](0189-an-inventory-of-components-checked-against-the-licences.md),
  [ADR 203](0203-the-clusters-commands-and-the-deployment-rehearsal.md), [ADR 222](0222-the-stack-job-pulls-the-observability-image.md),
  [ADR 224](0224-only-mains-runs-write-the-ci-caches.md), [ADR 227](0227-every-migration-leaves-the-version-before-working.md),
  [ADR 235](0235-the-ci-rehearses-the-changes-of-version.md), [ADR 237](0237-the-long-runs-note-the-runners-own-speed.md),
  [ADR 271](0271-the-code-analysis-runs-on-every-branch.md), [ADR 275](0275-the-code-analysis-compiles-the-java-it-reads.md),
  [ADR 281](0281-the-ci-keeps-each-long-jobs-summary-with-every-run.md) and
  [ADR 302](0302-dependabot-proposes-version-updates-once-a-month.md)
- Date: 2026-12-01

## Context

From the day the repository is public, a change reaches main only after the CI passes on a branch, and main moves by
fast-forward with signed commits. The CI must run what a laptop runs, with no secret, with the least access each job
needs, and within a time that is set in advance. The static analysis (ADR 148), the core's tests and their coverage
(ADR 149), the full stack (ADR 143), the contracts (ADR 142), the panel (ADR 146, 147), and the dependencies, licenses,
secrets and images each need a job.

## Considered options

1. A CI made of the marketplace's actions (to set up Java, Node and Docker, to build images, to scan them), with the
   commands written again in the workflow.
2. Every job runs a make target of the repository, in containers, as it runs on a laptop; the workflow only checks the
   code out, keeps the caches and keeps the reports, with GitHub's own actions pinned by their full commit.

## Decision

Option 2. A failure in the CI is reproduced on a laptop by the same make target.

- **The workflow** (`.github/workflows/ci.yml`) runs on every push to any branch, on every pull request and by hand.
  Its jobs: static analysis (`make lint`), the core's tests with their coverage (`make coverage`), the full stack
  (`make test-stack`), the contracts against main (`make test-contracts`), the panel (`make test-web`), and the
  dependencies, licenses, secrets and images (`make audit`).
- **`make audit`** (`deploy/test/audit.sh`): Trivy looks for known vulnerabilities of high or critical severity that
  have a fixed version, in the poms, in the panel's lockfile and in the four images this project builds (read from
  files that `docker save` writes, never through the Docker socket), and for licenses of its forbidden and restricted
  categories among the dependencies; gitleaks looks for secrets in the whole history of every branch and in the changes
  not committed yet. Trivy downloads its database of vulnerabilities when it runs (public, no account), and reads the
  dependencies' poms from the project's own Maven repository, never from Maven's public repositories, which answer a
  scanner's many requests by refusing the address for a while. What gitleaks flags that is no secret (identifiers of
  the documents' examples, made-up values of the tests) is allowed in `.gitleaks.toml`, each with its reason; no rule is
  switched off. The licenses Trivy flags that do not bind this project's own (libraries offered under a choice of
  licenses, or under the GPL with the Classpath Exception) are accepted in `.trivyignore.yaml`, each with its reason; a
  vulnerability is never accepted there. The panel's licenses are read from its packages, not from the system of the
  tools' image, which ships nowhere.
- **The images' packages.** The images this project builds bring their base image's packages to the fixes Alpine has
  published when they are built, so that a fix reaches them before the base image is rebuilt; and the backend pins the
  versions of the compression libraries the Kafka clients bring, at the ones that fix their known vulnerabilities.
- **Actions.** Only GitHub's own: `actions/checkout`, `actions/cache` and `actions/upload-artifact`, and
  `github/codeql-action` in its own workflow, each pinned by its full commit with its version beside it.
- **Access.** The workflow grants nothing by default; each job reads the repository (`contents: read`) and nothing
  more, and the code analysis also writes its findings (`security-events: write`). No job uses a secret, and the
  checkout keeps no credential.
- **Time.** Each job has its limit (20 to 60 minutes) and the jobs run side by side, so a complete run fits in 60
  minutes, the limit of the longest jobs. A new run of a branch or a pull request cancels the one before.
- **Caches.** Maven's repository, per job: every run that is not cancelled saves it under a key of its own (the poms'
  fingerprint and the run), failed or not, and the next run restores the latest, so that a run that stops before its
  dependencies are in place never leaves its incomplete repository in the place of a complete one; GitHub evicts the
  older ones as they go unused. A run of main does not see the caches of the branches, so the first run of main starts
  with none. And the images `compose.yaml` pins, per job, keyed by `compose.yaml`, written by
  `make ci-images-save` and loaded by `make ci-images-load`. The images this project builds are built again by every
  run. Keeping a cache is never a check: one that cannot be kept does not fail the job.
- **Maven and the dependencies.** Maven's public repository refuses the runners' shared addresses for minutes at a
  time: it answered 429, and at times a 404 for a file it serves, to the wrapper's download of Maven and, in the first
  run of main, which had no cache, to the first pom Maven asked for, after Maven had tried again. In the CI both come
  from a public mirror of that repository: the wrapper downloads Maven from it (`MVNW_REPOURL`, a setting of the
  wrapper's own) and checks the download against the checksum `maven-wrapper.properties` pins, so the file is the same;
  and Maven reads every dependency and plugin through it (`MAVEN_ARGS`, Maven's own setting, naming the settings of
  that mirror in `.mvn/central-mirror.xml`). `compose.yaml` passes both to the images' build and to the tests'
  containers. On a laptop both are empty, and Maven and the dependencies come from Maven's public repository; the
  images' build tries the wrapper's download again with growing waits.
- **Reports.** When a job fails, it keeps its reports for five days: the tests' reports, the stack's logs and marks, the
  contracts' reports, and the browser's traces.
- **Apart from the CI.** GitHub's code analysis (CodeQL) of the Java and the TypeScript, without building them, on main,
  on pull requests and weekly (`codeql.yml`); and the check against the official ISO 20022 schemas by hand only
  (`iso20022.yml`), which main does not require because it depends on a third party's site that today refuses
  automated downloads (ADR 145): run on a schedule, it would fail every time and ask that site for nothing.
- **Dependabot.** Its security updates are on; its version updates come weekly, grouped by ecosystem, with at most two
  open requests each (`.github/dependabot.yml`), for Maven, the panel's packages and GitHub's actions. Its pull requests
  are read, never merged: each update is applied by hand on a branch, with the package manager of its ecosystem, and
  goes through the CI like any other change; an update that cannot be applied is kept out of its proposals by a rule of
  `dependabot.yml` that says why. TypeScript stays below 6.1 while typescript-eslint, which the panel's linter uses for
  its rules with types, supports nothing newer. The images are not in its configuration: it reads the ones
  `compose.yaml` pins but cannot write the anchors that hold them, and every run it made over them failed.
- **The way to main.** A branch, the CI green on it, and main moved by fast-forward to its last commit. The rules of main
  require signed commits and a linear history, refuse a force push and a deletion, and require the CI's jobs. No pull
  request is merged or closed by hand, and no job of the CI is run again: a failure is read in its log, fixed, and a new
  commit goes to the branch.

## Consequences

- The workflow holds no logic of its own to keep in step with the laptop's: changing a check means changing its make
  target.
- Images are pulled again only when `compose.yaml` changes or a cache is evicted; the images this project builds, and
  the dependencies inside them, are built on every run.
- The check against the ISO 20022 schemas can fail for reasons outside the repository without blocking main.
- The CI depends on a public mirror for Maven and for every dependency, and gets what that mirror serves: a version
  published a moment ago may reach it later. If the mirror goes away, `MVNW_REPOURL` and the mirror's address in
  `.mvn/central-mirror.xml` change, or `MVNW_REPOURL` and `MAVEN_ARGS` leave the workflow, and the CI reads Maven's
  public repository again.
- The images are pinned in anchors of `compose.yaml`, and the Dockerfiles receive them as arguments, with no tag in
  their `FROM` lines. Dependabot does not watch them: an image is updated by hand when `make audit` reports it or a new
  version is wanted.
