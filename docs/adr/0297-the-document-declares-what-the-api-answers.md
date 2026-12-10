# 297. The API's document declares what the API answers and what it refuses

[Español](../es/adr/0297-the-document-declares-what-the-api-answers.md)

- Status: accepted; amends [ADR 289](0289-the-api-reference-is-written-from-the-document.md)
- Date: 2026-12-10

## Context

The OpenAPI document said `200` and `*/*` for each of its 123 operations, while 31 of them answer another code (`201`,
`202` or `204`), the reports' files are CSV, a batch's file and a settlement file are XML, and every error is
`application/problem+json`. Its lists of values were strings that only the descriptions closed, and the bounds that the
code applies (page sizes, lengths, amounts, a hold's expiry, a release delay) were only words. A client generated from
the document expected answers the API never gives, and sent what the API refuses. Two creations, a payment key's and a
payout destination's, answered a `Location` that no route reads.

## Considered options

1. Keep the document as it is, and say the differences in the descriptions.
2. Declare each answer beside its handler (`@ApiResponse`), with JSON as the default type, and let the document's
   customizers add what is the same everywhere: the errors, the headers of the downloads and of the rail, the bounds
   taken from the code's own constants, and identifiers that say each operation's resource.

## Decision

Option 2.

- An operation declares the codes it answers, and only those. A `201` carries a `Location` only where a route reads what
  was created; a key's and a destination's creations no longer answer one, since each is read in its wallet's lists.
- Every answer declares its type: `application/json` unless it says otherwise; `text/csv` for the reports' files;
  `application/xml` for a batch's file, a settlement file's content and the rail's answer; none for a `204`. The errors
  are declared as `4XX` and `5XX`, `application/problem+json`, with the schema `Problem`: the members of RFC 9457, and
  those that a type adds, which [the catalogue](../api/problems.md) says.
- A closed list is an enum with its values, in an answer and in a parameter. An origin's type stays an open list, with
  its pattern.
- A bound comes from the constant that the code applies: the page size of each list, the lines and amounts of an entry,
  a hold's expiry, a release delay, a token's scopes from the permissions, a webhook's event types from the event
  catalogue. The document cannot say another number than the code. A limit that each deployment configures (a payout's
  least and most, a QR code's most, the password policy, a token's longest life, a report's longest period) stays in the
  description, since the document is the same for every deployment.
- Where two handlers share a name, the operation's identifier adds its resource (`listWallets`, `cancelPayout`) instead
  of a number that changed with the order of the classes.
- The reference's pages say each declared answer, and their check fails when a recorded example is answered with a
  code or a type that its operation does not declare.
- `access-denied` stays in the catalogue as the security filters' last resort, as it already says: no rule answers it
  today, and without it a refusal of the filters that no other type explains would have no type.
- Whether a field may be `null` is not declared field by field. The reference says once that an answer writes `null`
  rather than leaving a member out, and the descriptions say when; declaring it in each schema is on
  [the roadmap](../roadmap.md).

## Consequences

- The document changed in 249 ways that oasdiff counts as incompatible, each declared in
  [the declared changes](../api/declared-changes.md): the API answered and refused the same before.
- A handler that answers another code or type says so in its `@ApiResponse`; the stack's test of the contracts fails
  when what the API serves is not the repository's document.
- A client generated from the document expects what it is really answered, and refuses before sending a value that the
  API would refuse.
