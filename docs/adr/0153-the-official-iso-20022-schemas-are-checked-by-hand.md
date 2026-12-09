# 153. The messages are checked against the official ISO 20022 schemas by hand

[Español](../es/adr/0153-the-official-iso-20022-schemas-are-checked-by-hand.md)

- Status: accepted; amends [ADR 145](0145-the-official-iso-20022-schemas-are-downloaded-not-copied.md); amended by
  [ADR 272](0272-a-short-front-page-that-leads-to-its-proofs.md)
- Date: 2026-12-02

## Context

ADR 145 has `make test-iso20022` download the official schemas when it runs, or take them from a folder outside the
repository. The official archive refuses automated downloads, so the download has never completed and the check can only
run with schemas a person downloaded. The documents spoke of the messages as "not validated against the official
schemas" in some places and described an automatic download in others.

## Considered options

1. Keep trying the download, and say nothing more.
2. Say exactly what holds: the messages follow the structure of the standard, and they are validated against the
   official schemas only when a person downloads them and runs the check with them.

## Decision

Option 2. The README, the testing guide and the reconciliation guide say it in those words. The check keeps refusing to
pass without validating, and keeps the schemas out of the repository; the workflow that runs it by hand stays out of
what main requires.

## Consequences

- Nothing in the repository claims that the messages were validated against the official schemas.
- Validating them is a step a person takes: download the schemas of the eight messages from the official archive into
  a folder outside the repository, and run `make test-iso20022 ISO20022_SCHEMAS=<folder>`.
