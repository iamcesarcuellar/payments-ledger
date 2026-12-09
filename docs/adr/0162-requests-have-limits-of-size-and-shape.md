# 162. Requests have limits of size and shape

[Español](../es/adr/0162-requests-have-limits-of-size-and-shape.md)

- Status: accepted
- Date: 2026-12-02

## Context

A body of any size was read whole into memory, a JSON document could nest as deep as the parser allowed, a list in a
request could have as many items as fit, and the server read whatever it was sent as long as a converter took it.

## Considered options

1. Leave the limits to a proxy in front.
2. Limits in each service, whoever fronts it: of size, of shape and of what each operation reads.

## Decision

Option 2.

- A body has at most 1 MiB at the API (`ledger.http.max-body-size`) and 32 MiB at the simulator, whose bank receives a
  file of up to 10,000 payouts. One that says a larger length is refused with `413 request-too-large` before it is
  read; one sent without its length is cut off where it passes the limit and refused the same. The filter runs before
  any other, so nothing reads more. The panel's web server keeps its own 1 MiB for `/api`.
- Every JSON a service reads, requests, events and files alike, nests at most 32 levels deep, with names of at most
  256 characters, numbers of at most 64 digits and texts of at most 16 MiB.
- Every list a request takes has a most: 100 lines in an entry, 99 destinations in a capture, 64 scopes in a token, 64
  types of event in a webhook. A query string fits in the server's 8 KiB of header.
- Each operation reads only the content type it declares, JSON, or XML at the rail's endpoints: any other is refused
  with 415. A method no operation takes is refused with 405, and TRACE by the server itself.

## Consequences

- Nothing a client sends makes the services hold more than the limit in memory.
- `request-too-large` is a new problem type; a body past the other limits is a `malformed-request` or an
  `invalid-request`.
