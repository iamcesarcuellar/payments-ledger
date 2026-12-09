# 68. Las cuentas de destino copian al titular y nunca cambian; el banco decide sobre un código que no está en su directorio

[English](../../adr/0068-payout-destinations-and-limits.md) <!-- source: sha256 a5ce166e69ffe449 -->

- Estado: aceptada
- Fecha: 26 de noviembre de 2026

## Contexto

Una dispersión va a una cuenta bancaria del titular de la billetera. El banco necesita el código del banco, el tipo y el
número de la cuenta, y el nombre y el documento del titular; y un lote que se arma hoy debe llevar lo que decía la
cuenta de destino cuando se pidió la dispersión. Mantener el directorio de bancos de destino le corresponde al banco; el
libro mayor lo lee por medio de su adaptador.

## Opciones consideradas

1. Cuentas de destino editables, que leen los datos del titular en el corte de un lote.
2. Cuentas de destino que se escriben una sola vez, con el nombre y el documento del titular copiados cuando se
   agregan, que se desactivan y nunca se editan; el nombre del banco, tomado de su directorio, y un código que no está
   en el directorio, guardado sin nombre.
3. Rechazar todo código que no esté en el directorio.

## Decisión

La opción 2.

- **Qué guarda.** Una billetera en COP puede tener varias: el código de cuatro dígitos del banco y, cuando el
  directorio lo tiene, su nombre; ahorros o corriente; un número de 6 a 20 dígitos; y el nombre y el documento de
  identidad del titular, copiados cuando se agrega. Sin documento no hay cuenta de destino (422
  `payout-destination-document-required`). La misma cuenta está activa una sola vez en una billetera (409
  `payout-destination-already-exists`). Se agregan, se listan y se desactivan; nunca se editan ni se borran, así que un
  lote siempre lleva lo que decía la cuenta de destino.
- **El código del banco.** El panel ofrece los bancos del directorio. La API guarda sin nombre un código que no está en
  el directorio: el directorio que leyó el libro mayor puede ser más antiguo que el del banco, y quien decide es el
  banco cuando paga, y rechaza una dispersión así con RC01.
- **Límites de este producto.** Una dispersión va de COP 1.000 a COP 50.000.000 (`ledger.payouts.min-amount`,
  `max-amount`), desde una billetera activa en COP hacia una de sus cuentas de destino activas. La longitud del número,
  los límites y el corte son reglas de este producto, no normas.

## Consecuencias

- Una dispersión se puede rastrear hasta la cuenta y el titular exactos que nombró su archivo.
- Una cuenta de destino con un banco equivocado se acepta, y el banco la rechaza de forma visible, con su motivo.
- Un titular que cambia de cuenta agrega una cuenta de destino nueva y desactiva la anterior.
