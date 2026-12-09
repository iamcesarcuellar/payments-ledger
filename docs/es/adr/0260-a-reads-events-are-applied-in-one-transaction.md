# 260. Los eventos de una lectura se aplican en una transacción

[English](../../adr/0260-a-reads-events-are-applied-in-one-transaction.md) <!-- source: sha256 4b2cd14ef2257109 -->

- Estado: aceptada; modifica [ADR 76](0076-consumers-with-an-inbox-and-manual-commits.md)
- Fecha: 7 de diciembre de 2026

## Contexto

Un consumidor marcaba cada evento en su bandeja de entrada y aplicaba su efecto en una transacción propia
(ADR 76), un evento tras otro, y cada transacción espera hasta que la base de datos la ha puesto en el disco.
Bajo la carga (ADR 257), los consumidores fueron lo primero que cedió: a 300 solicitudes por segundo
tuvieron hasta 684 eventos de atraso, y el objetivo de la acumulación de los eventos dejó de cumplirse.

## Opciones consideradas

1. Más hilos: cada grupo con uno por cada partición. Tantas transacciones como antes, y un orden que mantener
   por clave.
2. Un worker por cada grupo, o más workers: otra vez las mismas transacciones, y memoria para cada uno.
3. Una transacción para los eventos de una lectura de una partición, cuando ninguno de ellos la detiene.

## Decisión

La opción 3. Los eventos de una lectura de una partición de un tópico de hechos se marcan en la bandeja de
entrada con una sola sentencia, que responde con los que se aplican por primera vez; cada uno de esos tiene su
efecto, en el orden en que se leyó; y la transacción termina una sola vez para todos ellos. El offset se confirma
después de ella, como antes.

Cuando uno de ellos no se puede leer, se rechaza o falla, toda la transacción se deshace, y esos eventos
se aplican uno por uno, como antes: el que no se puede aplicar va solo a su tópico de reintentos (ADR 77), y los
demás tienen su efecto. Los tópicos de reintentos siempre se leen uno por uno.

## Consecuencias

- Cada evento sigue teniendo un efecto: la marca y el efecto están en la misma transacción, lleve lo que
  lleve además esa transacción. Lo que un worker al que se mata a mitad de camino no había confirmado se lee otra
  vez, y se aplica.
- Cada consumidor sigue siendo un hilo. Con más carga, el que escribe los movimientos vuelve a ser
  [lo que cede primero](../performance/README.md#lo-que-cedió-primero): más hilos, o una sola sentencia para los
  movimientos de toda una lectura, son lo que vendría después.
- Un evento lento ahora hace esperar a los que se leyeron con él hasta que termina; una lectura toma 200
  eventos como mucho.
- Un evento cuenta como aplicado cuando termina su transacción, con los demás de su lectura.
  Su propia traza termina cuando se escribe su efecto; la sentencia que los marca a todos en la bandeja de entrada
  no está en ninguna de sus trazas.
