# 272. A short front page that leads to its proofs

[Español](../es/adr/0272-a-short-front-page-that-leads-to-its-proofs.md)

- Status: accepted; amends [ADR 148](0148-static-analysis-every-warning-is-an-error.md),
  [ADR 149](0149-coverage-is-measured-on-every-run-and-gates-the-money-core.md),
  [ADR 151](0151-example-documents-and-mobiles-in-ranges-set-apart.md),
  [ADR 153](0153-the-official-iso-20022-schemas-are-checked-by-hand.md) and
  [ADR 185](0185-a-second-factor-other-providers-and-password-recovery-wait.md)
- Date: 2026-12-08

## Context

The README had grown with every change, to more than five thousand words: what the product does, how it runs, how it is tested,
operated, measured and secured, and what is simulated. Whoever had two minutes found neither what it is nor why to look at it.
And nobody could keep so much of it true: read again claim by claim against the code, some thirty were no longer exactly so.

## Considered options

1. Leave it, with a table of contents.
2. A site of documentation, apart from the repository.
3. A short front page, with the detail in `docs/`, and checks that keep what it says tied to the repository.

## Decision

Option 3.

- **What it holds**, in this order: what the product is; what is worth looking at in it, each thing with a figure or a fact and
  the link to its proof; how to see it run; what it is not; the architecture; how money moves; what it guarantees and how each
  thing is checked; how it is operated; what was measured; and the map of the repository and its documents.
- **It is read in five minutes**: 1,250 words at most.
- **A number carries its source.** Its paragraph, item or row links where it comes from. One that was measured also goes between
  the marks that are compared with the data ([ADR 258](0258-the-figures-their-raw-data-and-the-machines-sheet.md)); any other is
  listed as given, as in the documents of the measures.
- **What it names exists**: the make targets (in every document, but for these decisions), and the addresses and the ports of the
  local stack.
- **Its pictures** have their text, and come from this repository. The only badge is the CI's, which GitHub itself draws.
- **The drawings** of `docs/drawings` are SVG written by hand: light, with their texts as text, with a dark theme, and running or
  loading nothing.
- **The coverage's table** is in [testing](../testing.md#coverage); `make coverage` writes the money core's total on the front page.

`make lint` (`front-page` and `figures`) checks what a script can see of this: not what the page holds, nor in which order, nor the
coverage's line.

## Consequences

- The front page cannot grow: for something to come in, something leaves.
- A change that removes a command, a port or a figure that the front page names is told by `make lint`, not by a reader.
- The checks see whether a number has a link beside it, not whether the sentence around it is true: that is still for whoever writes it.
- What an earlier decision says is in the README may be in `docs/` now: the [roadmap](../roadmap.md) (ADR 185),
  [what is simulated](../simulators.md) (ADR 34, 151 and 153) and [what the product does](../product.md) (ADR 81).
