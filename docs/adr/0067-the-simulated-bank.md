# 67. The simulated bank lives in the simulator, signed like the rail, behind the ledger's own bank interface

[Español](../es/adr/0067-the-simulated-bank.md)

- Status: accepted; amends [ADR 2](0002-module-boundaries.md) and [ADR 43](0043-simulator-state.md); amended by [ADR 180](0180-documents-and-accounts-leave-masked.md)
- Date: 2026-11-26

## Context

Payouts need a bank: one that receives files, decides them, keeps each client's account and publishes its answers. A
real one cannot be used, and a bank of its own would add a container and a base image to the local stack. The
simulator already knows each organization as a participant, signs every message with that participant's secret (ADR
42) and keeps its state in the stack's PostgreSQL (ADR 43).

## Considered options

1. A new service for the bank.
2. A package of the simulator, with a schema of its own, whose client is the organization's participant, behind an
   interface of the ledger's own.
3. A fake inside the ledger.

## Decision

Option 2.

- **Where.** The `bank` package of the rail simulator, its state in the `bank` schema created by the simulator's V002 in
  its own history. It shares no table with the ledger or with the rail but the participants it reads.
- **Who.** The bank's client is the organization, with the participant identifier it already has in the simulator; its
  account opens the first time it is needed. The payouts module learns the participant through payments'
  `RailParticipants`, which enrolls the organization the first time any module needs it.
- **Messages.** Its participant endpoints, under `/bank/v1` and not forwarded by the panel, take a batch file, list the
  outbox after a cursor, serve a published file and answer how a batch stands, each request and answer signed with the
  same headers and secrets as the rail's. Its files follow ISO 20022: the batch is a pain.001.001.09
  (CustomerCreditTransferInitiation), the status report a pain.002.001.10 (CustomerPaymentStatusReport), in which ACSC is
  paid and RJCT rejected, and the return of a payout already paid a camt.054.001.08 (BankToCustomerDebitCreditNotification).
  They are written and read by this repository's code from the public definitions, with the parsers' precautions of the
  rail's, and have not been validated against the official schemas. Each file has an identifier, a type, a message
  identifier and its SHA-256; the same message with the same bytes is received once, and with other bytes refused.
- **Its own API**, under `/api/v1/bank` and without authentication like the rail's (ADR 34): the business date and
  closing the day, accounts and balances, deposits (a reference used once per account), the files received and
  published, batches, the directory and the faults. Since ADR 180 it serves the content of the published files only,
  and shows batches' accounts and documents masked.
- **In the ledger**, the module talks to the bank through `PayoutBank`, its own interface: the directory, building a
  batch's file, the upload, the outbox, a download, reading a file and a batch's state. `SimulatorBank` is its only
  implementation; it signs with the rail adapter's `RailSignatures` and writes and reads XML with its `Xml`. Changing
  banks is writing another adapter.

## Consequences

- No new container, image or port; the bank's state survives `make down` and `make up` with the rest.
- The bank, like the rail, is a simulator of this repository: it connects to no bank and no clearing house, its data
  is synthetic and its destination banks are fictitious, as their names say.
- The payouts module depends on payments for the participant and on its simulator adapter for signatures and XML; a
  bank of another kind would bring its own.
- The simulator's own API must get authentication before it runs anywhere but a laptop.
