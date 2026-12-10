# 293. Los identificadores de un mismo milisegundo conservan el orden en que se hicieron

[English](../../adr/0293-identifiers-of-one-millisecond-keep-their-order.md) <!-- source: sha256 f4911a1b3bd4fefa -->

- Estado: aceptada; modifica [ADR 5](0005-identifiers.md)
- Fecha: 10 de diciembre de 2026

## Contexto

Cada identificador es un UUID versión 7 que hace la aplicación ([ADR 5](0005-identifiers.md)): sus primeros 48 bits son
el milisegundo en que se hizo, y los 74 bits que siguen eran aleatorios. Las listas que dicen ir de la más reciente a la
más antigua se ordenan por identificador, así que dos filas hechas en el mismo milisegundo salían en cualquier orden. Una
solicitud hace a menudo varias filas en un milisegundo: un inicio de sesión fallido y la espera que impuso, los pasos de
una operación, los eventos de un asiento. El registro de seguridad podía mostrar la espera antes de la falla que la
causó.

## Opciones consideradas

1. Ordenar las listas por una marca de tiempo y después por identificador: el mismo empate, una columna más allá.
2. Una secuencia de la base de datos al lado de cada identificador, para que las listas ordenen por ella.
3. El método aleatorio monótono del RFC 9562 (sección 6.2): dentro de un proceso, cada identificador de un milisegundo
   toma los bits del que se hizo antes que él en ese milisegundo, más un paso aleatorio.

## Decisión

La opción 3. El primer identificador de un milisegundo es aleatorio después de su marca de tiempo; cada uno posterior del
mismo milisegundo, en el mismo proceso, queda después de él, como la base de datos ordena los identificadores. El proceso
guarda los últimos bits de los 1.024 milisegundos más recientes que se le pidieron, para que una solicitud que toma su
instante una vez y hace varios identificadores con él conserve su orden, hagan lo que hagan otras solicitudes mientras
tanto. Cada identificador conserva exactamente el milisegundo que se le pide, del que dependen los rangos de tiempo que se
leen por identificador ([ADR 5](0005-identifiers.md)).

## Consecuencias

- Las filas que una solicitud hace en el mismo milisegundo se listan en el orden en que las hizo.
- Las filas del mismo milisegundo hechas por dos procesos, o por dos solicitudes a la vez, salen sin un orden fijo:
  ninguna pasó antes que la otra de una manera que el libro mayor pudiera saber.
- Un identificador sigue siendo impredecible: el paso es aleatorio, de hasta 24 bits.
