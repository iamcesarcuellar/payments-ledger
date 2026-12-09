# 69. El riel simulado liquida varias devoluciones de una transferencia hasta lo que liquidó

[English](../../adr/0069-partial-returns-in-the-simulated-rail.md) <!-- source: sha256 90f3ff13ef6a59c3 -->

- Estado: aceptada; modifica [ADR 43](0043-simulator-state.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Los reembolsos vuelven al pagador como devoluciones de una parte de una transferencia (ADR 65), y un pago se puede
reembolsar varias veces. El riel simulado permitía una sola devolución liquidada por transferencia (ADR 43) y
rechazaba una segunda como duplicada (AM05).

## Opciones consideradas

1. Un mensaje propio para las devoluciones parciales.
2. El mismo mensaje de devolución (pacs.004) para cualquier monto, varios por transferencia, mientras lo que suman no
   pase de lo que liquidó la transferencia.

## Decisión

La opción 2 (la V002 del simulador). Una transferencia se devuelve por partes con varias devoluciones; una que llevaría
su suma más allá de lo que liquidó la transferencia se rechaza con AM02 (NotAllowedAmount). La posición se mueve con
cada devolución liquidada. Un trigger bloquea la fila de la transferencia y suma sus devoluciones liquidadas cada vez que
se escribe una devolución, así que dos devoluciones a la vez se comprueban una después de la otra. El mismo mensaje,
otra vez, sigue recibiendo la misma decisión, y su identificador con otro contenido sigue siendo AM05. La devolución
entera de antes es una devolución del monto completo, y funciona como antes.

## Consecuencias

- Los reembolsos y las devoluciones enteras comparten un mensaje y una regla en el riel: nunca más de lo que se liquidó.
- El libro mayor mantiene, además, su propia regla: un pago o se reembolsa por partes o se devuelve entero.
