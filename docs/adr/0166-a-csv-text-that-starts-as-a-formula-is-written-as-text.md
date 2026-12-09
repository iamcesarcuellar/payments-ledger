# 166. A CSV text that starts as a formula is written as text

[Español](../es/adr/0166-a-csv-text-that-starts-as-a-formula-is-written-as-text.md)

- Status: accepted
- Date: 2026-12-02

## Context

The statement, the trial balance and the settlement leave as CSV files, which people open in a spreadsheet. Some of
their texts come from clients: a holder's name, a description, a reference. A spreadsheet takes a cell that starts with
`=`, `+`, `-` or `@`, and in some programs a tab or a carriage return, for a formula, and runs it when the file is
opened: a name such as `=HYPERLINK("http://…")` becomes a link that sends data away, and older programs run commands.

## Considered options

1. Leave the files as they are and warn in the guide.
2. Refuse such names when they are written.
3. Quote every text: spreadsheets still read a quoted field as a formula.
4. Write an apostrophe before a text that starts with one of those characters, the way spreadsheets themselves keep a
   cell as text.

## Decision

Option 4, in the one class that writes every CSV, `Csv`. Only texts are neutralized: a number, an instant or an
identifier is written by its own formatter and never passes through the text path, so a negative amount keeps its
minus sign and stays a number. Refusing the names (option 2) would refuse legitimate ones, such as a shop called
`-Outlet`, and would not cover data from elsewhere.

## Consequences

- A name that starts with one of those characters shows with an apostrophe before it: a spreadsheet hides it in the
  cell; a program that reads the file as data sees it, and removes one leading apostrophe to get the text back.
- The API's JSON answers keep every text as it is.
- `DownloadsTest` writes formulas through `Csv` and through a trial balance whose account bears a formula for a name,
  and checks that the texts come out neutralized while the amounts stay numbers.
