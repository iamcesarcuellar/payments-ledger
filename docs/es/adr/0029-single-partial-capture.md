# 29. Una reserva se captura una vez, toda o una parte, con un asiento que la nombra

[English](../../adr/0029-single-partial-capture.md) <!-- source: sha256 00fe1b88c93c3916 -->

- Estado: aceptada; modificada por [ADR 30](0030-hold-expiry.md), [ADR 33](0033-capture-by-the-side-that-lowers.md) y [ADR 57](0057-operations-resolve-their-own-holds-and-entries.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Una reserva termina moviendo dinero o sin moverlo. El monto final suele ser menor que lo reservado: un precio que
resultó más bajo, un pedido que se despachó incompleto. Las redes de tarjetas también permiten varias capturas
parciales de una autorización. Sea cual sea la captura, el asiento que registra y la reserva deben coincidir, el
resto de la reserva no debe quedar inmovilizado, y una captura y una liberación que llegan juntas deben dejar un solo
resultado.

## Opciones consideradas

1. Varias capturas parciales hasta que la reserva se agota o vence.
2. Una captura, de toda la reserva o de menos, con el resto liberado en el mismo instante.
3. Solo el monto reservado exacto; cualquier cambio es una liberación y una reserva nueva.

## Decisión

Opción 2.

- **La captura.** Un asiento de un tipo nuevo, `hold_capture`, cuyo origen es la reserva (`hold`, su identificador):
  debita la cuenta de la reserva por el monto capturado y acredita de 1 a 99 destinos, cuentas auxiliares en la
  moneda de la reserva distintas de esa cuenta, cada una nombrada una vez, cuyos montos suman la captura. Sin monto,
  la captura toma toda la reserva; más que la reserva es `capture-exceeds-hold`, y unos destinos que no cuadran son
  `capture-destinations-mismatch`. El asiento cumple cada regla de un asiento; sin descripción, toma la de la
  reserva.
- **De una sola vez.** El débito de la cuenta de la reserva y la liberación de toda la reserva son una sola
  actualización de su saldo, así que lo que no se capturó vuelve a estar disponible en el instante de la captura,
  y el saldo disponible nunca baja entretanto.
- **Se nombran mutuamente, y la base de datos lo comprueba.** La reserva guarda el identificador del asiento; el
  origen del asiento es la reserva. Cuando una reserva pasa a capturada, un trigger comprueba que su asiento sea un
  `hold_capture` de esta reserva, de su organización, registrado en el instante de la captura, y cuyas líneas saquen
  exactamente el monto capturado de la cuenta de la reserva. Cuando el asiento se confirma, la comprobación diferida
  de cada asiento también exige la reserva que lo nombra. `Ledger.record` rechaza los asientos de este tipo: solo
  vienen de `Holds.capture`.
- **Una vez.** Una reserva capturada, liberada o vencida no se captura otra vez (409 `hold-not-active`, con
  `holdStatus`). Capturar exige una `Idempotency-Key`. Liberar es idempotente de por sí y no lleva ninguna: liberar
  una reserva liberada responde con ella tal como está; una capturada o vencida es 409 `hold-not-active`.
- **Juntas.** Una captura y una liberación de la misma reserva que llegan a la vez toman primero, las dos, la fila
  de la reserva (ADR 31): la primera la resuelve, las demás la encuentran resuelta.

## Consecuencias

- Una reserva tiene un resultado y como mucho un asiento; los saldos y el libro diario siempre coinciden en eso.
- Las capturas incrementales no son posibles; un módulo que las necesite requiere una decisión nueva.
- El asiento de la captura se reversa como cualquier otro asiento (un reembolso); la reserva sigue capturada.
- Los asientos de tipo `hold_capture` se pueden listar y filtrar como los demás.
