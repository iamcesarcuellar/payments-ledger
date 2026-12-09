# 85. El atraso de los consumidores lo mide el worker, y la API lo lee de la base de datos

[English](../../adr/0085-consumer-lag-measured-by-the-worker.md) <!-- source: sha256 de2e4eae5a7130a8 -->

- Estado: aceptada; modificada por [ADR 114](0114-the-names-of-the-api.md) y [ADR 116](0116-the-health-of-the-system.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Qué tan atrás va cada consumidor debe verse como una métrica y a través de una operación de la API, y la API no debe
esperar a que Kafka responda (ADR 75).

## Opciones consideradas

1. La API le pregunta a la interfaz de administración de Kafka en cada solicitud.
2. El worker mide cada pocos segundos, exporta los medidores y guarda la medición en una tabla que la API lee.

## Decisión

Opción 2. Cada 10 s el worker lee, para cada consumidor, los offsets que confirmó su grupo y el final de cada partición
de sus tópicos de hechos, de sus tópicos de reintentos y de su tópico de fallidos (frente a lo que ha leído el grupo de
reproceso), y los guarda en `common.consumer_lag` y en los medidores `ledger.events.consumer.lag`, `.retrying` y
`.failed`. El `GET /api/v1/events/status` de la API lee esa tabla, dice cuándo se midió y lee lo que espera ahora en la
bandeja de salida. Estas cifras son del sistema, no de una organización: ni la acumulación de la bandeja de salida ni
los offsets de Kafka se guardan por organización.

## Consecuencias

- El estado responde sin Kafka; un worker que deja de medir deja un `measuredAt` viejo que lo muestra.
- Lo que cuesta: las cifras tienen hasta 10 s de antigüedad, y cada miembro de cada organización ve la acumulación del
  sistema.
