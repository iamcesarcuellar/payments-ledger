# 56. El resumen de retenciones reúne lo que necesita un certificado; no es un certificado

[English](../../adr/0056-the-withholding-summary.md) <!-- source: sha256 c976e975e2be1357 -->

- Estado: aceptada; modificada por [ADR 114](0114-the-names-of-the-api.md) y [ADR 180](0180-documents-and-accounts-leave-masked.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Una organización que les practica retenciones a los pagos de sus comercios certifica lo que retuvo. El artículo 381 del
Estatuto Tributario lista lo que contiene un certificado de retenciones por conceptos distintos de la relación laboral:
el año gravable y la ciudad donde se consignó la retención; el nombre o la razón social y el NIT del agente de
retención; su dirección; el nombre o la razón social y el NIT de la persona a quien se le practicó la retención; el
monto total y el concepto del pago sujeto a retención; el concepto y el monto de la retención; y la firma del agente de
retención. Normas consultadas en noviembre de 2026.

## Opciones consideradas

1. Expedir certificados, firmados, como documentos de la organización.
2. Un resumen de esos datos por comercio y por año, por la API y como una vista para imprimir, sin firma.
3. Nada: que cada organización exporte sus cargos.

## Decisión

La opción 2: `GET /api/v1/wallets/{walletId}/withholding-summaries/{year}`, y una vista para imprimir en el panel, en
`/wallets/{walletId}/withholding-summaries/{year}`.

- **El agente.** Los datos de la organización como agente de retención son una versión propia (ADR 49): razón social,
  NIT con su dígito de verificación (el algoritmo de la DIAN, como los NIT de los titulares), dirección y ciudad. El
  resumen muestra la ciudad del agente como la ciudad donde se consignaron las retenciones. Sin estos datos no se activa
  ninguna regla ni se hace ningún resumen (422 `withholding-agent-required`).
- **El comercio.** El nombre del titular y su documento de identidad; sin documento no hay resumen (422
  `merchant-document-required`). Solo las billeteras de los comercios tienen uno (422 `wallet-not-a-merchant`).
- **Las cifras.** Por regla y porcentaje: el impuesto, el concepto (el nombre de la regla tal como se aplicó), el
  porcentaje, la base (los montos de los pagos a los que se aplicó) y lo que se retuvo; y el total de los pagos sujetos
  a retención y su concepto (pagos entrantes por el riel de pagos inmediatos). Cuentan los pagos completados y no
  devueltos, según el día en que se acreditaron en la hora de Colombia (America/Bogota), a partir de los cargos escritos
  para siempre (ADR 50).
- **Lo que no es.** No lleva firma y no es por sí solo un certificado con valor legal; expedir los certificados es
  obligación de cada organización. El panel lo dice, y dice que se genera con datos sintéticos. Las rutas, los
  documentos y el código del producto lo llaman «resumen de retenciones»; la palabra «certificado» queda para el
  documento que expide cada organización.

## Consecuencias

- Una organización tiene los datos que necesita su certificado, y cada cifra se puede rastrear hasta los cargos.
- Un pago devuelto sale del resumen en el momento en que se completa su devolución, sin importar cuánto sumaban sus
  cargos.
- Firmar, numerar o enviar certificados, y cualquier otro reporte que pida una autoridad tributaria, quedan por fuera
  de este producto.
