# 39. Rail messages with the structure of ISO 20022, written by our own code, and no schema file in the repository

[Español](../es/adr/0039-rail-messages.md)

- Status: accepted
- Date: 2026-11-26

## Context

The ledger and the simulated rail need a message format with clear identifiers, statuses and reason codes.
ISO 20022 defines such messages and publishes their schemas.

## Considered options

1. JSON messages of our own design.
2. ISO 20022 structure, generated from the official schemas with a binding tool (JAXB), the schemas in the repository.
3. ISO 20022 structure in versions the simulator chooses, written and read by hand with the JDK's XML API.

## Decision

Option 3, in XML. The order is a pacs.008.001.08; the participant's answer, the rail's settlement confirmation and
its rejections are pacs.002.001.10; the return is a pacs.004.001.09; the status query is a pacs.028.001.03. The
versions are the simulator's own choice: nothing here claims that any real rail uses these messages or versions.
Rejection reasons come from ISO 20022's external code list ExternalStatusReason1Code, with these meanings: AC03
InvalidCreditorAccountNumber (the key is not a wallet of the participant), AC04 ClosedAccountNumber (wallet
closed), AM02 NotAllowedAmount (over the limit or not positive), AM03 NotAllowedCurrency (not COP), AM05
Duplication (an identifier already used with other content), AB05 TimeoutCreditorAgent (the participant did not
answer in time), AB06 TimeoutInstructedAgent (the rail did not finish in time) and MS03
NotSpecifiedReasonAgentGenerated (anything else). The reason of a return travels as a proprietary code of the
simulated rail. The key goes in the creditor account's proxy, with a proprietary type; the QR reference in the
structured remittance information. Amounts go in major units with two decimals.

Each side writes only what it sends and reads only what it needs; parsers refuse document type declarations and
external entities. No official schema file enters the repository or any image: schemas published by others are
not redistributed here.

## Consequences

- No code generation and no third-party schema in the repository; the messages are small and reviewable.
- Hand-written XML can drift from the official schemas unnoticed: it must be validated against them, with schema
  files obtained by whoever runs the check and kept outside the repository.
- Moving to other versions means editing two small writers and readers per side.
