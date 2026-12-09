# 93. Five types of difference, and how each one closes

[Español](../es/adr/0093-five-types-of-difference-and-how-each-closes.md)

- Status: accepted
- Date: 2026-11-27

## Context

What an element lacks (ADR 92) must be told apart by what went wrong, so that a person knows what to check and what the
adjusting entry means; and a difference must close on its own when what it lacked arrives, without anyone recording an
entry for something that was only late.

## Considered options

1. One kind of difference, with its amount.
2. Five types, a classification of this product, each with its rule and its way to close.

## Decision

Option 2. Every difference has its type, the line of the file and the lines of the ledger that formed it (those there
are), and its amount with its sign: what the file says minus what the ledger says of that element, as an effect on the
position (a credit of the file and a debit of 1100 add; a debit of the file and a credit of 1100 take away). Positive:
the rail says the organization holds more than the ledger says.

- **missing_in_ledger**: a line of a file that no line of the ledger answers.
- **missing_in_rail**: a line of the ledger recorded before the file's cut that no file carries and that its reversal does
  not explain.
- **amount_mismatch**: the same reference and direction on both sides, with another amount; both sides stay matched.
- **duplicate**: a line of a file whose reference and direction an earlier line, of that file or of one before, carries.
- **late**: what was missing appears after its adjustment was approved, in a later file, recorded by the ledger after the
  cut, or as the reversal of the line: its entry undoes that adjustment (ADR 94).

How each closes:

- **Adjusted**, when another member approves its adjusting entry (ADR 95).
- **Late**, on its own and with no entry, when what it lacked appears in a later file or the ledger records it after the
  cut, while it has no approved adjustment; it says how long the missing part took. A pending proposal is cancelled with
  that reason.
- **Reversed**, on its own and with no entry, when the reversal of its line arrives.
- When what arrives finds an approved adjustment, a **late** difference opens whose entry undoes that adjustment; when
  what arrives leaves something else lacking, the difference closes and the rest opens as a new one (for instance, a line
  that arrives late with another amount closes as late and opens an amount mismatch).

In the database: an element has one open difference at most; differences and every change of them stay (a history row
per change); a difference is born open and closes once.

## Consequences

- A difference that was only late never costs an entry; one that was adjusted and then arrives is undone by an entry,
  with the same two accounts.
- What it costs: a difference's type is decided by rules, and the rare combinations (a late arrival with another amount
  after an adjustment) show as two differences in a row, the second with an entry by its sign rather than the inverse of
  the first.
- The five types are a classification of this product, not of any standard.
