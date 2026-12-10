# 131. El publicador recibe su productor; no lo construye él

[English](../../adr/0131-the-relays-producer-as-a-seam.md) <!-- source: sha256 1ced0f345e167dbd -->

- Estado: aceptada
- Fecha: 28 de noviembre de 2026

## Contexto

El publicador de la bandeja de salida (ADR 74) construía su productor de Kafka y creaba él mismo sus tópicos. Sus reglas
(los carriles, marcar el prefijo que Kafka confirmó, detener una ronda en el primer rechazo) solo se podían probar
entonces contra un bróker real, y no se podía provocar a voluntad un rechazo ni una confirmación que llegara tarde.

## Opciones consideradas

1. Probar el publicador solo contra un bróker real.
2. Darle al publicador un proveedor de productores y una acción que asegura que los tópicos existan.

## Decisión

Opción 2. El publicador recibe un `Supplier<Producer<byte[], byte[]>>` y un `Consumer<List<Topic>>`; la configuración
de la API le pasa los reales, construidos a partir de sus parámetros, así que el servicio se comporta como antes. Las
pruebas le pasan un productor que rechaza algunos envíos de inmediato y confirma otros tarde, y comprueban el orden y el
marcado del publicador con varios publicadores a la vez.

## Consecuencias

- Las reglas del publicador se prueban sin un bróker, con fallas que elige la prueba.
- El comportamiento propio del productor real (la idempotencia, el acuse de recibo de todas las réplicas) se sigue
  probando contra un bróker.
