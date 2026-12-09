# 48. Lo que no hace ninguna persona lo registra el actor del sistema

[English](../../adr/0048-system-actor.md) <!-- source: sha256 729867397d430b79 -->

- Estado: aceptada; modificada por [ADR 103](0103-the-actor-of-what-a-token-does.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Los asientos y las reservas siempre nombran a quien los registró, los creó o los resolvió, y la base de datos lo exige
(`recorded_by`, `resolved_by`). El asiento de un pago entrante se registra porque el riel liquidó; la reserva de una
devolución se captura o se libera porque el riel respondió; el worker hace lo mismo con las respuestas que llegaron
tarde. Ningún miembro hizo nada de eso.

## Opciones consideradas

1. El miembro que tocó la operación por última vez.
2. Una fila de usuario para el sistema en identity.
3. Un identificador fijo que ningún usuario tiene nunca: el UUID nulo, `Actors.SYSTEM`.

## Decisión

La opción 3. Los asientos de los pagos entrantes y de las devoluciones de pagos, y la captura o la liberación de la
reserva de una devolución, se registran a nombre de `00000000-0000-0000-0000-000000000000`. El miembro que pidió una
devolución queda guardado como su `requestedBy` y como el `createdBy` de la reserva. El panel muestra el actor del
sistema como «El sistema (automático)»; qué operación fue lo dice el origen de lo registrado.

## Consecuencias

- Todo lo registrado conserva quién lo registró, y a las personas nunca se les atribuye lo que decidió el riel.
- Nada en la base de datos ata a quienes registran con los usuarios, así que el identificador no necesita una fila en
  ninguna parte.
