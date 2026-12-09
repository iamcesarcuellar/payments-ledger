# 120. Every page of the panel is loaded when it is first visited

[Español](../es/adr/0120-pages-loaded-by-route.md)

- Status: accepted
- Date: 2026-11-27

## Context

The panel was built into one JavaScript file: whoever opened it downloaded every screen, the simulator's included,
before seeing the first one.

## Considered options

1. Keep one file.
2. Split by hand into a few groups of pages.
3. Let each route load its page when it is first visited, through the router's lazy routes, so that the bundler makes one
   file per page.

## Decision

Option 3. The router declares every page as a lazy route; what the start needs (the shell, the session, the active
organization, the translations, the router and the query client) stays in the entry file. While a page loads, the shell
shows that it is loading; the first page of a visit shows the shared loading state. Measured in the panel's build
container (the build's own report of each file, before and after this change):

| | Files of JavaScript loaded at the start | Size | Gzip |
| --- | --- | --- | --- |
| Before | 1 (`index`) | 1,002.29 kB | 267.35 kB |
| After | 4 (`index`, `queries`, `useTranslation` and the bundler's runtime) | 686.57 kB | 215.94 kB |

Every page is a file of its own, 34 of them (the simulator's, 50.09 kB, is loaded only when it is visited); 93 files of
JavaScript in all.

## Consequences

- The start no longer brings the simulator nor a screen nobody opened.
- What it costs: a page's first visit waits for its file; the translations of every screen are still in the entry file,
  which is most of what it weighs.
