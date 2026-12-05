# 215. Telemetry without personal data

- Status: accepted
- Date: 2026-12-04

## Context

The logs already leave out secrets and personal data, and a check proves it after every run of the stack (ADR 179). The
telemetry is a second way out: a span's attributes carry the request's address, whose path names wallets, payments and
holders; a metric's label, if it ever took an identifier, would carry it into every series; and the logs travel to the
collector too. What the services send to the observability container must be held to the same rule as the logs.

## Considered options

1. Rely on review.
2. Remove the attributes known to carry identifiers, bound the labels in a catalogue, and search everything the services
   sent, before any sampling, for the values a run used.

## Decision

Option 2.

- **Spans** name their route, never their address: `url.path`, `url.full`, `url.query`, `http.url` and `http.target` are
  removed before a span is exported (`TelemetryConfiguration.ADDRESSES`). Statements keep their SQL text with its
  placeholders, never the bound values (ADR 9).
- **Labels** are the ones the catalogue (`docs/operations/signals.md`) lists, each with the most values it may take; no
  label names a person, an organization, a payment or any record (ADR 208), and the series' check fails on a label
  outside the catalogue or beyond its bound (ADR 207).
- **The search.** In the stack under test, the collector also writes everything it receives, before any sampling, to
  files inside its container (`deploy/observability/otelcol-dump.yaml`): every span with its attributes, every series
  with its labels, every log record. After the stack's tests, the check of the logs (`deploy/test/logs.sh`) searches
  those files with the same list it searches the logs with: the stack's secrets, the tokens, passwords, cookies and
  secrets the tests noted, and the documents and account numbers in the stack's database. It fails if it finds one, and
  names the file and the line, never the value. Each of the three files must hold something, or the search would prove
  nothing.

## Consequences

- What the check says is that it did not find those values in what the services sent during the run, not that no datum
  of a person could ever reach a signal.
- The files live only in the stack under test's container and go with it; the development stack does not write them.
- A new attribute or label that carries an identifier fails the search or the series' check in the same change.
