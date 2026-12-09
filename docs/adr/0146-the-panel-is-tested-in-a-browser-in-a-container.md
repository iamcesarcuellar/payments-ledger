# 146. The panel is tested in a real browser, in a container, against the stack under test

[Español](../es/adr/0146-the-panel-is-tested-in-a-browser-in-a-container.md)

- Status: accepted
- Date: 2026-12-01

## Context

The panel had no tests of its own. Its critical paths (receiving a payment, refunding it, paying out through a batch,
approving an adjustment, a token shown once) and its edge cases (a double click, a slow or lost answer, two tabs, a
session that ends) only show in a browser that talks to the real API. Nothing may be installed on the host.

## Considered options

1. Unit tests of the components only, with a simulated DOM.
2. A browser automation tool run on the host.
3. Unit tests for the panel's logic, and a browser in a pinned container image driving the panel of the stack under
   test (ADR 143), with its demo data.

## Decision

Option 3, run by `make test-web`.

- **Unit tests** (Vitest) cover the panel's own logic: money and its parsing, rates and delays, the decisions a screen
  takes from an answer, formats, and that the lists of routes and dialogs the browser walks are the router's and the
  dialogs' own. They run in the panel's tools' container, with their coverage.
- **The browser** is Chromium from the Playwright image of the exact version `web/package.json` pins, on the stack's
  network, against the panel's server, which forwards `/api` to the API as it does in development. Nothing is
  published on the host.
- **The paths** sign in as the demo's people, one per role, and make their own data with unique values, so a test never
  depends on another's.
- **The edge cases** are one test each: a double click and a double submit send one request; a slow answer disables
  the button and says it is waiting; a lost answer is retried with the same idempotency key and makes one record;
  the answer of an older search never replaces a newer one; the same action in two tabs happens once and the other
  tab shows it; a session signed out in another tab leaves the person able to go on after signing in; an ended session
  sends the person to sign in and back, and a permission the role lacks is said on its screen instead. The network's
  conditions are made by intercepting requests in the browser, never by waiting a fixed time.
- **One effect per write, by construction.** Every request of the panel goes through one function of `src/lib`, and the
  linter refuses a request made anywhere else. There, a write asked for again while the same one is still on its way
  (the same method, path, organization, idempotency key and body) shares the first one's answer and sends nothing
  more. So a double click, a double submit or a dialog confirmed twice has one effect and shows one outcome in every
  action that writes, also in the state transitions that carry no idempotency key; the browser tests show it on a form
  and on a transition, and a unit test shows the function itself. A retry after a lost answer sends the same body, so
  the same key: a form keeps what it computed for the first attempt, such as a token's expiry.
- **No test retries**: a test that passes only sometimes is a defect. A failure keeps its trace and report for the CI.

## Consequences

- One engine is tested, Chromium; the panel is not checked in Firefox or WebKit.
- A run needs the stack under test, so it takes minutes and needs the development stack down.
- The browser image is large and is pulled once per machine; its version moves only with `@playwright/test`.
