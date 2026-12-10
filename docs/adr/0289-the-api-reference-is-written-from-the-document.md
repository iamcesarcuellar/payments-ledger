# 289. The API reference is written from the document, in each language

[Español](../es/adr/0289-the-api-reference-is-written-from-the-document.md)

- Status: accepted; amended by [ADR 297](0297-the-document-declares-what-the-api-answers.md)
- Date: 2026-12-09

## Context

The OpenAPI document says everything a client needs ([ADR 287](0287-the-api-is-described-beside-its-code.md)), but
GitHub does not draw one: without a tool, nobody reads it. The reference must read on GitHub, with no site and no
service; in English and in Spanish ([ADR 282](0282-every-document-has-its-spanish-pair-and-make-lint-keeps-them-together.md));
and from one source, so that it cannot say other than the document. The API serves its document in English only.

## Considered options

1. A page that draws the document with a viewer, hosted or served by the stack.
2. Pages written by hand from the document.
3. Markdown pages written by a command from the document, the recorded examples
   ([ADR 288](0288-the-reference-examples-are-recorded-calls.md)) and the Spanish of each text, kept in a file of its own;
   and a check that they are what the command writes today.

## Decision

Option 3. `make api-reference` (plain Node, no package, in the documents' check container) writes `docs/api/reference`:
an index, with the groups, how to read a page, and the errors every operation of a kind can answer, said once; and one
page for each group of the document. Each operation has its own section, whose anchor is its method and path: its
summary, what it does, who may call it (its permission, and whether a token, a session or the rail's signature may),
whether it reads an `Idempotency-Key`, whether it pages, its parameters, the fields it reads and those it answers (each
with its type, whether it is required and its description), the problem types it can answer with links to the catalogue,
and its example: the call as a `curl` that can be copied, and the answer, with each list cut to its first items and a
link to the whole file.

The Spanish of each text lives in `docs/es/api/translations`: one file for each group, by operation and by field, each
text with its English beside its Spanish, and one for what the whole document shares. From them and the document, the
same command writes `docs/es/api/reference` with the same structure, and `docs/es/api/openapi.json`, the document in
Spanish, for anyone who wants it in a tool; the API keeps serving English. When an English text changes, its Spanish is
marked as the one of an older English until someone checks it. The Spanish titles of the errors are the panel's.

`make lint` fails when a page, or the Spanish document, is not what the command writes today; when an English text has no
Spanish, an outdated one, or one that says other code, numbers or links; and when the pages of a language are not each
other's pairs.

## Consequences

- The reference says what the document says, in both languages, and changes with it: a change of the API without its
  pages fails `make lint`.
- Whoever changes a description in the code runs `make api-reference` and writes its Spanish in the translations.
- The pages are long, as many as the operations they show; each table keeps to the fields of one operation.
- There is no search but GitHub's, and no way to try a call from the page: the example is a command to copy.
