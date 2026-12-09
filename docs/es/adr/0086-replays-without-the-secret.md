# 86. Una repetición idempotente deja por fuera un secreto que se muestra una sola vez

[English](../../adr/0086-replays-without-the-secret.md) <!-- source: sha256 7d0fc208dc2e703a -->

- Estado: aceptada; modifica [ADR 24](0024-idempotency-by-header-and-fingerprint.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Crear un destino del webhook y rotar su secreto responden con el secreto, que debe mostrarse una sola vez. Las dos son
escrituras que reciben una Idempotency-Key (ADR 24), cuyo almacén guarda la respuesta y la vuelve a dar, byte por
byte, a un reintento con la misma clave: el secreto quedaría guardado en el almacén y se mostraría otra vez.

## Opciones consideradas

1. Ninguna Idempotency-Key para esas dos escrituras.
2. Guardar la respuesta con el secreto, y mostrarlo otra vez en una repetición.
3. Guardar, y repetir, la respuesta sin el secreto.

## Decisión

Opción 3. La pieza común de idempotencia recibe, para estas escrituras, qué guardar de la primera respuesta: el
destino sin su secreto. La primera respuesta lleva el secreto; una repetición responde con el mismo destino sin él,
marcada con `Idempotent-Replayed`, y nada se ejecuta dos veces (ni un segundo destino ni una segunda rotación).

## Consecuencias

- Una creación o una rotación reintentada nunca duplica nada, y el secreto nunca se guarda fuera del destino.
- Lo que cuesta: un programa cliente que perdió la primera respuesta tiene un destino cuyo secreto nunca vio, y debe
  rotarlo.
