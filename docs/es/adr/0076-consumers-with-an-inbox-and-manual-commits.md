# 76. Los consumidores aplican cada evento una vez: una bandeja de entrada en la transacción del efecto, y offsets confirmados a mano

[English](../../adr/0076-consumers-with-an-inbox-and-manual-commits.md) <!-- source: sha256 cc3ffeadeb33cde7 -->

- Estado: aceptada; modificada por [ADR 260](0260-a-reads-events-are-applied-in-one-transaction.md), [ADR 267](0267-a-stopping-service-ends-what-it-began.md) y [ADR 270](0270-a-consumer-that-dies-gives-up-its-partitions-after-15-seconds.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Kafka entrega al menos una vez: el publicador puede publicar un evento otra vez (ADR 74), un consumidor puede morir
después de su efecto y antes de su confirmación, y un rebalanceo puede reasignar una partición en mitad de una tanda.
Aun así, cada evento debe tener un solo efecto en cada consumidor, y un evento que llega tarde o que se repite no debe
dañar lo que un consumidor construyó.

## Opciones consideradas

1. Confirmar los offsets de forma automática y hacer que cada efecto sea idempotente por sí mismo.
2. Las transacciones de Kafka, con el efecto escrito también en Kafka.
3. Una bandeja de entrada por consumidor en la base de datos: el efecto y la marca del evento en una sola transacción, y
   el offset confirmado a mano después.

## Decisión

La opción 3. Cada consumidor es un grupo (`ledger.<consumer>`) con su bandeja de entrada en `common.inbox` (consumidor,
evento). El worker lee un mensaje, continúa la traza que trae el mensaje (ADR 70) y, en una sola transacción, marca el
evento y aplica su efecto; un evento ya marcado no tiene efecto. Los offsets se confirman a mano cuando se terminan
de procesar los mensajes de la partición que trajo un sondeo; un worker que muere antes de la confirmación los lee
otra vez, y la bandeja de entrada los absorbe. Lo que hace un consumidor es una función del conjunto de eventos que
recibió, no de su orden: la proyección de movimientos guarda cada movimiento con su asiento y su línea como clave, y
suma los saldos cuando se leen (ADR 79); los webhooks crean una entrega por evento y destino (ADR 81). Así, un
reintento que llega tarde no cambia nada de lo que vino después de él.

## Consecuencias

- Cada evento tiene un solo efecto en cada consumidor, repita Kafka lo que repita; la entrega sigue siendo al menos
  una vez.
- Lo que cuesta: una fila más por evento y consumidor; la bandeja de entrada de una proyección se olvida cuando se
  reconstruye (ADR 78), y todavía nada poda las demás; un hilo por grupo en cada worker.
