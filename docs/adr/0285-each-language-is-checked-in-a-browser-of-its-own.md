# 285. The panel's mechanical check runs each language in a browser of its own, at once

[Español](../es/adr/0285-each-language-is-checked-in-a-browser-of-its-own.md)

- Status: accepted
- Date: 2026-12-09

## Context

The mechanical check of the interface measures every route, every dialog and the states of every screen that reads, at
four widths ([ADR 147](0147-the-interface-is-checked-by-measuring-the-dom.md)), in each language of the panel. With the
Spanish ([ADR 283](0283-the-panel-speaks-its-readers-language.md)) it measures everything twice. In the first run with
both languages, the step of the panel's tests in a browser took 557 seconds, of which the check took 241 in English and
263 in Spanish, one after the other; and the job that runs them, which stopped after that step, had taken 828 seconds,
against 836 for the longest job of that run. That job may not become the longest of the CI. Its browser runs in a container of 2 GB
([ADR 146](0146-the-panel-is-tested-in-a-browser-in-a-container.md)).

## Considered options

1. One browser for everything, as before. The job grows by the check's time for each language.
2. Two of Playwright's workers in the same container. Each starts a browser of its own, and two do not fit in its 2 GB;
   raising the limit gives up the budget of one browser.
3. The check of each language in a browser of its own, each in a container of its own with the same limit, all of them
   at once; the other files of tests before and after it, in the order they ran.
4. Fewer widths or fewer screens in the second language. It checks less, so it is not an option.

## Decision

Option 3. The check only reads: what it needs to open a dialog, an account, a hold and an invitation, each run makes for
itself, with names of its own, and it confirms nothing. So two runs at once do not see each other's changes. The files
that write run before the check, as they did; the panel's security runs after it, as it did, because it leaves names
made of HTML on the screens that the check measures.

`make test-web` runs the files that come before the check, then one browser per language with
`LEDGER_LAYOUT_LANGUAGES` set to that language, all at once, then the files that come after it. Each run is named by
`LEDGER_BROWSER_RUN` and keeps its own results and report in `web/test-results`. Each container writes the most memory it
took, and the summary of the run says it under its step. `PLAYWRIGHT_ARGS` still runs what it names in one browser, with
every language.

## Consequences

- The step takes about as long as the longest language's check, plus the files before and after it, instead of the sum
  of the languages.
- The runner's four processors are shared by two browsers at once, so each check takes somewhat longer than alone.
- Each container keeps its limit of 2 GB, and the summary shows how much of it each one took.
- A third language adds a third browser at once, which the runner's memory has to hold.
- The lines of the browsers that run at once are mixed in the log; each test's title names its language.
