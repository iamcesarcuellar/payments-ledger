# 168. A check fails on SQL made with a pasted value

[Español](../es/adr/0168-a-check-fails-on-sql-made-with-a-pasted-value.md)

- Status: accepted
- Date: 2026-12-02

## Context

The money path is explicit SQL (ADR 13), and every value goes in as a named parameter. Some texts are composed, though:
a lock clause added to a query, a list of places for an `IN`, a filter that may be absent, a constant joined to another.
Nothing kept the rule: a value pasted into a text would pass the review and the tests, and only CodeQL's analysis of
flows from requests, which runs in the CI, might notice it later.

## Considered options

1. Review.
2. A static analyser that knows SQL: the free ones know `JdbcTemplate` but not `JdbcClient`, which the product uses
   most.
3. A test of our own that reads every main source, finds every place that hands SQL text to the database (`JdbcClient`,
   the Spring templates, JDBC and JPA), and fails unless the text is made only of literals, constants, the branches of a
   condition, loop indexes, and local variables, builders or private methods' parameters given only such pieces.

## Decision

Option 3, `SqlTextTest`, beside CodeQL. The check masks strings and comments, so their content never counts; it tests
itself on samples of good and pasted SQL; and another case writes values with SQL in them through the API and reads them
back unchanged. The few composed texts it found were rewritten so that the rule holds with no exception: the relay's
session limit is set through `set_config` with a parameter, the outbox's counts name their JSON fields as parameters,
and the returns and accounts compose only constants.

## Consequences

- A new way of composing SQL fails the check until it is written with constants and parameters, or until the check is
  taught the new shape in the same change, with a sample of its own.
- The check reads text, not types: it errs on the side of failing, and finds more than 400 places where SQL leaves the
  code.
