# 282. Every document has its Spanish pair, and make lint keeps the two together

[Español](../es/adr/0282-every-document-has-its-spanish-pair-and-make-lint-keeps-them-together.md)

- Status: accepted
- Date: 2026-12-09

## Context

Everything a person reads in the repository is written in English and in the Spanish of Colombia: the panel, the front
page, every document and decision record, and the words inside the drawings, the charts and the captures. A translation
is right on the day it is written; the next change of the English leaves it behind, and a reader of the Spanish is told
something the product no longer does. Two languages that part without a sign are worse than one.

## Considered options

1. A translation service or a program that translates on each change: it needs an account or a service outside the
   repository, and what it writes is nobody's reading of what the English says.
2. Translations by hand and a review before each version: the review finds what it looks for, and the two drift in
   between.
3. Translations by hand, each Spanish document beside its English under the same name and carrying the fingerprint of the
   English it says, and a check of `make lint` that compares the two: their shape and what can be compared without
   reading the words.

## Decision

Option 3.

- The Spanish of `README.md`, `SECURITY.md` and `CONTRIBUTING.md` is beside each, with `.es.md`; that of a document of
  `docs` is in `docs/es`, with the same folders and the same name. The name is never translated: it is what pairs them.
  The pictures with words follow: `docs/es/drawings`, `docs/es/performance/charts`, and `docs/captures/es` for the
  captures (ADR 277). English is what GitHub shows first.
- Each English document links its pair right under its title, `[Español](…)`, and each Spanish one links back,
  `[English](…)`, with the fingerprint of its English beside it: `<!-- source: sha256 … -->`, the first 16 digits of the
  SHA-256 of what a person wrote of the English. What a command writes again in both languages from the same data is
  left out of it (figures, their tables, the coverage, the diagrams that come from the code, the index of the decision
  records by number, the words of `make help`), and of the lists that come from the code only what a person wrote in
  them counts: a change of the code does not ask for a translation, and a change of the words does.
- `make lint` (`parity`, `deploy/docs/parity.mjs`, plain Node in the pinned image, with no network) fails when an English
  document has no Spanish and is not in `deploy/docs/untranslated.txt`, with its reason, or a Spanish one has no English;
  when a fingerprint is not that of the English as it is now; when a pair has not the same headings at the same levels
  in the same order, the same blocks of code, the same diagrams, the same marks of the commands that write them, or,
  section by section, the same code, links, pictures and numbers. A link of a Spanish document must lead to the Spanish
  of what has one, and to the heading of the same place; a number is compared as a value, each language writing it its
  way (`1,234.5` and `1.234,5`; `4 December` and `4 de diciembre`). It also fails when the texts of the panel or of the
  captures of one language have not the keys of the other's, the plural forms that each language needs, or the same
  places for values.
- Once a change of the English is carried into the Spanish, `make fingerprint DOCUMENTS=…` writes the English's new
  fingerprint in it.
- What a command writes, it writes in both languages: the lists of `make reference`, the indexes of the decision records,
  the diagrams, the figures, tables and charts, the coverage, and the database's guarantees.
- The words are the [glossary](../glossary.md)'s, which has a column in Spanish, and the
  [style sheet](../spanish-style.md) says how numbers, dates, money, capitals, quotation marks and the status of a
  decision record are written, and what is never translated.

## Consequences

- A change of the English does not pass `make lint` until its Spanish is touched and its fingerprint written again; a
  document added in English does not pass until it has its Spanish, or its line in the list of the untranslated with a
  reason.
- The check compares what can be compared without understanding the words: a sentence that says something else with the
  same numbers, links and code passes it. Whoever carries a change reads both.
- Two languages double what a change of a document costs, and `make lint` reads every document twice.
