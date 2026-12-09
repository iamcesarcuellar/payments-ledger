# 208. No signal by organization

[Español](../es/adr/0208-no-signal-by-organization.md)

- Status: accepted
- Date: 2026-12-04

## Context

The ledger serves many organizations from one deployment. An operator who sees a fault wants to know whom it touches:
which organization's invariant fails, whose reconciliation has differences, whose events wait. A metric labelled with
the organization answers that on a dashboard at once.

Such a label grows with every customer: each organization multiplies every series that carries it, and the observability
container, sized for the product, would hold as many series as the business has clients (ADR 207). An organization's
identifier is also a datum of a customer, which the telemetry is kept free of (ADR 215), and it would travel to whatever
stores and forwards the metrics.

## Considered options

1. Label the metrics that concern an organization with its identifier.
2. Label only the organizations with the most activity, and the rest as "other".
3. No metric carries an organization: the metrics count how many organizations are in a state, and whom a fault touches
   is read where the data already is.

## Decision

Option 3. No metric, and no label of one, names an organization, a user, a wallet, an account, a payment, an entry or a
key. Where a fault is per organization, the metric counts the organizations in that state, labelled by the rule or the
part at fault: `ledger.invariants.failing` by invariant, `ledger.reconciliation.unexplained.organizations`, the
consumers' failed events by consumer. Whom it touches is read in the product's own places, with the access the product
already controls:

- the panel, which shows each organization its own reconciliation, statements and health;
- `make invariants ORGANIZATION=<id>`, the seals' and the events' commands, which name the organizations at fault;
- the logs and the traces of the moment, which carry the identifiers of the events they handle and stay inside the
  operator's own observability, with its retention (ADR 216).

The catalogue of signals (docs/operations/signals.md) lists what is never a label, and the series' check fails on a label
outside the catalogue or beyond its bound (ADR 207).

Option 1 makes the number of series a function of the number of clients and puts customers' identifiers into the
metrics. Option 2 still names the largest clients, and its "top" changes the series as their activity changes.

## Consequences

- The number of series does not grow with the number of organizations: the series' check measures it against a cap
  that holds for any number of them.
- A dashboard says that an invariant fails in two organizations, not in which; the runbooks say which command names
  them.
- A per-organization view for operators, if one is ever needed, belongs in the product (the panel and its API, with
  their roles), not in the metrics.
