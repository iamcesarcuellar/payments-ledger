# 279. The register of the decision records is checked, and indexed by topic

[Español](../es/adr/0279-the-register-of-decisions-is-checked.md)

- Status: accepted; amends [ADR 148](0148-static-analysis-every-warning-is-an-error.md)
- Date: 2026-12-08

## Context

The records are history: what each one decided is not rewritten, and a decision that changes gets a new record. Over 277
records, the links between them had drifted: a record that amends another did not always say so back, two records named
another without a link, one said "it superseded" where the others say "supersedes", and the index's titles and statuses no
longer said what the records say. The index listed the records by number only, so a reader looking for a subject read
277 titles.

## Considered options

1. A review by hand before each version.
2. A field of topic in each record, and an index generated from them: a record would change for the index's sake.
3. The records keep only what they say of themselves; the index's topics are written by hand in the index, and a script
   writes the rest of the index from the records and checks the whole.

## Decision

Option 3. Every status line takes one form: `accepted`, or `superseded by` a record; then, in this order, `supersedes`,
`amends` and `amended by`, each record linked to its file, a list written "A, B and C". `make reference` writes the index
by number (title and status from each record) and fills each record's title and link under the topic written for it
(`deploy/docs/decisions.mjs`). `make lint` (`decisions`) fails when a number is missing or taken twice, when a heading
does not carry its file's number, when a status line is not in that form or links a record to another's file, when a
relation has no counterpart in the other record, when a record amends or supersedes one that changes it in turn, when the
index does not say what the records say, when a record is under no topic or under two, and when the page of the twenty
decisions to read first does not name twenty records, each once, by its heading, with what was at stake.

A file's name is set when the record is written, from its title then, and is not renamed: links from outside the
repository keep working. The check compares the number of a file with its heading, not its words.

## Consequences

- A new record, or a change to a status line, does not pass `make lint` until both records and the index agree.
- The topics are chosen by hand, and a record that fits two goes under one.
- Whether a record still describes the code is not something a script can see: when the code changes what a record
  decided, a new record says so, and the older one's status names it.
