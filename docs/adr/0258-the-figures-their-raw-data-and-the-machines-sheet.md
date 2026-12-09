# 258. The figures, their raw data and the machine's sheet

[Español](../es/adr/0258-the-figures-their-raw-data-and-the-machines-sheet.md)

- Status: accepted; amends [ADR 148](0148-static-analysis-every-warning-is-an-error.md)
- Date: 2026-12-07

## Context

A figure in a document says nothing without where, when and how it was measured, and grows false the day the code or the
machine changes. The raw data of one whole run of the load takes 20 MB, compressed.

## Considered options

1. Only the figures, written by hand into the document.
2. Every run's raw data in the repository.
3. A summary of each published run in the repository, with the fingerprints of its raw data; the document's figures and
   charts written by a script from those summaries; and a check that fails when the document says a figure they do not.

## Decision

Option 3.

- **The machine's sheet** (`make machine`): the processor, the memory, the disk, the system, Docker and the limits of each
  container of this project; of whatever else the machine runs, only how many containers, the memory they hold and the
  processors they take. Each run keeps one, taken as it starts.
- **Every run leaves everything in `target/load` or `target/chaos`**: each request k6 noted, what each container and the
  database did each second, k6's own summary, the checks and the invariants. Git ignores it.
- **A jump of the machine's clock is taken out of every time.** The clock of a virtual machine may run slow for hours, and be
  put forward by a second every half a minute: whatever was under way would count that second as its own. With each sample, a
  run notes what the clock said and how long the machine had been up, which does not jump; what the one moved beyond the other
  is taken out (`deploy/load/clock.mjs`), and each run's figures say how much it was.
- **What a document publishes is kept** in `docs/performance/data`, a folder for each set of runs: each scenario's
  `figures.json`, computed from the raw data, and the sheet. The load's carry the SHA-256 of the raw files they come from:
  the requests, and what the containers and the database did.
- **The documents' figures, tables and charts are written by `make figures`** (`deploy/load/document.mjs`) from that folder,
  and `make lint` fails when a document says one they do not give. Any other number in their prose must be in a list that
  says it is given: what a run was told to do, or a setting, never what it measured.

## Consequences

- Each figure of the document has its run, its date, its commit and the command that repeats it; a figure nobody can
  recompute cannot be written.
- The raw data of a published run is only as durable as the machine that made it: its fingerprints say whether a copy is
  the same, not where it is.
- A clock that is slow between its jumps stays slow in the figures: they give each time short by as much, and the document
  says by how much.
- A run on another machine gives other figures: they are measures, not promises.
