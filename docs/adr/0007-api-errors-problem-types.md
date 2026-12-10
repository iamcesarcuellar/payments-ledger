# 7. API errors as RFC 9457 problems with documented types

[Español](../es/adr/0007-api-errors-problem-types.md)

- Status: accepted; amended by [ADR 295](0295-every-answer-says-what-happened.md)
- Date: 2026-11-26

## Context

Clients need to tell one failure from another without parsing English sentences, and the panel
must show every error in the reader's language. Spring answers some errors itself (unknown routes,
unreadable bodies, security failures) in formats of its own.

## Considered options

1. Ad hoc error bodies per endpoint.
2. RFC 9457 problems with `about:blank` everywhere and a custom `code` member.
3. RFC 9457 problems whose `type` is an absolute URI pointing to an entry of a problem catalogue.

## Decision

Option 3. Every error the API returns is `application/problem+json`. A typed failure has a `type`
such as `.../docs/api/problems.md#organization-not-found`; the fragment is the stable slug that
clients and translations use. Validation failures add an `errors` member with a JSON Pointer and
the failed constraint for each field. One advice renders handler errors, the security entry point
and access-denied handler delegate to it, and a replacement error controller covers anything raised
outside the handlers. The catalogue lives in [docs/api/problems.md](../api/problems.md).

## Consequences

- Clients switch on a documented identifier; humans get a link to its explanation.
- `title` and `detail` stay in English for developers; interfaces translate from the slug.
- A new failure needs a catalogue entry and a translation key.
- The type URIs resolve once the repository is public.
