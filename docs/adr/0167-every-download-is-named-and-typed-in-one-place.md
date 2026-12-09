# 167. Every download is named and typed in one place

[Español](../es/adr/0167-every-download-is-named-and-typed-in-one-place.md)

- Status: accepted
- Date: 2026-12-02

## Context

The API serves reports as CSV and the payout batches and the reconciliation's files as XML; the simulator serves its
settlement and bank files. Each controller wrote its own `Content-Disposition`, from values such as an account's code,
a date or a message's identifier, and some answers had neither `nosniff` nor a rule for caches. The panel saved a file
under whatever name the header gave. A name with a folder in it, a quote or a line break could put a file elsewhere on
the person's disk, or forge a header; a file without a fixed type could be sniffed into a page.

## Considered options

1. Fix each controller.
2. One class, `Downloads`, through which every file leaves: a content type the operation fixes, as an attachment, under
   a name cut to letters, digits, dots, hyphens and underscores (at most 120 characters, never hidden, never empty),
   with `nosniff` and `no-store`; and a test that fails when any other class names a download.

## Decision

Option 2. No name comes from the request as it was sent: the service makes it of its own values and cuts it. The panel
cuts the name it receives the same way before it saves the file, so a header that came through some other way still
names nothing but a file.

## Consequences

- A name loses every other character (a space becomes a hyphen); the files' contents do not change.
- `DownloadsTest` checks the names, the four kinds of file the API serves and the rule that only `Downloads` names one;
  `web/src/lib/file-name.test.ts` checks the panel's side.
