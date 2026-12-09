# 56. The withholding summary gathers what a certificate needs; it is not a certificate

[Español](../es/adr/0056-the-withholding-summary.md)

- Status: accepted; amended by [ADR 114](0114-the-names-of-the-api.md) and [ADR 180](0180-documents-and-accounts-leave-masked.md)
- Date: 2026-11-26

## Context

An organization that withholds on its merchants' payments certifies what it withheld. Article 381 of the Estatuto
Tributario lists what a certificate of withholding on concepts other than employment contains: the taxable year and
the city where the withholding was deposited; the name or business name and NIT of the withholding agent; its address;
the name or business name and NIT of the person withheld from; the total amount and the concept of the payment subject
to withholding; the concept and amount of the withholding; and the withholding agent's signature. Norms consulted in
November 2026.

## Considered options

1. Issue certificates, signed, as documents of the organization.
2. A summary of those data per merchant and year, through the API and as a printable view, without a signature.
3. Nothing: let each organization export its charges.

## Decision

Option 2, `GET /api/v1/wallets/{walletId}/withholding-summaries/{year}`, and a print view in the panel at
`/wallets/{walletId}/withholding-summaries/{year}`.

- **The agent.** The organization's details as withholding agent are a version of their own (ADR 49): legal name, NIT
  with its check digit (the DIAN's algorithm, as holders' NITs), address and city. The summary shows the agent's city
  as the city where the withholdings were deposited. Without these details no rule is switched on and no summary is
  made (422 `withholding-agent-required`).
- **The merchant.** The holder's name and identity document; without a document there is no summary (422
  `merchant-document-required`). Only merchants' wallets have one (422 `wallet-not-a-merchant`).
- **The figures.** Per rule and rate: the tax, the concept (the rule's name as applied), the rate, the base (the amounts
  of the payments it was applied to) and what was withheld; and the total of the payments subject to withholding and
  their concept (incoming payments through the instant-payment rail). They count the payments completed and not
  returned, by the day they were credited in Colombia's time (America/Bogota), from the charges written for good
  (ADR 50).
- **What it is not.** It carries no signature and is not by itself a certificate with legal value; issuing
  certificates is each organization's obligation. The panel says so, and that it is generated with synthetic data.
  The product's routes, documents and code call it a withholding summary; the word certificate is kept for the
  document each organization issues.

## Consequences

- An organization has the data its certificate needs, figure by figure traceable to the charges.
- A returned payment drops out of the summary the moment its return completes, whatever its charges added up to.
- Signing, numbering or sending certificates, and any other report a tax authority asks for, are outside this product.
