# 169. The panel puts no HTML, code or address made of data into the page

[Español](../es/adr/0169-the-panel-puts-no-html-made-of-data-into-the-page.md)

- Status: accepted
- Date: 2026-12-02

## Context

React writes text as text, which is why a name such as `<img src=x onerror=…>` shows as those characters. But React
also lets code write HTML (`dangerouslySetInnerHTML`, `innerHTML`, `document.write`), and an address made of data
(`href={…}`, `window.open`, `location`) can be a `javascript:` address. The content security policy forbids inline code
(ADR 163), yet HTML injected into the page could still change what a person sees or sends. Nothing checked that the code
stayed away from those ways.

## Considered options

1. Review.
2. A plugin of security rules for ESLint: a new dependency, most of whose rules are about servers.
3. Rules of ESLint's own: `no-restricted-syntax` against every way of writing HTML or an address made of data, and
   `no-eval`, `no-new-func` and `no-script-url`, which `make lint` runs with warnings as errors.

## Decision

Option 3: no new dependency. An attribute that takes an address on any element (`href`, `src`, `srcSet`, `formAction`,
`xlinkHref`), or `action` on an element of the page, may not take an expression; the panel moves between its routes
with the router, never to an address made of data. A test in the browser gives a wallet a name made of HTML and checks
that the page shows its text and that nothing of it runs.

## Consequences

- A link to an address that changes, if the panel ever needs one, goes through a function of its own that checks the
  scheme, and the rule is told about it in the same change.
- The rules read the panel's code, not the code of its libraries.
