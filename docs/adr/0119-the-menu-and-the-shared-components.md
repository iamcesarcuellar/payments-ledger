# 119. One menu by groups, and shared components for every state, table, list and confirmation

[Español](../es/adr/0119-the-menu-and-the-shared-components.md)

- Status: accepted; amended by [ADR 205](0205-a-person-changes-their-own-password.md)
- Date: 2026-11-27

## Context

The panel grew one screen at a time: a flat menu, each page with its own markup for loading, errors and
empty lists, its own table and "load more", the browser's confirmation box, and its own way of showing dates, identifiers
and who did something.

## Considered options

1. Leave each page as it is and align them by eye.
2. A component library.
3. A small set of the panel's own components that every page uses, so that the rules hold by construction.

## Decision

Option 3, with no new dependency.

- The menu has groups, the dashboard first: Overview (Dashboard), Ledger (Accounts, Wallets, Entries, Holds, Seals),
  Money in and out (Payments, Payouts, Pricing), Control (Reconciliation, Reports, System health), Integrations
  (Webhooks, Tokens) and Organization. The simulator sits apart, at the bottom, in a dashed amber frame labelled
  "Simulated rail and bank" and "Not part of the product". An entry shows only to whoever holds its permission. On a
  narrow screen the menu folds behind a button; a link skips to the content.
- States (`components/ui/states`): `LoadingState`, `EmptyState` (with what can be done), `ErrorState` (the problem,
  translated by its type, with the title the API gave it and a button to try again; a 403 shows as `ForbiddenState`) and
  `ForbiddenState`. Each says itself in words and with an icon.
- `DataTable`: the one table; a wide one scrolls inside its own box, a named region that takes the keyboard's focus.
- `LoadMore`: the one pagination, by cursor, with how many are shown.
- `ConfirmDialog` (`useConfirm`): the platform's modal dialog in place of every `window.confirm`: the page behind is inert,
  Escape cancels, the focus starts on the safe choice and goes back where it was.
- `Money`, `DateTime` (a `time` element with the exact value), `Identifier` (cut to its first and last characters, the
  whole value for screen readers and on hover, and a copy button) and `Actor` (a person, a token or the system, each with
  its icon); the formatting functions under them are the only ones.
- What every control follows, by construction: it is reached with the keyboard and its focus is visible; it has a name
  (labels, `aria-label` on icon buttons); dialogs trap the focus and give it back; tables have header cells with their
  scope; a state is never told by colour alone; text is at least the neutral-500 grey on white. Long values break or are
  cut, and grids use columns that let their content shrink.

## Consequences

- A new screen gets the same states and components by using them; a rule changes in one place.
- What it costs: the pages were changed in bulk, and only the type check and the build checked them; how they look, at
  the widths the panel must serve, is left to a mechanical check of the interface.
