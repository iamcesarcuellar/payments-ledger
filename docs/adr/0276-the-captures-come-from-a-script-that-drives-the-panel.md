# 276. The captures come from a script that drives the panel

[Español](../es/adr/0276-the-captures-come-from-a-script-that-drives-the-panel.md)

- Status: accepted; amended by [ADR 298](0298-ffmpegs-image-is-watched-and-hardened-as-the-others.md)
- Date: 2026-12-08

## Context

Whoever looks at the repository hardly ever runs it, and nothing in it let them see the panel. Pictures taken by hand show the day,
the machine and the data of whoever took them; and nobody takes them again when a screen changes.

## Considered options

1. Pictures and a recording of the screen, by hand.
2. The video that the tests' browser can record: whatever the panel took to answer stays in it, and no two are the same.
3. A script that drives the panel and takes pictures of it, with the films made of pictures too.

## Decision

Option 3: `web/captures`, in the browser of the panel's tests (ADR 146). `make captures` makes every picture, the front page's GIF and
a video, from nothing to nothing; `make capture SCENE=<scene>` makes one alone.

- **It shows the product, as a person would see it.** The script signs in with the example account, and clicks. It writes in no
  database, and calls nothing that the panel does not call. It finds each thing by the panel's own words, in the language it is
  asked for.
- **On the stack under test, with the demo data**: each run makes it and removes it. The development stack has what its owner left in
  it, which is not the script's to show nor to delete.
- **Two runs make the same files, byte by byte.** The window has a set size, nothing moves by itself, and the letters are in a font
  of the browser's image. A picture is taken when the screen has what it has to show, never after a fixed time. And what the product
  makes anew in every run is written over in the page, and nowhere else: today is always the same day, with the others at the
  same distance, and the identifiers are always the same ones. An entry's seal, which comes a minute or so later, is hidden.
- **A film is made of pictures**, and each is there for as long as the script says. The pointer, which is not in a picture of a page,
  is drawn on it. The words on the films are in one file for each language (`web/captures/texts`), and the script fails if they do
  not fit, or if they go away before they can be read.
- **FFmpeg** turns the pictures into the files: from a pinned image of 316 MB, under the GPL, beside the product and with no network.
  The tests' browser can write a picture without loss by itself, but seven times as heavy or more.
- **The CI runs one scene**, in the job that already has the browser, to see that the script runs. It keeps no picture, and compares
  none.

## Consequences

- When a screen changes, its pictures are made again by one command, in some two minutes.
- The script knows the panel's words and the demo data: a change of either can break a scene, and the CI would see it only in the one
  that it runs.
- The video is measured, not judged: its size, how long it is, that it is never black, and that each part of it shows what it should.
- A run that goes past midnight may show a day too many, or too few.
