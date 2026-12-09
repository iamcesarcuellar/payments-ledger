# 44. Un solo orden de los bloqueos para pagos, devoluciones, asientos, reservas, cierres y reaperturas

[English](../../adr/0044-lock-order-with-payments.md) <!-- source: sha256 afc4508296b5278d -->

- Estado: reemplazada por [ADR 58](0058-lock-order-with-prices-and-charges.md); reemplaza [ADR 31](0031-lock-order-with-holds.md)
- Fecha: 26 de noviembre de 2026

## Contexto

El ADR 31 ordenó los bloqueos de los asientos, las reservas, el cierre, la reapertura y la incorporación de deltas.
Los pagos agregan filas propias que se bloquean junto con las del libro mayor: un aviso de liquidación bloquea su
pago y luego registra un asiento; una devolución bloquea su pago y su devolución, y luego crea, captura o libera una
reserva. Las llaves y los documentos de los titulares agregan filas que se bloquean solas.

## Opciones consideradas

1. Bloquear a medida que avanza cada camino, y reintentar los interbloqueos.
2. Aislamiento serializable y reintentos.
3. El orden del ADR 31, ampliado: la fila de un pago y la de su devolución antes de cualquier reserva o saldo.

## Decisión

La opción 3, en READ COMMITTED.

1. **La clave de idempotencia** (ADR 24) se toma primero.
2. **Filas de cuentas** (módulo accounts): la cuenta superior `FOR SHARE` antes que su cuenta hija `FOR UPDATE`,
   cuando se crea, se cierra o se reabre una cuenta o una billetera. Los asientos, las reservas y los pagos nunca
   bloquean filas de cuentas. La fila de un titular se bloquea sola, para darle su documento.
3. **Filas de pagos** (módulo payments): la fila de un pago `FOR UPDATE`, y luego la de su devolución. Un aviso de
   liquidación, y el worker cuando aplica la respuesta de una consulta, bloquean primero el pago; resolver una
   devolución lee sin bloqueo qué pago devuelve, luego bloquea el pago y después la devolución. La fila de una llave
   se bloquea sola.
4. **Filas de reservas**: una captura o una liberación toma la fila de su reserva `FOR UPDATE` antes de cualquier
   saldo; el trabajo de vencimiento toma las reservas vencidas con `FOR UPDATE SKIP LOCKED`.
5. **Filas de saldos**, en el orden del identificador de la cuenta, todas las que necesita una transacción tomadas
   antes de que se mueva cualquiera de ellas (ADR 31, sin cambios): los asientos bloquean los saldos que actualizan
   directamente y toman un bloqueo key share sobre los que se pueden cerrar; las cuentas de sistema (1100, 2600) nunca
   se bloquean.
6. **Filas nuevas** al final: asientos, líneas, deltas, reservas, devoluciones.

Nunca se llama al riel mientras se tiene alguno de estos bloqueos, o una transacción abierta.

## Consecuencias

- Ningún interbloqueo entre pagos, devoluciones, asientos, reservas, cierre, reapertura e incorporación de deltas, por
  construcción.
- La fila de un pago pone en orden sus avisos, el worker y sus devoluciones; dos devoluciones de un mismo pago hacen
  fila en ella.
- El código nuevo que bloquee estas filas sigue el orden; las pruebas del orden deberían mantenerlo así.
