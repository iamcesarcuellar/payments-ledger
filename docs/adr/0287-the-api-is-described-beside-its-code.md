# 287. The API is described beside its code, and every operation ends with the same four paragraphs

[Español](../es/adr/0287-the-api-is-described-beside-its-code.md)

- Status: accepted
- Date: 2026-12-09

## Context

The OpenAPI document is generated from the controllers
([ADR 142](0142-contracts-live-in-the-repository-and-are-compared-with-main.md)). It named every route, field and
permission, but no operation had a summary or a description of its own, no field said what it is, and no operation said
which errors it answers: a client had to read the code, or try. A reference that says, for every operation, what it
does, who may call it, what it reads and answers, and with which errors, needs those texts somewhere, and they must not
drift from the code they describe. Some of the facts are already in the code, in a form a program reads: the permission
an operation asks for, whether it reads an `Idempotency-Key`, whether it pages.

## Considered options

1. A file of texts beside the document, merged into it when the document is written, keyed by route and field.
2. The texts in the code, in springdoc's annotations beside what they describe (`@Operation`, `@Parameter`, `@Schema`);
   the facts the code already holds written by the API itself, in the same words for every operation; and the problem
   types of each operation in an annotation of its own.
3. The Javadoc of the controllers and records, read when the document is written, through a library that keeps it at
   run time.

## Decision

Option 2. Each operation has a summary of one line, which says with a verb what it does, and a description, which says
what it does and answers; each parameter and each component of a record the API reads or answers has its description,
and a value of a closed list has its meaning. The API's own customizer ends every operation's description with four
paragraphs, always in the same words, and says the same to programs in extensions:

- **Permission:** the permission it asks for, whether only a person may call it, or that it needs none
  (`x-permission`, `x-person-only`).
- **Idempotency-Key:** required, optional or not read (`x-idempotency`).
- **Pages:** by cursor, by number, or none (`x-pages`).
- **Errors:** the problem types of its own, and the common ones (`x-problems`).

The problem types of its own are those its code can answer, named in a new annotation, `@ApiProblems`, which documents
and does nothing else. The types every operation of a kind answers (the request limits, a body that cannot be read or is
not valid, a missing or unknown credential, CSRF, a permission, the organization and the idempotency key) are said once,
in the reference's index, and each operation names its kinds. Two people read every text against the code: one wrote it,
and another, who did not, checked it, and what neither could confirm was not written. The merchant settlement's two
operations are shown with the other reports. `make lint` fails when an operation has no summary or no list of errors,
when a parameter or a field has no description, when an operation names a type the catalogue does not have, or when one
of the four paragraphs is not the one its extensions give.

## Consequences

- The document says what each operation does and answers, and the contract did not change: no route, field, response
  or behaviour; the comparison with main ([ADR 142](0142-contracts-live-in-the-repository-and-are-compared-with-main.md))
  finds no change of the contract.
- An operation or a field added without its text fails `make lint`.
- A list of errors is as certain as the reading of the code: a type the code can answer but the list does not name is
  missed until someone reads it; a type that no longer exists fails `make lint`.
- The texts in the code are in English; their Spanish is kept apart
  ([ADR 289](0289-the-api-reference-is-written-from-the-document.md)), and the API serves only the English.
- The document still declares 200 for every success; the reference shows the status of each recorded example
  ([ADR 288](0288-the-reference-examples-are-recorded-calls.md)).
