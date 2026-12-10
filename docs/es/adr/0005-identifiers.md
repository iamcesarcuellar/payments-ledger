# 5. Identificadores: UUID versión 7, asignados por la aplicación

[English](../../adr/0005-identifiers.md) <!-- source: sha256 7e42e172a03c6f0f -->

- Estado: aceptada; modificada por [ADR 103](0103-the-actor-of-what-a-token-does.md) y [ADR 293](0293-identifiers-of-one-millisecond-keep-their-order.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Cada recurso necesita un identificador que se pueda exponer en la API sin riesgo, que no revele cuántos hay, que se
pueda crear antes de escribir su fila (para la idempotencia y los eventos) y que mantenga compactos los índices
B-tree aun con muchas inserciones.

## Opciones consideradas

1. Secuencias de la base de datos (`bigint`).
2. UUID aleatorios (versión 4).
3. UUID ordenados por tiempo (versión 7, RFC 9562), generados en Java; `uuidv7()` de PostgreSQL 18 como valor por
   defecto de la columna para las inserciones a mano.

## Decisión

La opción 3. `Ids.newId()` arma un UUID de versión 7 con el milisegundo actual y 74 bits aleatorios. La API
muestra los identificadores en su forma canónica en minúsculas, sin prefijos.

## Consecuencias

- Las inserciones caen en el borde derecho del índice, como con una secuencia, sin coordinación.
- Los identificadores no filtran volúmenes y se pueden generar en cualquier parte, incluso antes de una
  transacción.
- El momento de creación se puede leer en un identificador; nada secreto puede depender de él.
- 16 bytes por clave en lugar de 8.
