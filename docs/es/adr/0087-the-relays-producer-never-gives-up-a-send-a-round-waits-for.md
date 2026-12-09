# 87. El productor del publicador nunca abandona un envío mientras una ronda lo espera

[English](../../adr/0087-the-relays-producer-never-gives-up-a-send-a-round-waits-for.md) <!-- source: sha256 a8e89c938866df77 -->

- Estado: aceptada; modifica [ADR 74](0074-the-relay-keeps-the-order-of-each-key.md); modificada por [ADR 137](0137-a-lane-stops-at-an-event-refused-for-good.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Una ronda del publicador (ADR 74) envía los eventos más antiguos de un carril, espera las confirmaciones de Kafka y
marca como publicado el prefijo confirmado; el resto se envía otra vez, en orden, en una ronda posterior. El productor
abandonaba un envío a los 15 s (su tiempo límite de entrega), mientras la ronda esperaba las confirmaciones 20 s. En
ese intervalo, un productor idempotente puede abandonar una tanda de una partición y luego recibir la confirmación de
una tanda posterior de la misma partición: la ronda no marca nada después del primer evento sin confirmar, lo envía
otra vez más tarde, y un consumidor ve un evento de una clave por primera vez después de un evento posterior de la
misma clave, algo que, según el ADR 74, no pasa.

## Opciones consideradas

1. Dejar los tiempos límite como parámetros y documentar que el tiempo límite de entrega debe superar la espera de la
   ronda.
2. Derivar el tiempo límite de entrega del productor de la espera de la ronda y de lo que puede tardar el cierre del
   productor, para que la relación se cumpla sin importar qué parámetro cambie alguien, y comprobar al arrancar los
   parámetros de los que se deriva.
3. Esperar a que cada envío quede confirmado o a que el productor lo abandone, tarde lo que tarde.

## Decisión

Opción 2. Mientras una ronda espera confirmaciones, el productor no abandona ningún envío.

- **La regla.** El tiempo límite de entrega del productor no es un parámetro: es `confirm-limit + close-limit + 1 s`
  (23 s con los valores por defecto de 20 s y 2 s). Una ronda cuenta su espera desde su primer envío, el instante más
  temprano desde el que puede correr el tiempo límite de cualquiera de sus envíos; una ronda que deja de esperar sin
  tener todas las confirmaciones cierra su productor dentro de `close-limit`, antes de que algún envío pueda vencer, y
  la ronda siguiente, con un productor nuevo, envía otra vez desde el primer evento sin confirmar.
- **Al arrancar.** `confirm-limit` debe ser al menos el tiempo límite de solicitud del productor (5 s), y
  `close-limit`, positivo, o la API no arranca; el publicador escribe en el registro los dos tiempos y el tiempo límite
  de entrega que se deriva de ellos.
- **Lo que la regla no cubre.** Una tanda que Kafka rechaza de forma definitiva (un mensaje demasiado grande, un
  mensaje que Kafka no puede recibir) mientras recibe una tanda posterior de la misma partición: la ronda marca el
  prefijo anterior al evento rechazado, y los eventos posteriores de esa clave ya están en el tópico cuando el rechazado
  se envía otra vez. Para esa clave no hay garantía de orden: sus primeras apariciones pueden salir en desorden.

## Consecuencias

- Con Kafka lento o caído, la primera aparición de los eventos de cada clave en su tópico sigue el orden en que se
  escribieron.
- Lo que cuesta: una ronda cuyo Kafka va lento ocupa su carril hasta la espera más el cierre, antes de que sus eventos
  vuelvan a salir con un productor nuevo; las copias de eventos que estaban en vuelo cuando el productor se cerró
  todavía pueden llegar al tópico, después de los eventos anteriores a ellas, y las bandejas de entrada las absorben
  (ADR 76). La opción 1 deja el orden en manos de quien edite un parámetro; la opción 3 ocuparía un carril mientras el
  productor siga reintentando.
