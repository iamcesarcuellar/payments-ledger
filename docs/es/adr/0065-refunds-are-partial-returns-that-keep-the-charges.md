# 65. Un reembolso, devolución parcial por el riel, conserva los cargos y nunca se mezcla con una devolución completa

[English](../../adr/0065-refunds-are-partial-returns-that-keep-the-charges.md) <!-- source: sha256 9bf8c69a05fc6650 -->

- Estado: aceptada; modifica [ADR 38](0038-returns-with-a-hold.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Una organización que recibió un pago puede decidir devolverle al pagador una parte o todo: mercancía devuelta, un
pedido cancelado, un pago de más. Es una decisión comercial de quien recibió el pago, a diferencia de una devolución,
que deshace el pago completo (ADR 38, 55). El dinero debe salir de la billetera que lo recibió, volver al pagador por el
riel, nunca superar el pago y dejar de acuerdo al libro mayor y al riel.

## Opciones consideradas

1. Un reembolso deshace los cargos en proporción a lo que devuelve.
2. Un reembolso devuelve el monto desde el saldo disponible de la billetera y deja los cargos como estaban.
3. Permitir reembolsos y devoluciones completas del mismo pago en cualquier combinación.

## Decisión

La opción 2, y los reembolsos y las devoluciones completas se excluyen entre sí.

- **Lo que es.** Un reembolso (`POST /api/v1/payments/{paymentId}/refunds`, `payments.refund`: propietario,
  administrador y operador) devuelve por el riel un monto de un pago completado, como una devolución de ese monto
  (pacs.004), con un motivo propio de este producto (`requested_by_payer`, `goods_returned`, `order_cancelled`,
  `overpayment`, `other`). Un pago puede tener varios.
- **De dónde sale el dinero.** Del saldo disponible de la billetera, apartado por una reserva que viene del reembolso
  (`payment_refund`); la reserva del plazo de liberación se deja como está, así que el dinero que ella mantiene aparte
  no cuenta, y sin saldo disponible suficiente el reembolso se rechaza por falta de fondos, sin enviar nada. Tres
  pasos, como los de una devolución: preparar (la fila del pago bloqueada, la reserva creada, el reembolso escrito
  como pendiente), enviar sin ninguna transacción abierta y resolver (si se liquida, la reserva se captura hacia
  la 1100; si se rechaza, se libera; sin respuesta, el reembolso queda pendiente hasta que el worker le pregunta al
  riel).
- **Los cargos se quedan.** La comisión, su IVA y las retenciones no se deshacen; el resumen de retenciones sigue
  contando el pago. Devolver lo que se cobró es lo que hace una devolución completa.
- **Nunca más que el pago.** Lo que suman los reembolsos pendientes y completados de un pago nunca supera su monto: un
  trigger de V014 bloquea la fila del pago y los suma en cada escritura, además de la comprobación bajo el mismo bloqueo
  en el servicio (409 `refund-exceeds-payment`).
- **Sin mezclas.** Un pago con un reembolso pendiente o completado no se devuelve completo (409 `payment-has-refunds`);
  un pago devuelto, o con una devolución pendiente, no se reembolsa, ni tampoco un pago sin aplicar, cuyo dinero espera
  en la 2600 una devolución (409 `payment-not-refundable`). Unos triggers de V014 hacen cumplir los dos lados.

## Consecuencias

- La billetera y la 1100 bajan en lo que se reembolsa; la 1100 sigue igual a la posición de la organización en el riel.
- Un comercio que reembolsa un pago completo conserva la comisión y las retenciones de la venta: es una decisión de este
  producto, no una regla tributaria, y una organización que quiera deshacerlo todo devuelve el pago en su lugar.
- La opción 1 reescribiría cargos escritos para siempre (ADR 50) en fracciones que, redondeadas, no vuelven a dar el
  original; la opción 3 permitiría devolver un pago dos veces.
