# 271. The code analysis runs on every branch

[Español](../es/adr/0271-the-code-analysis-runs-on-every-branch.md)

- Status: accepted; amends [ADR 150](0150-the-ci-runs-the-make-targets-and-guards-the-way-to-main.md)
- Date: 2026-12-08

## Context

GitHub's code analysis (CodeQL) ran on pushes to main, on pull requests and once a week. A change reaches main from a
branch, by fast-forward, with no pull request of its own (ADR 150): the analysis saw it for the first time once it was on
main. Two alerts were found there, and they cost another change and another whole run of the CI.

## Considered options

1. Leave it: main is analysed, and an alert is fixed by the next change.
2. Open a pull request for each change, so that the analysis runs on it.
3. Run it on the push of any branch.

## Decision

Option 3: `codeql.yml` runs on the push of every branch but Dependabot's (`dependabot/**`), whose changes their pull
request already analyses, and whose pushes get a token that may not keep results. Before main moves, the alerts that the
branch brings are read, and main does not move with one of them. An alert is fixed in the code; it is not dismissed.

It is still apart from the CI: none of the jobs that main's rules require, and none of their time.

## Consequences

- An alert is found before the code that brings it is on main.
- Main's rules do not require the analysis: reading its alerts is a step of whoever moves main, not a rule of GitHub's.
- The analysis runs twice for a change: on its branch and on main.
