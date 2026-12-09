# 69. The simulated rail settles several returns of a transfer up to what it settled

[Español](../es/adr/0069-partial-returns-in-the-simulated-rail.md)

- Status: accepted; amends [ADR 43](0043-simulator-state.md)
- Date: 2026-11-26

## Context

Refunds go back to the payer as returns of part of a transfer (ADR 65), and a payment may be refunded several times.
The simulated rail allowed one settled return per transfer (ADR 43) and refused a second one as a duplicate (AM05).

## Considered options

1. A message of its own for partial returns.
2. The same return message (pacs.004) for any amount, several per transfer, while what they add up to stays within what
   the transfer settled.

## Decision

Option 2 (V002 of the simulator). A transfer is returned in parts by several returns; one that would take what they add
up to beyond what the transfer settled is rejected with AM02 (NotAllowedAmount). The position moves with each settled
return. A trigger locks the transfer's row and adds up its settled returns on every return written, so two returns at
once are checked one after the other. The same message again still answers the same decision, and its identifier with
other content is still AM05. The whole return of before is a return of the whole amount and works as it did.

## Consequences

- Refunds and whole returns share one message and one rule at the rail: never more than what was settled.
- The ledger keeps its own rule on top: a payment is either refunded in parts or returned whole.
