# 284. The demo data and the captures, in each language

[Español](../es/adr/0284-the-demo-data-and-the-captures-in-each-language.md)

- Status: accepted
- Date: 2026-12-09

## Context

The captures come from a script that drives the real panel, with the demo's data
([ADR 276](0276-the-captures-come-from-a-script-that-drives-the-panel.md)). In Spanish, the panel's own words are
Spanish ([ADR 283](0283-the-panel-speaks-its-readers-language.md)), and it shows what a person wrote as it was written.
The demo writes its organizations, the descriptions of its entries, its notes and its payers as a person would, in
English: a picture in Spanish would show the two languages. And the pictures were taken with a clock that stood before
the simulated rail's days, which only move forward, one at each close: a settlement file appeared received before the
day it settles.

## Considered options

1. The panel translates the demo's words: they are what a person wrote, and the panel would have to tell them apart from
   anything else a person writes.
2. The demo writes its words in the language of its run, and each language of the captures has a demo of its own.
3. The Spanish pictures show the demo's English.

## Decision

Option 2.

- `LEDGER_DEMO_LANGUAGE=es` makes `deploy/local/demo-data.mjs` write in Spanish the organizations, the descriptions, the
  notes and the payers. The names of people, places and codes are the same in both. `make demo` writes English, as
  before.
- The organizations and the descriptions are how a repetition of the demo finds what it made, so a demo in one language
  does not find what the other made. `make captures` makes every language in one run, one after the other, each on a
  stack under test created afresh, with its demo written in that language: `CAPTURE_LANGUAGE` says which, English and
  Spanish if it is not said.
- The script finds the demo's names in the language of its run, in its own texts (`web/captures/texts`).
- The demo closes three days of the rail in a few minutes, so the rail's days run ahead of the clock. The script writes
  each day of the rail at its distance from the rail's open day, which it asks the simulator for, and every other date
  at its distance from the clock: a settlement file is never shown received before the day it settles. The dates the
  panel writes are still the same in every run.

## Consequences

- A picture in Spanish shows Spanish only, but for the names of people, places and codes.
- `make captures` takes about twice as long as with one language: two stacks under test, one after the other.
- The English pictures are made again in the same run as the Spanish ones, from the same commit.
