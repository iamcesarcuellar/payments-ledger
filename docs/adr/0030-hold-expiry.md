# 30. Holds expire at their date for captures; the worker returns the money

[Español](../es/adr/0030-hold-expiry.md)

- Status: accepted; amends [ADR 29](0029-single-partial-capture.md)
- Date: 2026-11-26

## Context

Every hold must end even if nobody resolves it, and the release schedule of merchants will rely on that:
their money enters held and becomes available on its date. Past its date a hold must not be captured,
whether or not anything has run yet, and money must never become available early by mistake. A
deployment of three services has no scheduler inside the database.

## Considered options

1. Expire on access: whoever reads or writes a hold past its date resolves it.
2. A scheduler inside PostgreSQL (`pg_cron`), an extension the image does not carry.
3. A job in the worker that expires holds in batches, while captures check the date themselves.

## Decision

Option 3.

- **Lifetimes.** From 1 minute to 30 days (720 hours), 7 days when none is given, from the instant the
  ledger places the hold; a check constraint repeats the range. The API takes `expiresIn` in seconds and
  answers `expiresAt`: a lifetime relative to the server's own instant cannot fall out of range because of
  a client's clock, as an absolute time computed on that clock could. Out of range is 422
  `hold-expiry-out-of-range`. The Java entry point takes a `Duration`.
- **The job.** `ledger.jobs.HoldExpirer`, on only in the worker (`ledger.holds.expiry.enabled`), runs every
  5 seconds. Each batch of up to 500 is one transaction: due holds locked with `FOR UPDATE SKIP LOCKED`
  (oldest expiry first), their balances locked in account order, what they held returned, and the holds
  marked `expired` at the run's instant, which a check keeps at or after their expiry.
- **Between the date and the job.** The hold still counts as held: the error stays on the safe side. It can
  no longer be captured: the capture checks the date (409 `hold-expired`) and a check keeps every capture
  before its hold's expiry. It can still be released by hand, which returns its money at once.
- **Telemetry.** `ledger.holds.resolved` counts expiries (outcome `expired`) as it counts captures and
  releases; each run reports the holds waiting past their expiry and how long the oldest has waited
  (`ledger.holds.expiry.pending`, `ledger.holds.expiry.oldest.age`).

Option 1 leaves money held for as long as nobody looks, and makes reads write. Option 2 adds an extension
and puts the job where the code cannot follow it.

## Consequences

- Money returns a few seconds after the date, never before it.
- A stopped worker keeps money held longer, never spends it; the age gauge keeps growing.
- A release schedule longer than 30 days, or a hold that must outlive the maximum, needs a new decision.
- Short holds (a minute) serve instant payments; the default suits two-phase purchases.
