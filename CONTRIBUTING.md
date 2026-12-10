# Contributing

[Español](CONTRIBUTING.es.md)

How work is done in this repository: running it, its tests, the way to main, and how a decision, a document, a migration
or an event is added. For whoever reads the code or wants to report something.

This is a personal project. Reports of a defect and questions are welcome, as issues; a vulnerability goes through
[the security policy](SECURITY.md), never in public. Changes from other people are not taken: open an issue instead of a
pull request.

## Run it

It needs Docker, with Compose, and `make`; the tools of the build and the checks run in containers of pinned images.
`make demo` builds the images, starts the local stack and loads the synthetic demo data; `make down` stops it, and
`make clean` removes its containers, volumes and built images. [The local stack](docs/local-stack.md) says what to open,
and [the commands](docs/commands.md) lists every command by what it does.

## Test it

`make test` runs the backend's sets on a test database made afresh, `make test-web` the panel's, and `make lint` every
static check, each warning an error. [Testing](docs/testing.md) says what each set covers, what it can claim, and where a
new test goes.

## The way to main

Work goes on a branch. A change reaches main only after the CI passes on its branch; main then moves to it by
fast-forward, with signed commits, and its history is never rewritten. Before the first push, `make lint`, `make audit`
and `make coverage` pass on the machine. The CI's jobs are listed in [testing](docs/testing.md#the-ci).

## A decision

Each decision has a record in [docs/adr](docs/adr/README.md), written when the decision is taken: the next number, a file
`NNNN-a-short-name.md`, and the sections Context, Considered options, Decision and Consequences. A record is history and
is never rewritten: a decision that changes gets a new record, whose status line says which record it amends or
supersedes, and the older record's status line says it back. `make reference` writes the record into the index; its
topic is written there by hand. `make lint` fails when the numbering, a status or the index is not in order. A record is
born with its Spanish pair, as every document is.

## A document

Everything a person reads is written in English and in the Spanish of Colombia
([ADR 282](docs/adr/0282-every-document-has-its-spanish-pair-and-make-lint-keeps-them-together.md)). A document of `docs`
has its Spanish in `docs/es`, under the same name; the panel's texts have a file per language. When the English changes,
the Spanish changes with it, and `make fingerprint DOCUMENTS=docs/es/<document>` records that the change was carried
across: `make lint` fails until then, and when a pair says other figures, links or code. The words are those of
[the glossary](docs/glossary.md), and [the style sheet](docs/spanish-style.md) says how they are written. The English is
written in American spelling, with one name for each thing: `make spelling` writes the words of
[its list](deploy/docs/spelling.txt) so, and `make lint` fails on one written otherwise
([ADR 300](docs/adr/0300-the-english-is-written-in-american-spelling.md)).

## A migration

The database changes only by migrations of plain SQL, applied in their own jobs before the services start
([ADR 6](docs/adr/0006-plain-sql-migrations.md), [ADR 176](docs/adr/0176-each-service-connects-with-a-role-of-its-own.md)).
A new one is a file `V<number>__<what_it_does>.sql`, with the next number, in the `db/migration` folder of the module
whose schema it changes; the simulator's go in `db/rail` of its service. A migration already applied never changes.
`make test-previous` runs the version before's smoke tests against the new schema, and each guarantee of the database
needs its case among the guarantees' tests ([testing](docs/testing.md#adding-a-test)).

## An event

A new type of event is one constant of `EventCatalog`, with its version, its topic and whether webhooks may receive it;
its body in the JSON Schemas of [docs/events/schemas](docs/events/schemas/); and its row in
[the catalog](docs/events/README.md#catalog), which `make lint` checks against the code.
[Versions and compatibility](docs/events/README.md#versions-and-compatibility) says when a change needs a new version, and
`make test-contracts` compares the schemas with main's ([the contracts](docs/testing.md#the-contracts)).
