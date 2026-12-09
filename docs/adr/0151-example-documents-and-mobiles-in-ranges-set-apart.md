# 151. Example documents and mobile numbers keep to ranges set apart from people's

[Español](../es/adr/0151-example-documents-and-mobiles-in-ranges-set-apart.md)

- Status: accepted; amended by [ADR 272](0272-a-short-front-page-that-leads-to-its-proofs.md)
- Date: 2026-12-02

## Context

The demo, the tests and the guides need identity documents and mobile numbers that look real enough to pass the
product's rules: a citizen's identity number (CC) of up to ten digits, a mobile number of ten digits that starts with 3.
The first examples were ten-digit numbers starting with 1000000, a block of numbers already issued to people, and mobile
numbers with a prefix of lines in use. The repository is public, so an example that matches a person shows that
person's number next to synthetic names and amounts.

## Considered options

1. Keep the examples and say that they are synthetic.
2. Move every example, fixed or drawn at random, to ranges set apart: identity numbers of ten digits that start with
   999, far above the numbers issued so far; mobile numbers with the prefix 399, which Colombia's numbering plan keeps
   for tests.

## Decision

Option 2, with one rule for every example that already existed: an identity number keeps its last digits behind 999
(1000000123 becomes 9990000123), a mobile number keeps its last seven digits behind 399 (300 555 0201 becomes
399 555 0201). Values the tests draw at random come from a strong random source and from blocks no fixed example uses
(identity numbers 9992000000 to 9999999999, mobile numbers 3992000000 to 3994999999), never twice in one run. The
product's own rules already accept any mobile prefix from 300 to 399; nothing in them changes.

## Consequences

- A match with a real person becomes unlikely, not impossible: the README says so, and says nothing more.
- A development database loaded before this change keeps its old examples: the demo loader keeps the keys and documents
  a wallet already has, and finds each payment it sent before by its end-to-end identifier instead of sending it
  again, so it runs again without error and adds nothing twice.
- Organizations' tax numbers (NIT) of the examples are not identity numbers of people and are left as they are.
