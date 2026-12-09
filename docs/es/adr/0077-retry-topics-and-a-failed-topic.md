# 77. Tópicos de reintentos con esperas que crecen, un tópico de fallidos con el motivo, y una operación para reprocesar

[English](../../adr/0077-retry-topics-and-a-failed-topic.md) <!-- source: sha256 aa6a3babee23dedf -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

Un efecto puede fallar por un tiempo (una base de datos que no responde) o de forma definitiva (un evento que este
código no puede leer). Un consumidor que reintentara en el mismo lugar detendría su partición; uno que se saltara el
evento lo perdería.

## Opciones consideradas

1. Reintentar en el mismo lugar con una pausa, lo que bloquea la partición.
2. Tópicos de reintentos con esperas que crecen, y luego un tópico de fallidos, cada consumidor con los suyos.

## Decisión

La opción 2. Cada consumidor tiene tres tópicos de reintentos, `ledger.<consumer>.retry.1`, `.2` y `.3`, con esperas de
5 s, 20 s y 1 min (`ledger.events.consumers.retry-delays`), y un tópico de fallidos, `ledger.<consumer>.failed`. Un
evento que no se puede aplicar pasa a la etapa siguiente con encabezados que dicen cuándo le toca, por qué falló y de
dónde vino; su consumidor lee también sus tópicos de reintentos, y pausa una partición de reintentos hasta que le toca
el turno al primer mensaje. Después del tercer reintento, va al tópico de fallidos, que se guarda para siempre. La
operación para reprocesar (`make reprocess-failed CONSUMER=...`, ADR 83) lee el tópico de fallidos desde donde se
detuvo el grupo `ledger.<consumer>.reprocess` hasta donde termina ahora, aplica cada mensaje una vez a través de la
bandeja de entrada, y envía de vuelta al tópico de fallidos lo que falla otra vez, con su nuevo motivo.

## Consecuencias

- Un evento que falla nunca detiene su partición, y nunca se pierde.
- Lo que cuesta: un evento que falla sale del orden de su clave (un reintento se aplica después de eventos que lo
  siguieron), algo que los consumidores toleran (ADR 76); una partición de reintentos por etapa, así que un primer
  mensaje lento demora el resto de esa etapa; y un tópico de fallidos que alguien debe vigilar (el medidor
  `ledger.events.consumer.failed`).
