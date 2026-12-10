# 299. The mechanical check opens each screen once and resizes the window for every width

[Español](../es/adr/0299-the-mechanical-check-resizes-the-window-for-every-width.md)

- Status: accepted
- Date: 2026-12-10

## Context

The mechanical check of the interface measures every route, every dialog and the four states of every screen that
reads, at four widths ([ADR 147](0147-the-interface-is-checked-by-measuring-the-dom.md)), in each language, each
language in a browser of its own ([ADR 285](0285-each-language-is-checked-in-a-browser-of-its-own.md)). It loaded each
screen again at each width, so every route, every dialog and every state was loaded four times in each language. On the
CI's runner of four processors, the check took 395 of the 776 seconds of the job that runs it, a job that may not become
the longest of the CI: in each language, 1.9 minutes for the routes, 1.7 for the dialogs and about 45 seconds a width
for the states.

## Considered options

1. Load each screen again at each width, as before.
2. Fewer widths, or fewer screens in a language. It checks less, so it is not an option.
3. Load each screen once, at the first width, and measure it at every width by resizing the window. A screen resized
   lays out as one loaded at that width as long as only its style depends on the width: a unit test fails when the
   panel's code reads a width of the window (`matchMedia`, `ResizeObserver`, `innerWidth` and the like).
4. More browsers at once. The runner's four processors are already shared by two browsers and the stack under test.

## Decision

Option 3, for the routes, the dialogs and the states. A dialog is the page's own `<dialog>`, placed by its style alone,
so one opened at the first width is measured at every width without opening it again. The accessibility check still
runs at the first width.

The browser's image, which only the tests in a browser need, is built while the stack under test starts, not after it.

## Consequences

- Each route, dialog and state is loaded once in each language instead of four times; the check measures the same
  screens, at the same widths and in the same languages.
- If the panel's code read the window's width, a screen resized could lay out unlike one opened at that width, and the
  check would not see it: the unit test fails first, and the width stays in the style.
- The run's summary keeps the time of each step.
