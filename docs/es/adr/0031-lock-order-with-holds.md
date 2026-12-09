# 31. Un solo orden de los bloqueos para los asientos, las reservas, el cierre y la reapertura

[English](../../adr/0031-lock-order-with-holds.md) <!-- source: sha256 94211b2b2ed5605e -->

- Estado: reemplazada por [ADR 44](0044-lock-order-with-payments.md); reemplaza [ADR 23](0023-lock-order.md)
- Fecha: 26 de noviembre de 2026

## Contexto

El ADR 23 ordenó los bloqueos de los asientos, del cierre, de la reapertura y de la incorporación de deltas. Las
reservas agregan filas propias y transacciones que tocan varios saldos: una captura libera una reserva y registra un
asiento a la vez, y una corrida de vencimientos puede resolver reservas de muchas cuentas. Si una captura moviera el
saldo de la cuenta de la reserva antes de tomar en su orden los demás saldos de su asiento, dos capturas cruzadas (una
de la billetera A a la B, otra de la B a la A) tendrían bloqueado cada una un saldo y esperarían el otro.

## Opciones consideradas

1. Bloquear a medida que avanza cada camino del código, y reintentar los interbloqueos.
2. Aislamiento serializable y reintentos ante las fallas de serialización.
3. El orden único del ADR 23, ampliado: la fila de una reserva antes que cualquier saldo, y cada saldo que necesita una
   transacción bloqueado en el orden de las cuentas antes de que cualquiera de ellos se mueva.

## Decisión

La opción 3, en READ COMMITTED.

1. **La clave de idempotencia** (ADR 24) se toma primero: una solicitud duplicada espera ahí y no toca nada más.
2. **Filas de las cuentas** (módulo accounts): una cuenta superior con `FOR SHARE` antes que su hija con `FOR UPDATE`,
   cuando se crea, se cierra o se reabre una cuenta o una billetera. Los asientos y las reservas nunca bloquean filas de
   las cuentas.
3. **Filas de las reservas**: una captura o una liberación toma la fila de su reserva con `FOR UPDATE` antes que
   cualquier saldo. El trabajo de vencimientos toma las reservas vencidas con `FOR UPDATE SKIP LOCKED`, así que nunca
   espera por la fila de una reserva.
4. **Filas de los saldos**, siempre en el orden del identificador de la cuenta, y todas las que necesita una transacción
   tomadas antes de que cualquiera de ellas se mueva:
   - un asiento toma con `FOR NO KEY UPDATE` los saldos que actualiza directamente (cuentas que no pueden quedar en
     negativo), y luego con `FOR KEY SHARE` los saldos de las cuentas que se pueden cerrar y que solo reciben deltas.
     Las cuentas de sistema nunca se bloquean: nunca se cierran.
   - crear una reserva toma con `FOR NO KEY UPDATE` el saldo de su cuenta, solo si la cuenta no puede quedar en
     negativo, y lee la cuenta después.
   - una captura toma cada saldo de su asiento, incluido el de la cuenta de la reserva, como lo hace un asiento; el
     débito a la cuenta de la reserva y la liberación de su reserva son entonces una sola sentencia.
   - una liberación toma el saldo de la cuenta de la reserva.
   - una tanda de vencimientos toma los saldos de todas las cuentas cuyas reservas vence.
   - cerrar una cuenta auxiliar o una billetera toma su fila de las cuentas con `FOR UPDATE`, luego su fila del saldo
     con `FOR UPDATE`, que espera a los asientos y las reservas que ya la tienen tomada (una reserva nueva toma la fila
     en modo compartido de clave, por su clave foránea) y frena a los nuevos, y solo entonces lee el saldo.
   - el trabajo de incorporación borra una tanda de deltas (`SKIP LOCKED`) y luego actualiza las filas de los saldos.
5. **Las filas nuevas**, al final: el asiento, sus líneas y sus deltas; la reserva, después de que su saldo se movió.
   Una segunda reversión del mismo asiento solo espera en el índice único de la primera.

Cada estado del que depende una operación se lee después de los bloqueos que toma. Nadie espera por la fila de una
reserva mientras tiene bloqueado un saldo, y todos toman los saldos en el mismo orden, así que no se puede formar ningún
ciclo: dos capturas cruzadas esperan turno en el primer saldo que comparten; una captura y una liberación de la misma
reserva esperan turno en la fila de la reserva, sin tener bloqueado nada más que sus claves; el trabajo de vencimientos
se salta las reservas que otros tienen bloqueadas y solo espera en los saldos, en orden.

## Consecuencias

- Ningún interbloqueo entre asientos, reservas (creadas, capturadas, liberadas, vencidas), cierres, reaperturas e
  incorporación de deltas, por construcción y no por reintento.
- Una captura mantiene bloqueada la fila de su reserva mientras espera los saldos; las demás operaciones sobre esa
  reserva esperan, y luego la encuentran resuelta.
- El orden hace parte del diseño: el código nuevo que bloquee filas del libro mayor lo sigue, y las pruebas del orden
  deberían mantenerlo así.
