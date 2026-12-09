# 18. Cursor pagination and trigram search for long lists

[Español](../es/adr/0018-cursor-pagination.md)

- Status: accepted
- Date: 2026-11-26

## Context

An organization may hold hundreds of thousands of wallets, and later millions of movements. The
panel and API clients page through them while new rows keep arriving, and search them by name or
reference.

## Considered options

1. Offset pagination (`page` and `size`), with a total count.
2. Keyset pagination on the identifier, behind an opaque cursor.
3. Keyset pagination with a composite key of a timestamp and the identifier.

## Decision

Option 2. Lists are ordered newest first by identifier, which is time-ordered (UUID version 7, ADR
5); a page holds up to `limit` rows (50 by default, 200 at most) and returns `nextCursor`, the last
identifier in URL-safe Base64, which the next request passes as `cursor`. There is no total count.
Filters are plain query parameters; text search (`q`) matches the holder's name and external
reference without regard to case, backed by trigram indexes (`pg_trgm`).

## Consequences

- Every page costs the same, however deep: an index range scan, never an offset to skip.
- No row is skipped or repeated while rows are being created.
- Clients cannot jump to page N or show a total; the panel offers "Load more".
- The cursor is opaque: its encoding may change without breaking clients that only pass it back.
