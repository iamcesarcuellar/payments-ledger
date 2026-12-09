# 274. The documents' pictures are checked in the tests' browser

[Español](../es/adr/0274-the-documents-pictures-are-checked-in-the-tests-browser.md)

- Status: accepted
- Date: 2026-12-08

## Context

A Mermaid diagram with a mistake shows as an error on GitHub, and nothing here would tell. In a drawing or a chart, a text that
comes out of its canvas or lies on another is seen only by whoever opens it, and a translation makes every text longer.

## Considered options

1. Mermaid's own command-line image, which brings a browser of its own, for the diagrams alone.
2. Mermaid's parser in Node: it wants a page to work on, and says nothing of how a picture looks.
3. The browser that the panel's tests already have.

## Decision

Option 3: `web/e2e/documents.spec.ts`, in `make test-web`; `make test-documents` runs it alone, with no stack.

- **Every diagram** of the front page and of `docs/` is drawn in both themes, and may be 1,000 pixels wide at most: GitHub shrinks a
  wider one, and its words with it.
- **Every drawing and every chart** can be read as the file that GitHub shows. It is opened in both themes, and the boxes of its texts
  are measured: none out of the canvas, out of the box it was put in (a group of the class `box`), or on another. The texts are drawn
  some 9 % wider than Arial would: a reader's machine chooses the font, and it may be a wide one. No picture is compared with another.

It is not in `make lint` because the browser's image weighs some 3 GB, which the CI's static analysis does not download.

Mermaid comes as `@mermaid-js/tiny`, a development dependency of the panel's: 3 MB, with no dependencies of its own, under the MIT
License. The whole package takes thirty times that. The small edition leaves out mind maps, architecture diagrams and formulas,
which the documents do not use.

## Consequences

- The check adds some two seconds to its job of the CI.
- GitHub draws with a version of Mermaid that it chooses: a diagram that passes here could still fail there.
- It measures, and does not judge: a picture can pass and still read badly.
