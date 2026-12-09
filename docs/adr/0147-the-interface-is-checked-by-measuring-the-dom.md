# 147. The interface is checked by measuring the DOM, at four widths

[Español](../es/adr/0147-the-interface-is-checked-by-measuring-the-dom.md)

- Status: accepted
- Date: 2026-12-01

## Context

The panel must read well at 1280, 1440 and 1920 pixels and on a phone, in every language it has, on every route and
in every dialog, in the four states of a screen that reads (loading, empty, error, and a permission the role lacks).
Looking at screenshots does not scale and cannot be repeated by a machine; values coming from the API must never be
shown as they came.

## Considered options

1. Screenshots compared with approved images.
2. Measuring the DOM: what comes out of its box or out of the window, read from the browser's own layout.

## Decision

Option 2, in the browser of ADR 146.

- Every route of the router and every dialog of the shared confirmation are walked at 1280, 1440, 1920 and 390 pixels
  wide, in each language of `web/src/i18n/locales`, and the four states of each screen that reads are forced by
  intercepting its first answer. A unit test fails when the router has a route, or the code a dialog, that the lists
  the check walks do not have.
- An element fails when its content is wider than its box and the box does not scroll on purpose, or when it goes out
  of the window. What may be wider on purpose is listed in the check with its reason: a table that scrolls inside its
  own region, a box made to scroll, a value cut with an ellipsis whose whole text is one hover or one step away, text
  only for screen readers, and a payload shown as it is.
- Every route and dialog passes the automated accessibility check (axe) with no finding of serious or critical impact.
  An automated check finds only part of what makes an interface accessible; it does not replace a review by people.
- A code of the API (a status, a kind, a reason) shown as it came is a failure: the check collects the codes of every
  answer and looks for them among the page's texts. The linter refuses rendering such a field without a translation.

## Consequences

- The check finds overflow and untranslated codes, not ugliness: a layout can pass and still look wrong.
- A new route or dialog cannot be added without the check walking it.
- An exception is a line with its reason in the check itself, reviewed like any other change.
