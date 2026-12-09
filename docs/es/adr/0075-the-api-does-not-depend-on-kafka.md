# 75. La API no depende de Kafka

[English](../../adr/0075-the-api-does-not-depend-on-kafka.md) <!-- source: sha256 69227e0e1e130091 -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

El dinero debe seguir moviéndose mientras Kafka no está disponible: un pago entrante debe acreditarse;
una dispersión, solicitarse; un asiento, registrarse. La API arranca con el resto de la pila, y Kafka puede
arrancar después o detenerse.

## Opciones consideradas

1. La preparación de la API incluye a Kafka, y la API solo arranca cuando Kafka responde.
2. La API escribe eventos solo en la bandeja de salida; el publicador corre en hilos propios, crea su productor y
   declara sus tópicos cuando puede, y la salud de la API deja a Kafka por fuera.

## Decisión

La opción 2. Nada en el camino de una solicitud toca a Kafka: las solicitudes escriben en la bandeja de salida dentro de
su transacción (ADR 70) y responden. El publicador arranca con la API, crea su productor y declara los tópicos en su
primera ronda (ADR 78), y cuando Kafka no está disponible lo anota una vez en el registro, espera cada vez más, hasta
30 s, y sigue intentando; los eventos esperan en la bandeja de salida, que los medidores `ledger.events.outbox.pending`
y `.oldest.age` muestran creciendo, y el publicador la vacía cuando Kafka vuelve. La preparación de la API incluye solo
su base de datos; compose la arranca sin esperar a Kafka. El worker, que consume, mantiene a Kafka en su preparación.

## Consecuencias

- Los pagos, las dispersiones y los asientos siguen mientras Kafka está caído, y sus eventos llegan a los consumidores
  cuando vuelve.
- Lo que cuesta: las proyecciones y los webhooks se atrasan mientras Kafka no está disponible (las respuestas de los
  movimientos dicen cuánto, ADR 79), y la bandeja de salida debe guardar todo lo que se escriba mientras tanto.
