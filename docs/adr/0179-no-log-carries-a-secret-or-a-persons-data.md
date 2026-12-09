# 179. No log carries a secret or a person's data

[Español](../es/adr/0179-no-log-carries-a-secret-or-a-persons-data.md)

- Status: accepted; amends [ADR 143](0143-the-full-stack-under-test-is-a-compose-profile.md)
- Date: 2026-12-02

## Context

Every service writes JSON lines with the trace's identifier (ADR 9); the panel's web server writes one line per
request; PostgreSQL, Kafka and the migration jobs write their own. Nothing checked what those lines carried, and the
review found three ways for a value to reach them:

- PostgreSQL tells the values of a row it refuses in its error's detail (the key that already exists, the row a check
  refused), and the driver copies that detail into its exception's message, which an error line or a trace may carry.
- PostgreSQL writes, by default, that detail and the statement that failed into its own log.
- nginx writes a failed request's whole line, query included, into its error log, and the panel's console of the
  simulated rail resolves a key by its type and value in a query: a document is such a value.

## Considered options

1. A filter in every logger that rewrites what looks like a document, an account or a token.
2. Keep the values from reaching the logs where they start, and check the logs of the whole stack, after its
   end-to-end tests, for the very values the run used.
3. Both.

## Decision

Option 2. A filter guesses at shapes: a number of ten digits is an account, a document and an amount alike, and a new
shape passes unseen. The places a value can start from are few and known; a check that looks for the values themselves
finds what a guess would miss.

- **The services.** Every pool of connections is told not to copy the database's detail into the driver's messages
  (`logServerErrorDetail=false`, set by a bean of the telemetry configuration every service loads), and every
  connection of the migration jobs too. The message keeps the constraint's name; the detail stays in the error's own
  fields, which no code of the product logs or answers. The answers' problems tell nothing from inside (ADR 163).
- **The databases.** The three of `compose.yaml` log their errors without detail, hint, query or context
  (`log_error_verbosity=terse`) and without the statement that failed (`log_min_error_statement=panic`).
- **The web server.** Its access log keeps the path without its query, and no cookie and no body, as before. The route
  of the simulator's API logs critical errors only.
- **The check.** `deploy/test/logs.sh` runs in `make test-stack` and `make test-web` after their end-to-end tests,
  before the stack under test is removed, over the logs of every one of its services. It looks, as whole words, for
  the stack's own secrets as its containers received them (the databases' passwords, the keys that seal secrets, the
  rail's signing secret, the worker's operations token), for every document, document key, payer's account and
  destination's account in the stack's database, and for the tokens, passwords, session and CSRF cookies and
  once-shown secrets that the tests noted while they ran. It names the log and the line where it finds one, never the
  value, and fails the run. The values the tests note are removed with the stack.
- **The tests.** `DatabaseErrorDetailTest` raises a refusal with a document in its detail through the services' pool
  and through a migration job's connection; `ContainersTest` reads the databases' settings from `compose.yaml`; and
  while the simulator is away, the stack's tests ask the web server to resolve a document key, so that the check of
  the logs fails if the web server wrote the request's line.

## Consequences

- A refused row is diagnosed by the constraint the message names, and by the error's fields in code: the values are
  not in the logs.
- The check looks for the values a run used and that are eight characters or longer and not a plain word (a plain
  word would be found in any text): the local stack's example password is one, and is not looked for.
- Logs still carry identifiers of records (organizations, wallets, payments, entries) and the paths of requests. Where
  logs are kept, for how long and who reads them is the operator's to decide (`docs/security/threat-model.md`).
