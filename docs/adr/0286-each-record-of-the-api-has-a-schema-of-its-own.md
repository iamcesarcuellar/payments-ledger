# 286. Each record the API reads or answers has a schema of its own in the OpenAPI document

[Español](../es/adr/0286-each-record-of-the-api-has-a-schema-of-its-own.md)

- Status: accepted
- Date: 2026-12-09

## Context

The OpenAPI document is generated from the controllers by springdoc
([ADR 142](0142-contracts-live-in-the-repository-and-are-compared-with-main.md)), which names the schema of a record by
the record's simple name and keeps one schema for each name. Five pairs of records had the same name and other members,
and each pair shared one schema: a payout destination's holder and a wallet's holder, the destinations of a hold's
capture and a payout's destination, an entry's totals and an account's totals, the movements' projection and the
projections of the system's health, and the invariants of the health and the invariants' own answer. The document
described one record of each pair with the other's members, while the API answered and read its own. Two more pairs had
the same members, the origin of an entry and of a movement, and the checks of two reports, and shared their schema by
chance. And the operation that sets the CSRF cookie showed, as a required parameter of the query, the token that Spring
Security gives its method, with a schema of Spring's class. The modules of the domain, where the records and the
controllers live, could not use springdoc's annotations: only the API's service had them.

## Considered options

1. Rename the records in the code. The record's name in its own package would say less, to suit the document.
2. Give the record that the document did not show a schema's name of its own, with springdoc's annotation
   `@Schema(name = ...)` beside it.
3. springdoc's setting that names every schema by its class's full name. Every name of the document would change, and
   each would carry its package.

## Decision

Option 2. The annotations (`swagger-annotations`, at the version springdoc is built on) are a dependency of the identity
module, on which every module of the domain that serves part of the API depends; the simulator, which depends on none of
them, does not take them. The record that the document did not show takes a name of its own:
`DestinationHolderResponse`, `CaptureDestinationRequest`, `EntryTotalResponse`, `MovementProjectionResponse` and
`HealthInvariantsResponse`, and for the two pairs with the same members, `MovementOriginResponse` and
`SettlementCheckResponse`. The CSRF token's argument is hidden from the document with springdoc's
`@Parameter(hidden = true)`. The change of the document is declared in [declared-changes.md](../api/declared-changes.md),
in oasdiff's words.

## Consequences

- The document has 202 schemas: seven more, and the one of Spring's class less. No two records share one.
- The document says what the API reads and answers. A client generated from it before would have sent a capture's
  destinations with the members of a bank account, which the API refuses, and would have read members that the API never
  answered: the change corrects the document, and nothing the API does changed.
- A record that takes the simple name of another needs a name of its own in the document.
