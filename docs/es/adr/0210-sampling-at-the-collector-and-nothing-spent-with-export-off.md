# 210. El muestreo en el colector, y nada gastado con la exportación apagada

[English](../../adr/0210-sampling-at-the-collector-and-nothing-spent-with-export-off.md) <!-- source: sha256 d62a545db2231272 -->

- Estado: aceptada; modifica [ADR 9](0009-telemetry.md)
- Fecha: 4 de diciembre de 2026

## Contexto

Cada span se muestreaba en los servicios, y se guardaban todos (ADR 9). La mayor parte de lo que envía un servicio en
reposo es ruido: cada sondeo del publicador de la bandeja de salida y cada medición de la salud del sistema corrían
sentencias fuera de cualquier operación, y cada una de esas sentencias abría una traza de un solo span. Bajo carga,
guardar cada traza le cuesta al contenedor de observabilidad memoria y disco para trazas que nadie abre, mientras que
las que importan (un error, una operación lenta, un pago) son siempre las mismas pocas.

Con la observabilidad apagada, que es como corre el producto por defecto, los servicios seguían armando un registry en
memoria que grababa cada medición, y seguían grabando cada span para un exportador que no existía.

## Opciones consideradas

1. Guardar cada traza.
2. Muestrear en los servicios una parte fija de las trazas, al comienzo de cada una.
3. Grabar cada span en los servicios mientras algo los recoge, y decidir en el colector, una vez que una traza está
   completa, qué guardar: cada error, cada traza lenta, cada operación que mueve dinero y una parte del resto.

## Decisión

La opción 3.

- **En los servicios**, mientras la exportación está encendida, cada span se graba y se envía
  (`Sampler.parentBased(alwaysOn)`). Una sentencia a la base de datos se observa solo dentro de una traza
  (`statementsInsideATrace`): los sondeos del publicador y las mediciones de la salud no abren una traza propia, y
  `jdbc.query` mide el tiempo solo de las sentencias de solicitudes, trabajos de fondo y consumidores. Las sondas de
  salud no se trazan, y ningún span lleva una dirección (ADR 215).
- **En el colector** (`deploy/observability/otelcol.yaml`), el muestreo de cola espera 10 segundos los spans de una
  traza y la guarda completa cuando algún span terminó en un error, cuando la traza tardó 500 ms o más, o cuando
  contiene una solicitud por POST a una de las operaciones que mueven dinero (las rutas que nombra `MoneyOperations`,
  que `ObservabilityAsCodeTest` mantiene iguales en el código, en las reglas de los objetivos y en esta política); del
  resto, una de cada diez. Sus cachés recuerdan 100.000 decisiones en cada sentido, así que un span que llega después
  de la decisión (el publicador que publica tarde, un reintento, un consumidor atrasado) corre la misma suerte que su
  traza.
- Los registros y las métricas no se muestrean. Una línea del registro lleva los identificadores de la traza y del span
  de su momento; un bucket de las mediciones del camino del dinero lleva un exemplar, la traza de una de sus
  solicitudes, que siempre se guarda: desde un panel del tablero del camino del dinero, un punto lleva a su traza, y
  desde una traza, Loki encuentra sus registros por `trace_id`.
- **Con la exportación apagada**, nada se graba para un exportador: el muestreador no graba ningún span, no existe
  ningún exportador de spans, métricas ni registros, el registry en memoria está apagado
  (`management.simple.metrics.export.enabled: false`, así que ningún instrumento hace nada), el appender que les
  entregaría los registros a OpenTelemetry está desconectado, y los medidores de la salud no se miden. El contexto
  de la traza se sigue creando y llevando por HTTP, la bandeja de salida y los encabezados de Kafka, para que los
  registros conserven sus identificadores y una traza se pueda seguir en ellos. `TelemetryOffTest` comprueba cada una
  de estas cosas en la aplicación de pruebas, que corre con la exportación apagada.

La opción 1 gasta en ruido. La opción 2 descarta errores y trazas lentas con la misma frecuencia que cualquier otra
cosa, y no puede saber al comienzo de una traza si va a fallar.

## Consecuencias

- Una traza que se guarda está completa; una que se descarta se descarta completa. Más allá de lo que alcanza a recibir
  el contenedor de observabilidad, eso ya no se cumple: el limitador de memoria del colector rechaza lo que envían los
  servicios, y Tempo rechaza los spans que pasan sus propios límites (ADR 216), así que bajo una carga así una traza
  puede guardarse en parte. Cada operación que mueve dinero se guarda, así que una carga de ellas es una carga de
  trazas, que esos límites recortan; se fijaron con el caos de la pila de pruebas, no contra una carga medida.
- El colector guarda hasta 20.000 trazas en memoria mientras espera: su limitador de memoria y el límite del contenedor
  lo acotan (ADR 216).
- El panel nunca lee una métrica: su salud se calcula a partir de la base de datos (ADR 218), y funciona igual con la
  observabilidad apagada.
