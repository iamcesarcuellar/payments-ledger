# 133. Text the database cannot keep is refused at the door

[Español](../es/adr/0133-text-the-database-cannot-keep.md)

- Status: accepted
- Date: 2026-11-28

## Context

PostgreSQL cannot keep the character U+0000 in a text column: it answers an error, not a refusal. JSON can carry it
escaped (`\u0000`) and a query string as `%00`, so a description or a search that carried it reached the database and
was answered 500.

## Considered options

1. Map the database's error to a 400 after the fact.
2. Refuse such text before anything runs, where the request is read.

## Decision

Option 2, in the common module, for every service that serves HTTP. Every JSON string of a request is read by a
deserializer that refuses one with U+0000: the answer is `invalid-request`, with the member's JSON Pointer and the code
`Characters`. Every query parameter, name and value, is checked before the handler binds anything: the answer is
`invalid-parameter`, naming the parameter. Every other character is kept as it came, accents and emoji included.

## Consequences

- Nothing runs and nothing is written for such a request, and the client can tell which field to correct.
- Text that reaches the database by other ways (files of the rail and the bank) is read by parsers that already refuse
  it: XML cannot carry U+0000.
