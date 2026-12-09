# 206. A refusal of the database is answered for the rule that refused it

[Español](../es/adr/0206-a-refusal-of-the-database-is-answered-for-the-rule-that-refused-it.md)

- Status: accepted
- Date: 2026-12-04

## Context

The database keeps the rules that must hold whatever the code does (ADR 128): unique keys, checks and triggers. Several
services check a rule first and also catch the database's refusal, for the case where two requests pass the check at the
same time: an address registered twice at once, a token's name, an account's code, a holder's document, an entry
reversed twice, a bank file applied twice, a batch file or a deposit received twice at the simulated bank.

The ledger's money path already read which rule refused its statements (ADR 132). The others caught every refusal of
their kind and answered their own problem, whichever rule had refused: a token refused by a check on the length of its
fingerprint was answered `409`, as if another token were already called by its name. A defect looked like a conflict
of the caller's, nobody was told, and no signal counted it.

## Considered options

1. Keep catching by the kind of exception.
2. Read the rule's name from PostgreSQL's report (its constraint field) and answer the case only when the rule is the
   one the case is about; let any other refusal go on as an unexpected error.
3. Check the rules again in a new transaction after a refusal, to tell the cases apart.

## Decision

Option 2. `DatabaseRefusals` in `common` reads the name of the constraint, or of the unique index, from PostgreSQL's
report wherever the driver left it (the cause, a deeper cause, or the next exception of a batch). Each handler names the
rule it expects, as a constant next to the code that relies on it, and asks whether that one refused:

| Where | The rule it expects | Its answer |
|---|---|---|
| Registration | `users_email_key` | `409 email-already-registered` |
| A token's creation | `api_tokens_live_name_key` | `409 token-name-taken` |
| An account's creation | `accounts_code_unique` | `409 account-code-taken` |
| A holder's creation and its document | `holders_document_unique` | `409 holder-document-taken` |
| An entry's reversal | `entries_reversed_once` | `409 entry-already-reversed` |
| A bank answer file applied | `bank_files_one_applied` | the file counts as applied already (ADR 138) |
| A batch file received by the simulated bank | `files_received_once`, `batches_message_unique` | the receipt of the first |
| A deposit at the simulated bank | `deposits_reference_unique` | the deposit already written |

Any other refusal goes on as it is. The API answers it `500 internal-error`, which says nothing of the database; the
log line keeps the exception without the row's values (ADR 179); and the HTTP server's metric counts it among the
server's errors, which the objectives of the money path read. A job that meets one fails its run, which its own signals
count.

Option 3 costs a transaction for every refusal and still guesses. Option 1 hides defects.

## Consequences

- A refusal by an unexpected rule is a visible error of the server, never a conflict the caller cannot resolve.
- A rule renamed in a migration without its handler turns its case into an error of the server, which the tests of the
  races catch.
- Each case is tested with a rule of the test's that refuses the write as a unique key would: the answer is `500`, it
  names nothing of the database, and the server's errors count one more.
