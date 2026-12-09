# 110. The limits of reports

[Español](../es/adr/0110-the-limits-of-reports.md)

- Status: accepted
- Date: 2026-11-27

## Context

A report reads a period of the ledger or of the projection. Without limits, one request could read years of lines or
build an answer of millions of rows in memory.

## Considered options

1. No limits.
2. Limits per report, in each module.
3. Two limits shared by every report, as properties: the longest period and the most rows of one answer.

## Decision

Option 3, under `ledger.reports`: `max-period` (366 days) and `max-rows` (100,000). A report asks for its start; its end
is now when left out. A longer period is refused with 422 `report-period-too-long` and one answer with more rows with 422
`report-too-many-rows`; each names the limit, and a CSV is refused before its first byte. The statement's JSON is paged,
so the rows limit bounds its CSV; the trial balance counts its accounts; the settlement its operations. Every report is
counted by report, format and outcome, with its rows, its bytes and its time (`ledger.reports.*`).

## Consequences

- No report can hold the API's memory or a database connection for long.
- What it costs: a longer period is asked for in pieces; there are no reports in the background, scheduled or in PDF.
