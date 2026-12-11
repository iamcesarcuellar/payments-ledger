# 304. The social preview is drawn by a command and checked by make lint

[Español](../es/adr/0304-the-social-preview-is-drawn-by-a-command.md)

- Status: accepted
- Date: 2026-12-11

## Context

A link to the repository showed the picture GitHub makes of any repository. A preview of its own, 1280 × 640 and under
1 MB, has to say what the front page says and no more, read well in a link's card, a third of its size, and stay what
its command draws, as the documents' diagrams and figures do
([ADR 273](0273-diagrams-as-text-generated-where-they-can-be.md)). GitHub has no API to set it: it is uploaded by hand
in the repository's settings. `make lint` runs in the CI's static analysis, which has the pinned Node image and not the
browser's.

## Considered options

1. A picture made by hand in a drawing program, kept as it is.
2. A page drawn by the panel's browser and kept as a picture: real fonts, but a browser in `make lint`, and pixels that
   may change with the processor.
3. A script of plain Node that draws it: letters of its own, made of lines and arcs, and every pixel computed by
   arithmetic, so that `make lint` can draw it again and compare.

## Decision

Option 3. `make social-preview` (`deploy/docs/social-preview.mjs`, in the pinned Node image, with no network) writes
`docs/social-preview.png`: the product's name, the front page's first sentence and four of its words, java, postgresql,
kafka and react, as the repository's topics write them, in the panel's grays and its accent. The `social-preview` check of
`make lint` draws it again and fails when the picture kept has other pixels or is not a PNG of 1280 × 640 under 1 MB;
and, as the command itself does, when a text leaves the picture's safe area or touches another, when its smallest
letters would be under 5 pixels high in a card 400 pixels wide, or when the front page does not say the name, the
sentence or one of the words. The check compares pixels, not bytes, so that another build of zlib cannot fail it; the
command does not write a picture that has the same pixels.

## Consequences

- The picture changes when the front page's first sentence does: `make lint` fails until `make social-preview` draws it
  again, and then it is uploaded again by hand.
- Its letters are the script's own, a geometric alphabet of only the characters it writes; a new word may need a new
  letter, and the script refuses one it cannot draw.
- It is in English only: GitHub takes one picture for a repository.
