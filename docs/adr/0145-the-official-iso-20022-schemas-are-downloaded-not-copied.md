# 145. The official ISO 20022 schemas are downloaded when the check runs, never copied

[Español](../es/adr/0145-the-official-iso-20022-schemas-are-downloaded-not-copied.md)

- Status: accepted; amended by [ADR 153](0153-the-official-iso-20022-schemas-are-checked-by-hand.md)
- Date: 2026-12-01

## Context

The simulated rail's messages (pacs.008, pacs.002, pacs.004, pacs.028), the simulated bank's files (pain.001, pain.002,
camt.054) and the settlement file (camt.053) follow the structure of ISO 20022 in their exact versions. ADR 39 settled
that the schemas' licence allows using them to validate but not redistributing them, so they cannot live in the
repository or in an image. The official archive is a site of a third party: it may be slow, change its addresses, or
refuse automated downloads.

## Considered options

1. Copy the schemas into the repository.
2. Validate against a third-party mirror of the schemas.
3. Download the official schemas when the check runs, into the tests' build folder, or take them from a folder outside
   the repository that a person filled from the official archive.

## Decision

Option 3, run by `make test-iso20022`. The check writes one example of each message with the code that writes it in
the services (two where a writer has another branch, such as accepted and rejected), and validates each one with the
JDK's validator against the schema of its exact version, with external access closed. Every example is left in the
build folder. `ISO20022_SCHEMAS=<folder>` takes the schemas from a folder outside the repository instead of downloading
them; a folder inside it is refused.

Because it depends on a third party's site, the check is not part of `make test` and is not required for main: the CI
runs it in a workflow of its own, by hand, while that site refuses automated downloads (ADR 150).

## Consequences

- The schemas never enter the repository or an image.
- When the official archive refuses the download, the check fails and says so, with what the site answered and how to
  validate with schemas downloaded by hand; it never passes without validating.
- When this decision was taken the official archive answered 403 to automated requests, so the download could not be
  completed and the examples have not yet been validated against the official files. The check also does not know yet
  the address of each schema within the archive; once the schemas are downloaded by hand, their addresses can be
  recorded in the check.
