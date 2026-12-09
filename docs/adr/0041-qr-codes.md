# 41. QR codes in merchant-presented structure with an identifier of the simulator's own

[Español](../es/adr/0041-qr-codes.md)

- Status: accepted; amended by [ADR 114](0114-the-names-of-the-api.md)
- Date: 2026-11-26

## Context

Merchants show a code that payers scan: static (the key alone; the payer types the amount) or dynamic (the key,
an amount and a reference that comes back with the payment). Bre-B's QR codes follow the EMV QR Code Specification
for Payment Systems (EMV QRCPS) in merchant-presented mode and may be static or dynamic (EMV® is a registered trademark
in the U.S. and other countries and an unregistered trademark elsewhere. The EMV trademark is owned by EMVCo, LLC.).
The simulator must never produce a code that a real app would take for its own.

## Considered options

1. A JSON payload in the code.
2. EMV QRCPS structure with an identifier of the simulator's own in the merchant account template.
3. A real scheme's identifiers.

## Decision

Option 2. The content is data objects of a two-digit identifier, a two-digit length and a value: 00 = "01"; 01 =
"11" static or "12" dynamic; 26, the merchant account template, with "SIM.PAYMENTSLEDGER" in its field 00 and the key
in the field of its type (01 document, 02 mobile, 03 email, 04 alphanumeric, 05 merchant code); 52, the merchant
category ("0000" when there is none); 53 = "170" (COP); 54, the amount (dynamic only, pesos with the centavos after a
dot); 58 = "CO"; 59, the name (up to 25 characters, without accents); 60, the city (up to 15, Medellin by default);
62 with the reference in its field 05 (dynamic only); and 63, the CRC-16 (polynomial 0x1021, initial value 0xFFFF) of
everything before it, its own identifier and length included, in four uppercase hexadecimal digits. The ledger hands
out the content (`GET /wallets/{walletId}/qr`); the panel draws the image and says that the code works with the
simulated rail only. The simulator reads a code back, checks its CRC and pays it; a dynamic code's reference reaches
the ledger in the order and stays with the payment.

## Consequences

- Codes look and parse like merchant-presented codes, and no real app can pay them.
- References are 1 to 25 letters, digits or hyphens; a dynamic code without one gets one generated.
- Emails longer than 64 characters cannot be keys, so every key fits in the template.
