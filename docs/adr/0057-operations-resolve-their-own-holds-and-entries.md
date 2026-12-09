# 57. Holds and entries that come from an operation are resolved and undone only by their own module

[Español](../es/adr/0057-operations-resolve-their-own-holds-and-entries.md)

- Status: accepted; amends [ADR 21](0021-journal-entry-model.md), [ADR 28](0028-holds-set-aside-in-the-balance.md),
  [ADR 29](0029-single-partial-capture.md) and [ADR 38](0038-returns-with-a-hold.md)
- Date: 2026-11-26

## Context

A hold placed by an operation (a return's, a payment's release schedule) could be captured or released by hand through
the holds API. Released by hand while its return waits for the rail, the return can no longer complete when the rail
settles it, and the ledger and the rail stop agreeing. In the same way, the entries API reversed the entry of a payment,
of a return or of the capture of such a hold, taking money out of a wallet without telling the rail.

## Considered options

1. Leave both open and document the risk.
2. Refuse them in the API by the record's origin, and hide the actions in the panel.
3. Refuse them in the database.

## Decision

Option 2. The database cannot tell a module's call from a person's: both go through the same entry points.

- **Holds.** Capturing or releasing by hand a hold that has an origin is 409 `hold-from-operation`, whatever its
  status. The module that placed it resolves it through the `Holds` entry point, and the worker's expiry job keeps
  expiring every hold at its date.
- **Entries.** Reversing by hand an entry of kind `incoming_payment` or `payment_return`, or the capture of a hold that
  has an origin, is 409 `entry-from-operation`; its module undoes it (a payment by its return). Manual entries and the
  captures of holds placed by hand are reversed as before, and `Ledger.reverse` stays open to modules.
- **Reading the origin.** Kinds and origins never change, so the check reads them without a lock, before the entry
  point takes its own. The entry's answer says whether it is reversible by hand (`reversible`), and the panel offers the
  actions only where the API accepts them.

## Consequences

- No manual action can leave the ledger and the rail disagreeing about a payment or a return.
- A module that needs its records undone writes its own way to do it.
