# 267. Un servicio que se detiene termina lo que empezó con sus eventos

[English](../../adr/0267-a-stopping-service-ends-what-it-began.md) <!-- source: sha256 89f0e01945695c3b -->

- Estado: aceptada; modifica [ADR 74](0074-the-relay-keeps-the-order-of-each-key.md) y
  [ADR 76](0076-consumers-with-an-inbox-and-manual-commits.md)
- Fecha: 7 de diciembre de 2026

## Contexto

Cada cambio de versión detiene una instancia de la API y una del worker, con una detención ordenada,
y el ensayo de los cambios contó eventos entregados dos veces alrededor de cada cambio. Nada se aplicó dos veces: la
bandeja de entrada los encontró ya aplicados (ADR 76). Pero una detención ordenada no debería repetir nada, y dos
lugares lo hacían:

- **El publicador** se interrumpía en cuanto llegaba la detención. Una ronda que esperaba a que Kafka
  confirmara lo que había enviado abandonaba de inmediato, así que eventos que Kafka ya había escrito quedaban sin
  publicar, y otro publicador los enviaba otra vez.
- **Un consumidor** se despertaba en cuanto llegaba la detención. El despertar también hacía fallar
  la confirmación de su offset cuando llegaba después de que los eventos se habían aplicado, así que la instancia
  siguiente leía otra vez hasta una lectura de ellos, 200 como mucho.

## Opciones consideradas

1. Dejarlo así: al menos una vez es lo que promete Kafka, y la bandeja de entrada lo absorbe.
2. Darle a cada uno un momento para terminar lo que empezó, y solo entonces abandonar.

## Decisión

La opción 2. Un publicador al que se le dice que se detenga no empieza ninguna ronda nueva, y su ronda
en curso tiene tanto tiempo como el que una ronda puede esperar a Kafka (20 s) antes de que se interrumpa.
Un consumidor al que se despierta mientras confirma vuelve a confirmar una sola vez, durante cinco segundos como
mucho, y luego se detiene.

## Consecuencias

- Una detención ordenada ya no repite eventos por estas dos causas. Una con Kafka fuera, o un proceso
  al que se mata de golpe, todavía puede hacerlo, y la bandeja de entrada todavía lo absorbe.
- La parte del publicador en una detención ordenada de la API tarda lo que tarde Kafka en confirmar
  lo que se envió: milisegundos cuando está bien, y unos 25 s como mucho cuando no responde; las solicitudes en
  curso terminan después de ella.
  Un contenedor del producto tiene 40 s para detenerse en compose y 50 en el clúster.
