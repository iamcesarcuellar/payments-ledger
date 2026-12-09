# 106. Sellos por pertenencia, no por rangos

[English](../../adr/0106-seals-by-membership-not-by-ranges.md) <!-- source: sha256 ac0b87f37fc7aa68 -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

El libro mayor se sella por conjuntos de asientos, para poder mostrar después que un asiento sellado no cambió. Los
asientos se numeran según el instante en que tienen sus bloqueos (ADR 21) y se confirman un momento después, en
cualquier orden: un asiento con un identificador más antiguo puede confirmarse después de uno con un identificador más
nuevo. Un conjunto definido por un rango de identificadores dejaría por fuera un asiento que se confirma después
de que se selló su rango.

## Opciones consideradas

1. Sellar rangos de identificadores hasta un instante de hace unos segundos.
2. Sellar lo que cada transacción ve y que todavía no está en ningún sello, sean cuales sean los identificadores.

## Decisión

La opción 2. Un sello es una transacción corta de la organización: inserta la cabeza de la cadena de la organización
si falta y la bloquea (`FOR UPDATE`, que solo toman los procesos de sellado), luego toma los asientos de la
organización que no están en ningún sello y que ve su sentencia, el identificador más antiguo primero, como mucho
`ledger.seals.max-entries` (1.000; la base de datos limita un sello a 5.000). Un asiento que se confirma después
lo toma el sello siguiente. Una fila por asiento en `ledger.sealed_entries`, cuya clave es el asiento, lo pone en un
sello y solo en uno; una comprobación diferida hace que el sello contenga exactamente los asientos que lista, con sus
líneas, y unos totales que son lo que mueven esas líneas. Los números de los sellos son consecutivos dentro de la
organización: cada sello nombra, mediante una clave foránea, el sello anterior y la huella de ese sello.
Dos procesos de sellado de una misma organización se turnan la cabeza, así que nunca le dan el mismo número a dos
sellos ni ponen un asiento dos veces.

El trabajo del worker (`ledger.seals.sealing.interval`, 10 segundos) sella cada organización que tiene asientos
esperando, como el actor del sistema; los propietarios y los administradores sellan de inmediato a través de la API.
Sin asientos nuevos no se hace ningún sello. El sellado lee asientos y líneas sin bloquearlos y no toma ningún bloqueo
del camino del dinero (ADR 111).

## Consecuencias

- Ningún asiento queda excluido por confirmarse fuera de orden, y ninguno se sella dos veces; lo segundo lo garantiza
  la base de datos.
- Lo que está a la espera de un sello, y desde cuándo, se mide y se muestra (`ledger.seals.entries.waiting` y la edad
  del más antiguo, y `GET /api/v1/seals/status`).
- Lo que cuesta: encontrar lo que espera es un anti-join de los asientos de la organización con los sellados, que se
  hace en cada corrida; un asiento se sella unos segundos después de confirmarse, nunca en su propia transacción.
