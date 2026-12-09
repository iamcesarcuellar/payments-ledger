# 19. The starter chart's codes follow no official catalogue

[Español](../es/adr/0019-starter-chart-codes-follow-no-official-catalogue.md)

- Status: accepted
- Date: 2026-11-26

## Context

The starter chart (ADR 16) numbered its system accounts 1105, 1110, 2105, 2205, 2305, 3105, 4105,
5105 and so on. Those codes have the shape of the accounts of Colombia's PUC, and almost all of them
mean something else there: in the PUC, 1105 is cash and 2205 is national suppliers. The chart already
said that it is not the PUC, but anyone who knows the PUC would read the codes as mistakes. No entry
exists yet, so the codes can still change at no cost.

## Considered options

1. The PUC's own codes for each system account.
2. Codes shaped like the PUC's, with meanings of the product's own (the chart as it was).
3. A numbering of the product's own that resembles no catalogue.

## Decision

Option 3. Each class keeps its round thousand (1000 to 5000), each system account takes a round
hundred inside its class, and the second currency of the same account takes the next number:
1100 rail clearing, 1200 and 1201 payout bank in COP and USD, 2100 and 2200 the wallet groups, 2300 and
2301 payouts in transit, 2400 VAT payable, 2500 withholdings payable, 3100 capital, 4100 fee income,
5100 rail costs, 5200 and 5201 bank costs, 5300 reconciliation adjustments. Names, types, purposes and
currencies stay as they were, and so does the catalogue version (1).

No migration carries the change: the catalogue lives in code and is written when each organization is
created, no database has been deployed, and the local one is recreated once.

## Consequences

- Nobody can mistake a system account for a PUC account with a different meaning.
- Wallet accounts take the new group codes (`2100.0000001`, `2200.0000001`); accounts an organization
  creates keep the parent's code, a dot and a segment.
- Mapping the chart onto an official catalogue, if a report ever needs it, is a separate table, not
  the codes.
