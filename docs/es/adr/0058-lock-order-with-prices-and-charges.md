# 58. Un solo orden de los bloqueos para pagos, tarifas, cargos, devoluciones, asientos, reservas, cierre y reapertura

[English](../../adr/0058-lock-order-with-prices-and-charges.md) <!-- source: sha256 967562d2aa4790ee -->

- Estado: aceptada; reemplaza [ADR 44](0044-lock-order-with-payments.md); modificada por [ADR 66](0066-lock-order-with-payouts-and-refunds.md)
- Fecha: 26 de noviembre de 2026

## Contexto

El ADR 44 ordenó los bloqueos de los pagos, las devoluciones, los asientos, las reservas, el cierre, la reapertura y la
incorporación de deltas. Las tarifas agregan dos bloqueos: el bloqueo de tarifas de la organización (ADR 49), compartido
por cada pago de un comercio al que se le aplica una tarifa y exclusivo para cada cambio de una tarifa, y la fila de los
cargos de un pago, bloqueada cuando una devolución los deshace (ADR 55). Ahora una devolución también libera la reserva
del plazo de liberación del pago antes de crear la suya (ADR 54).

## Opciones consideradas

1. Tomar los bloqueos nuevos donde cada camino los necesite, y reintentar los interbloqueos.
2. Aislamiento serializable y reintentos.
3. El orden del ADR 44, con el bloqueo de tarifas y la fila de los cargos entre las filas del pago y las reservas.

## Decisión

La opción 3, en READ COMMITTED.

1. **La clave de idempotencia** (ADR 24) se toma primero.
2. **Filas de las cuentas**, como en el ADR 44: una cuenta superior `FOR SHARE` antes que su hija `FOR UPDATE`; la fila
   de un titular, sola.
3. **Filas de los pagos**: la fila de un pago `FOR UPDATE`, luego la de su devolución, como en el ADR 44.
4. **Tarifas**: el bloqueo de tarifas de la organización, compartido cuando a un pago se le aplica una tarifa (después
   de la fila de su pago), exclusivo cuando cambia una tarifa (después de la clave de idempotencia; un cambio no toma
   nada más); luego la fila de los cargos de un pago `FOR UPDATE`, cuando una devolución los deshace. Las versiones de
   las tarifas se leen sin bloqueo.
5. **Filas de las reservas**: una captura o una liberación toma la fila de su reserva `FOR UPDATE` antes que cualquier
   saldo; una devolución libera la reserva del plazo de liberación del pago y luego crea la suya; el trabajo de
   vencimiento toma las reservas que llegaron a su fecha con `FOR UPDATE SKIP LOCKED`.
6. **Filas de los saldos**, en el orden del identificador de la cuenta, todas las que necesita una transacción tomadas
   antes de que se mueva cualquiera de ellas; las cuentas de sistema nunca se bloquean.
7. **Filas nuevas**, al final: asientos, líneas, deltas, reservas, devoluciones, versiones y cargos. Los cargos de un
   pago se escriben apenas se calculan, antes de que se bloqueen los saldos de su asiento: insertarlos solo toma un
   bloqueo KEY SHARE sobre la billetera y las versiones que nombran, y ningún camino de este orden las bloquea de una
   forma que choque con eso.

Nunca se llama al riel mientras se tiene cualquiera de estos bloqueos, o cualquier transacción abierta.

## Consecuencias

- Ningún interbloqueo entre pagos, cambios de tarifas, cargos, devoluciones, asientos, reservas, cierre, reapertura e
  incorporación de deltas, por construcción.
- Un cambio de tarifas espera a los pagos de la organización a los que se les está aplicando una tarifa, y ellos a él
  (ADR 49); nada más espera a ninguno de los dos.
- El código nuevo que bloquee estas filas sigue el orden; las pruebas del orden deberían mantenerlo así.
