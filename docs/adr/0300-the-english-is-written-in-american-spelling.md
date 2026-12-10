# 300. The English is written in American spelling, with one name for each thing

[Español](../es/adr/0300-the-english-is-written-in-american-spelling.md)

- Status: accepted
- Date: 2026-12-10

## Context

The English of the repository mixed two spellings: `catalogue` beside `catalog`, `licence` beside `license`, and
`behaviour`, `analysed`, `labelled`, `defence`, `colour` and `recognise`, among others, beside the American forms of
most of the rest. And one thing had two names: the time a merchant's payment waits before it can be spent was the
`release schedule` in the documents, the panel and part of the API's descriptions, and the `release delay` in the API's
fields, in the code and in the problem type `release-delay-out-of-range`. Nothing kept either from coming back.

## Considered options

1. Leave both, word by word.
2. British spelling throughout. The code, the API and the libraries it uses already write `license`, `catalog` and
   `organization`: the names of the code would keep one spelling and the prose another.
3. American spelling throughout, and one name for each thing, changed with a list of words and one command, and
   checked by `make lint`.

## Decision

Option 3. `deploy/docs/spelling.txt` lists each British form with its American one, and the `release schedule` as the
`release delay`; `make spelling` writes them in every file git tracks, and the `spelling` check of `make lint` fails on
any that comes back. A form changes only where it is prose: not inside a name of code (joined to a letter, a digit, an
underscore, a hyphen, a slash or a dot, or before the parenthesis of a call), not in capitals, not in Markdown's code
nor in a link's path, whose fragment follows the heading it names, and not in an address.

What does not change is in the list with its reason: the API's values, such as `cancelled` and `cancelling`, and the
texts the backend writes into its answers, which the panel knows by their shape (ADR 283); the names of files, of the
CI's jobs (main's rules require `Dependencies, licences, secrets and images` by that name), of keys and of identifiers;
the migrations, whose checksum Flyway checks; the data the measures wrote; and the third parties' names.

## Consequences

- One run changed some 770 forms. The documents that commands write, the OpenAPI document from what the API serves, the
  API reference and the commands' words, came out the same from their commands, and each Spanish pair changed only in
  the English it quotes, its fingerprint written again.
- British forms stay where they are names: `make audit`'s check `licences`, the variables of two scripts, the names of
  a few tests and the hold's description `Release schedule of the incoming payment …` that the API answers. Renaming
  them would change what a command, a test or an answer is called, which is not spelling.
- A form of the list that comes back in prose fails `make lint`; one that the list does not name is not seen, and is
  added to the list when it is found.
