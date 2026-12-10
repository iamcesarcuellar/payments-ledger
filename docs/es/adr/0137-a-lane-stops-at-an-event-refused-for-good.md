# 137. Un carril de la bandeja de salida se detiene en un evento que Kafka rechaza de forma definitiva

[English](../../adr/0137-a-lane-stops-at-an-event-refused-for-good.md) <!-- source: sha256 2ca60818be1f0914 -->

- Estado: aceptada; modifica [ADR 74](0074-the-relay-keeps-the-order-of-each-key.md) y [ADR 87](0087-the-relays-producer-never-gives-up-a-send-a-round-waits-for.md)
- Fecha: 28 de noviembre de 2026

## Contexto

El publicador marca como publicado solo el prefijo de un carril que Kafka confirmó (ADR 74), y una ronda se detiene en
el primer evento que el productor rechaza de inmediato (ADR 87). Un evento que Kafka rechaza de forma definitiva (un
mensaje demasiado grande, o uno que no es un mensaje válido) se enviaba otra vez en cada ronda, y con él todo lo que
venía después en su carril: el carril no volvía a avanzar, y los eventos posteriores al rechazado llegaban al tópico una
y otra vez, antes que él.

## Opciones consideradas

1. Seguir enviando el carril en cada ronda.
2. Saltarse el evento rechazado y seguir con el carril.
3. Detener el carril en el evento rechazado, decirlo y esperar a que alguien corrija la causa.

## Decisión

Opción 3. Cuando el primer evento de una ronda que falló fue rechazado de forma definitiva (`RecordTooLargeException`,
`RecordBatchTooLargeException`, `InvalidRecordException`, `SerializationException`), el publicador detiene su carril en
la transacción de la ronda: `common.outbox_lanes` guarda cuándo, qué evento y por qué (V038). Ningún publicador toma un
carril detenido; los demás carriles siguen. El publicador registra la detención una vez, como un error, y el medidor
`ledger.events.outbox.lanes.stopped` cuenta los carriles detenidos; el evento pendiente más antiguo de la bandeja de
salida sigue envejeciendo, y la salud del sistema lo muestra. Una vez corregida la causa, quien opera el producto
levanta la detención (las tres columnas otra vez en NULL) y el carril sigue desde el evento rechazado, en orden. Los
errores que pueden ser pasajeros (los que admiten reintento, los de tiempo límite) y los errores de todo un tópico o de
toda una conexión (la autorización, un tópico desconocido) no detienen un carril: también frenan cada evento
posterior, así que el orden del carril no está en juego.

La opción 2 perdería un hecho para cada consumidor, y las proyecciones ya no coincidirían con el libro mayor.

## Consecuencias

- Un evento rechazado cuesta un carril, una alerta y una acción de quien opera el producto, nunca un hecho ni un flujo
  sin fin de copias.
- Lo que no se muestra sin un bróker: con el productor real de Kafka, si un evento posterior de la misma clave, enviado
  en la misma ronda antes de que volviera el rechazo, llega al tópico antes que el rechazado. Las pruebas muestran solo
  el lado del publicador; el productor y el bróker reales se prueban en contenedores reales.
