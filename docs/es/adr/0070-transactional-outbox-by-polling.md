# 70. Cada hecho sale por una bandeja de salida transaccional, publicada por sondeo

[English](../../adr/0070-transactional-outbox-by-polling.md) <!-- source: sha256 eb2b011fad19b97d -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

Cada hecho del libro mayor (cada línea de un asiento, cada cambio de una reserva, cada paso de un pago, una devolución,
un reembolso o una dispersión) debe salir como un evento hacia Apache Kafka. Ningún hecho puede confirmarse sin su
evento, y ningún evento puede existir sin su hecho; una transacción que falla no debe dejar nada. Ninguna transacción
que mueva dinero puede esperar a Kafka.

## Opciones consideradas

1. Publicar en Kafka desde la solicitud, después de la confirmación (o antes).
2. Lectura de cambios: leer el registro de escritura anticipada de PostgreSQL y convertir en eventos los cambios de las
   filas.
3. Una bandeja de salida transaccional: escribir el evento en una tabla, en la transacción de su hecho, y dejar que un
   publicador publique la tabla por sondeo, `FOR UPDATE SKIP LOCKED`.

## Decisión

La opción 3. Una pieza del módulo común, `Outbox`, escribe cada evento en la transacción de quien la llama, que debe
existir y ser de escritura; es la única forma en que un módulo publica algo, y ningún módulo le habla a Kafka: solo el
publicador lo hace. El evento se guarda entero (sobre y cuerpo, ADR 71) tal como se publica, con su posición (el orden
en que se escribió), su carril (ADR 74), su contexto de traza y una marca de publicado. En la tabla solo se insertan
filas, salvo por esa marca, que se pone una sola vez; la purga borra lo que se publicó hace más de una semana
(`ledger.events.outbox.retention`). Una migración puede escribir eventos con `common.append_event`, la misma fila que
escribe el código.

## Consecuencias

- Un evento y su hecho se confirman o se deshacen juntos: una solicitud rechazada no deja ningún evento, y un hecho
  confirmado siempre tiene uno. La entrega es al menos una vez, nunca exactamente una vez: un publicador que muere entre
  publicar y marcar publica otra vez (ADR 74), y los consumidores absorben las copias (ADR 76).
- Lo que cuesta: cada hecho escribe una fila más (una por línea en los asientos), el publicador sondea la tabla cada
  200 ms cuando está desocupado, y los eventos llegan a Kafka un poco después de su confirmación, nunca antes. La
  lectura de cambios evitaría las filas de más, pero necesita un conector, slots de replicación y un decodificador por
  fuera del código, y publicaría cambios de filas en vez de hechos con su significado.
- La bandeja de salida crece mientras Kafka no está disponible (ADR 75) y se achica con la purga.
