# 290. The catalogue of errors and the simulators' routes come from the code

[Español](../es/adr/0290-the-catalogue-of-errors-and-the-simulators-routes-come-from-the-code.md)

- Status: accepted
- Date: 2026-12-09

## Context

Every error of the API is a problem with a documented type ([ADR 7](0007-api-errors-problem-types.md)), and
[the catalogue](../api/problems.md) lists them: identifier, status, title and meaning in a table written by hand, and a
section for each type. A unit test compares the types the code builds with the catalogue's, in both directions
([ADR 142](0142-contracts-live-in-the-repository-and-are-compared-with-main.md)), but it runs with the tests, minutes
into the CI, and it did not compare statuses or titles. The panel shows each error's title in its language, from its own
texts, and the catalogue in Spanish has to show the same titles. And the simulators' own API, which the panel's Simulator
section and a person driving the rail and the bank by hand use, had no document at all.

## Considered options

1. Keep the catalogue's table by hand, as the unit test checks it.
2. Write the table between the marks of a list, as `make reference` writes the documents' other lists
   ([ADR 278](0278-lists-that-come-from-the-code.md)): identifier, status and title from the code, the meaning by hand;
   in Spanish, the title from the panel's Spanish texts.
3. Write the whole catalogue, its sections included, from the code's comments.

## Decision

Option 2. `make reference` reads every problem type the code builds, with its status and its title, and writes the
catalogue's table in both languages; the meaning, and each type's section, stay written by hand. The Spanish title of
each type is the one the panel shows, from `problemTitles` in its Spanish texts: one place for both. `make lint` fails
when the code answers a type the catalogue lacks, when the catalogue lists one the code no longer answers, when a type
has more than one status or title, when the panel's English title is not the code's, when a type has no Spanish title,
no meaning or no section of its own, and when a section is not a type's.

The simulators' own routes are a list of the same kind in [the simulators' document](../simulators.md#their-own-api):
read from their controllers, by method and path, with what each does written by hand in both languages. They get no
OpenAPI document: they are not the product's API, and a generator in the simulator would change its code for a document
nobody integrates against.

## Consequences

- A type added to the code, or one removed from it, fails `make lint` in seconds, before the tests run; the unit test
  stays, and checks the same from the other side.
- The titles are said once: the code says them in English, the panel's English texts must say the same, and the
  catalogue in Spanish shows the panel's Spanish.
- A route added to the simulator without what it does fails `make lint`.
