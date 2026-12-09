# 277. What the repository keeps of the captures

[Español](../es/adr/0277-what-the-repository-keeps-of-the-captures.md)

- Status: accepted; amends [ADR 148](0148-static-analysis-every-warning-is-an-error.md)
- Date: 2026-12-08

## Context

The documents show what [the script](0276-the-captures-come-from-a-script-that-drives-the-panel.md) captures. But git keeps every
version of a picture, whole and for ever, in every copy of the repository; nothing in a picture says when it stopped being true; and
some readers cannot see it.

## Considered options

1. Somewhere else: a branch of their own, a release, a site. One more thing to publish, and documents that depend on it.
2. In the repository, as they come.
3. In the repository, few and light, with a manifest and checks.

## Decision

Option 3, in `docs/captures`, with a folder for each language.

- **Eight pictures and a GIF.** The video is not kept: alone, it weighs more than all of them.
- **The pictures are WebP without loss.** The same eight weigh almost three times as much as PNG, and almost half as much again as
  WebP with loss (of quality 85): for a screen, what loses nothing is also the lightest.
- **One file for both themes.** The panel has only a light one. The script captures it in both; when the two files are the same it
  keeps one, and the manifest says that it is of both. A picture from a dark panel that does not exist would be made up.
- **Weights**: 200 kB for a picture, 1 MB for the GIF, and 4 MB for all of them, in every language.
- **A manifest**, `docs/captures/manifest.json`, says of each file its scene, its language, its themes, the size of the window, and
  the commit that it came from. A file that comes out the same is left alone, and so is what the manifest says of it.
- **Their words are in the script's file of each language** (`web/captures/texts`): what is read in place of a picture, and the line
  that goes under it. The documents say the same.

`make lint` (`captures`) checks that the files are those of the manifest and those that the documents show, with their words; that
none weighs too much, or has anything but its picture inside; and that the GIF lasts fifteen seconds at most, and stays three at its
last picture.

## Consequences

- A screen that changes adds its new picture to the history of git, some 100 kB each time: they are made again when the panel changes,
  not before every release.
- The checks cannot tell whether a picture still looks like the panel. The manifest's commit says how old it is.
- A dark theme of the panel would give two files where there is one, and the documents would need a picture for each theme.
