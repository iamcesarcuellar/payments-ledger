# 49. Prices are versions in force from an instant, ordered against payments by the organization's price lock

[Español](../es/adr/0049-prices-are-versions-in-force-from-an-instant.md)

- Status: accepted
- Date: 2026-11-26

## Context

An organization charges its merchants on the incoming payments they receive: a fee per rail (with an exception per
merchant that replaces it entirely), the VAT on that fee, the withholdings it decides to apply, and a delay before a
merchant's money is available. Every one of those prices changes over time. A payment must pay what was in force at the
instant it was credited, a change must apply to the payments credited after it, and the history of every price must
stay readable for statements, withholding summaries and reconciliation. Changes arrive while payments are being credited: the
instant a version starts and the instant a payment reads the prices must never disagree, even for a payment that reads
in the milliseconds between a change's insert and its commit.

## Considered options

1. One row per setting, updated in place, with an audit log beside it.
2. Versions with an effective date chosen by the caller, in the future or in the past.
3. Versions that are only ever inserted, each in force from the instant it is recorded, and a lock that orders changes
   against the payments priced with them.

## Decision

Option 3, in the `pricing` schema (migration V010).

- **Versions.** One table per price: `fee_tariffs` (the organization's default for a rail, or a merchant's exception
  when it names the merchant's wallet), `vat_rates`, `withholding_rules` with `withholding_rule_versions`,
  `release_delays` (default or exception) and `withholding_agents`. A version's identifier is a UUID version 7 whose
  timestamp is the instant it takes effect (a check ties both); triggers refuse every update, delete and truncate. The
  version in force at an instant is the latest of its series not after it. Ending a tariff or an exception, or switching
  a rule off, is a version too (`enabled` false): an exception that is off sends the merchant back to the default.
- **Nothing preset.** A new organization has no fee, no VAT rate, no withholding rule and no release delay. Only the demo
  data turns prices on, in one organization, with example rates (ADR 51).
- **Merchants.** Exceptions are keyed by the merchant's wallet: payments arrive at a wallet in COP, and a holder has one
  wallet per currency. Customers pay nothing and have no release delay.
- **Order.** A change takes effect at the instant after it takes the lock, and strictly after the organization's
  previous change, so versions are ordered by instant even within one millisecond (a unique index per series keeps one
  version per instant).
- **The price lock.** A transaction-level advisory lock keyed by the organization (a constant and the low 32 bits of its
  identifier, which are random in a UUID version 7). Pricing a merchant's payment takes it in shared mode before reading
  any price and keeps it until its transaction commits; a change takes it exclusively before reading or writing a price.
  So a change waits for the payments being priced, the payments that arrive meanwhile wait for the change, and the
  prices a payment read are exactly those in force at the instant it records. PostgreSQL queues heavyweight lock
  requests in order, so neither side starves the other; a row locked `FOR SHARE` by every payment and `FOR UPDATE` by
  a change would let a steady stream of payments starve the change. A customer's payment takes no lock: nothing it pays
  depends on a price.

## Consequences

- "The version in force when the payment was credited" is exact under concurrency, and every price keeps its whole
  history at no cost.
- A change of prices waits a few milliseconds for the organization's payments in flight, and they for it; payments of
  other organizations are not touched (two organizations whose keys collide only wait for each other's changes).
- Every merchant payment takes one shared advisory lock: lock-manager traffic on one lock per organization, to measure
  under load.
- Prices cannot be scheduled for a future date; that needs a decision of its own.
- The instant of a version and of a payment come from the services' clocks, which must agree, as for holds.
