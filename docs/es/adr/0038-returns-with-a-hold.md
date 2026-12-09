# 38. Una devolución aparta el dinero con una reserva hasta que el riel responde

[English](../../adr/0038-returns-with-a-hold.md) <!-- source: sha256 f34025076e452752 -->

- Estado: aceptada; modificada por [ADR 55](0055-a-return-undoes-the-charges.md), [ADR 57](0057-operations-resolve-their-own-holds-and-entries.md) y [ADR 65](0065-refunds-are-partial-returns-that-keep-the-charges.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Un pago completado o sin aplicar puede volver a su pagador, entero y una sola vez, con un motivo, por el riel
(pacs.004). El riel decide: puede liquidar la devolución, rechazarla, o su respuesta se puede perder. Mientras tanto, el
dinero no se debe gastar, la billetera no debe quedar en negativo, ningún peso puede salir dos veces y ninguna
transacción puede esperar al riel (ADR 35).

## Opciones consideradas

1. Debitar la billetera de inmediato y volver a acreditarla si el riel rechaza.
2. Enviar primero y mover el dinero solo cuando el riel responda.
3. Apartar el dinero en una reserva, enviar por fuera de cualquier transacción, y capturar o liberar la reserva con la
   respuesta.

## Decisión

La opción 3, en tres pasos.

1. **Preparar.** Se bloquea la fila del pago; el pago debe estar completado o sin aplicar, sin otra devolución
   pendiente o realizada (un índice único parcial). Para un pago completado, se crea en la billetera una reserva por el
   monto completo (ADR 28), con la devolución como origen (`payment_return`), que dura 30 días: más de lo que tarda en
   resolverse cualquier devolución. Si la billetera ya no tiene disponible el monto, la solicitud se rechaza con 422 y
   no se envía nada. La devolución se escribe pendiente. El dinero de un pago sin aplicar ya está en la 2600.
2. **Enviar.** El mensaje de la devolución va al riel sin ninguna transacción abierta.
3. **Resolver.** Liquidada: la reserva se captura entera hacia la cuenta de compensación del riel (1100), con un
   asiento de tipo `hold_capture`; para un pago sin aplicar, un asiento de tipo `payment_return` lleva el dinero de la
   2600 a la 1100. La devolución queda realizada y el pago, devuelto. Rechazada: la reserva se libera, la devolución
   queda rechazada y el pago se puede devolver otra vez. Sin respuesta: nada cambia; el worker le pregunta al riel
   después de 30 segundos y la resuelve o, si el riel nunca la recibió, vuelve a enviar exactamente el mismo mensaje.

La devolución nombra su reserva y su asiento con claves foráneas compuestas sobre su organización y su origen, así que
la base de datos comprueba que la reserva viene de esta devolución y que el asiento viene de su reserva (o de la
devolución misma). Un trigger deja que una devolución nazca pendiente y se resuelva una sola vez; una comprobación
diferida mantiene juntas una devolución realizada y su pago devuelto. Devolver requiere una clave Idempotency-Key y el
permiso `payments.return` (propietario y administrador).

## Consecuencias

- El dinero de una devolución pendiente no se puede gastar ni devolver dos veces; un rechazo lo regresa de inmediato.
- Una devolución cuya respuesta se pierde se resuelve sola, unos segundos después de que el worker pregunta.
- Si el riel guardara silencio por más de los 30 días de la reserva, la reserva vencería con la devolución todavía
  pendiente.
