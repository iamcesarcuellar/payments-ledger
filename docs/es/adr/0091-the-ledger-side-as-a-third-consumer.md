# 91. El lado del libro mayor en la conciliación es un tercer consumidor del tópico de movimientos

[English](../../adr/0091-the-ledger-side-as-a-third-consumer.md) <!-- source: sha256 ea9433b6f17d94a0 -->

- Estado: aceptada; modificada por [ADR 114](0114-the-names-of-the-api.md) y [ADR 116](0116-the-health-of-the-system.md)
- Fecha: 27 de noviembre de 2026

## Contexto

La conciliación necesita cada línea de la cuenta de compensación del riel de cada organización, con la referencia del
riel de la operación de la que viene. Cada módulo lee y escribe solo su propio esquema; el libro mayor publica cada
línea como un evento `movement.recorded` (ADR 71), y los consumidores aplican cada evento una vez (ADR 76).

## Opciones consideradas

1. Leer las tablas de asientos y de líneas del libro mayor directamente desde el módulo reconciliation.
2. Un punto de entrada de lectura nuevo y público del libro mayor, que liste las líneas de una cuenta.
3. Un tercer consumidor del tópico de movimientos, con un grupo propio, que guarde una copia de las líneas de la
   cuenta.

## Decisión

Opción 3: el consumidor `reconciliation-movements` (grupo `ledger.reconciliation-movements`) en el worker, hecho con
las piezas de los otros dos: su bandeja de entrada, los offsets confirmados a mano, tres tópicos de reintentos y un
tópico de fallidos, su atraso medido y mostrado en el estado de los eventos, y las operaciones de reproceso y de
simulacro del worker (ADR 77, 83, 85). Lee el tópico desde su principio, así que también guarda lo que sembró la
migración de los eventos.

- **Lo que guarda**, una vez por línea (con el asiento y el número como clave), en `reconciliation.ledger_lines`: las
  líneas de la cuenta de compensación del riel de la organización, solo en COP, con el asiento, la línea, el lado, el
  monto, el instante, el tipo, el origen y el asiento reversado, y la referencia del riel del origen, que se le pide al
  punto de entrada de solo lectura `RailReferences` de payments: de un pago, el identificador de transacción del riel;
  de una devolución o de un reembolso (o de la reserva que creó una devolución o un reembolso), el identificador que la
  organización le dio ante el riel. Una línea sin un origen así no tiene ninguna. Aquí nunca se leen las tablas de
  payments.
- **Lo que no hace.** No empareja nada: lo hace la conciliación del worker (ADR 92), una vez que la copia está completa
  hasta el instante en que empareja.
- **Completa hasta un instante.** El libro mayor da, por su punto de entrada público de lectura `LedgerTurnover`, los
  débitos y los créditos de la cuenta antes de un instante, en una sola sentencia; cuando las sumas de la copia antes de
  ese instante son las mismas, la copia tiene cada línea anterior a él, porque solo guarda líneas que el libro mayor
  confirmó.

## Consecuencias

- La conciliación depende del libro mayor solo a través de eventos y de dos puntos de entrada de solo lectura, y la
  demora del consumidor se distingue de una diferencia real.
- Lo que cuesta: una copia más de las líneas de la 1100, una fila de la bandeja de entrada por cada evento de
  movimiento, y una conciliación que espera al consumidor. La opción 1 rompería las fronteras de los módulos; la
  opción 2 haría que cada conciliación recorriera las líneas del libro mayor en busca de referencias que este no tiene.
