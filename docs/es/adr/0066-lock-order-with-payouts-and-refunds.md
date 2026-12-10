# 66. Un solo orden de los bloqueos para dispersiones, lotes, reembolsos, pagos, tarifas, cargos, devoluciones, asientos, reservas, cierre y reapertura

[English](../../adr/0066-lock-order-with-payouts-and-refunds.md) <!-- source: sha256 527d59c4aac57bd9 -->

- Estado: aceptada; modifica [ADR 58](0058-lock-order-with-prices-and-charges.md); modificada por [ADR 84](0084-lock-order-with-events-and-webhooks.md)
- Fecha: 26 de noviembre de 2026

## Contexto

El ADR 58 ordenó los bloqueos de los pagos, las tarifas, los cargos, las devoluciones, los asientos, las reservas, el
cierre, la reapertura y la incorporación. Las dispersiones agregan el contador de lotes de la organización, la fila de un
lote y las filas de las dispersiones; los reembolsos agregan la fila de un reembolso, y además bloquean la fila de su
pago desde un trigger. Un corte bloquea muchas dispersiones a la vez mientras se solicitan y se cancelan dispersiones, y
las respuestas del banco bloquean las dispersiones de una en una.

## Opciones consideradas

1. Tomar los bloqueos nuevos donde cada camino los necesite, y reintentar los interbloqueos.
2. El orden del ADR 58, con las filas de las dispersiones en el mismo lugar que las de los pagos, y ninguna
   transacción que mueva el dinero de dos dispersiones.

## Decisión

La opción 2, en READ COMMITTED. El orden del ADR 58 se mantiene, y su tercer lugar crece:

3. **Filas de pagos y de dispersiones.** La fila de un pago `FOR UPDATE`, luego la fila de su devolución y luego la de
   su reembolso (el trigger de los reembolsos vuelve a bloquear la fila del pago, que la transacción ya tiene). Para las
   dispersiones: primero el contador de lotes de la organización, luego la fila de un lote y luego las filas de las
   dispersiones, en orden de identificador. Un corte toma el contador y luego las dispersiones solicitadas que agrupa en
   lotes (`ORDER BY id ... FOR UPDATE`); el acuse de recibo del banco toma el lote y luego sus dispersiones; una
   solicitud no toma ninguna fila de dispersión (su dispersión es una fila nueva, que se escribe después de su asiento);
   una cancelación y cada respuesta del banco toman la fila de una dispersión; marcar un lote como respondido toma solo
   la fila del lote y lee sus dispersiones sin bloqueo. Ninguna transacción mueve el dinero de dos dispersiones.

El resto queda como lo tiene el ADR 58: primero la clave de idempotencia, luego las filas de las cuentas, las tarifas,
las reservas, los saldos en orden de cuenta y, al final, las filas nuevas. Nunca se llama al riel ni al banco mientras se
tiene alguno de estos bloqueos, o cualquier transacción abierta. El banco simulado, en su propio esquema, bloquea su
calendario antes que cualquier cuenta, y la fila de cada cuenta mientras numera la bandeja de salida de ese cliente.

## Consecuencias

- Ningún interbloqueo entre dispersiones, lotes, cortes, cancelaciones, respuestas del banco, reembolsos y todo lo que
  ordena el ADR 58, por construcción.
- Un corte espera a las cancelaciones de las dispersiones que tomaría, y ellas a él, y nada más espera a ninguno de los
  dos.
- El código nuevo que bloquee estas filas sigue el orden; las pruebas de concurrencia deberían mantenerlo así.
