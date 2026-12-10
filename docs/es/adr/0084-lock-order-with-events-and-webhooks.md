# 84. Un solo orden de los bloqueos con la bandeja de salida, la bandeja de entrada y los webhooks

[English](../../adr/0084-lock-order-with-events-and-webhooks.md) <!-- source: sha256 5eea1a850c41549e -->

- Estado: aceptada; modifica [ADR 66](0066-lock-order-with-payouts-and-refunds.md); modificada por [ADR 99](0099-lock-order-with-reconciliation.md) y [ADR 292](0292-the-relay-no-longer-counts-copies.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Cada transacción que registra un hecho ahora escribe en la bandeja de salida; el publicador ocupa un carril mientras
publica; los consumidores escriben en la bandeja de entrada con su efecto; los webhooks bloquean destinos y entregas
desde la API, el consumidor y el remitente.

## Opciones consideradas

1. Tomar los bloqueos nuevos donde cada camino los necesite, y reintentar los interbloqueos.
2. El orden del ADR 66, con las filas nuevas ubicadas de modo que ningún camino del dinero las espere nunca.

## Decisión

Opción 2, en READ COMMITTED.

- **Las filas de la bandeja de salida son filas nuevas** (el último lugar del ADR 66): un evento se inserta después de
  los bloqueos de su hecho, y nada en un camino del dinero bloquea una fila de la bandeja de salida ni un carril. El
  publicador bloquea un carril (`FOR UPDATE SKIP LOCKED`) y luego los eventos pendientes de ese carril; su nota de lo
  que envió (`common.outbox_sent`) se escribe en una transacción propia; la purga borra los eventos publicados con
  `SKIP LOCKED`. Ninguna tabla apunta a los carriles, así que escribir un evento nunca espera a un publicador.
- **Las filas de la bandeja de entrada** se escriben primero en la transacción de un consumidor, antes de su efecto;
  dos copias de un evento se encuentran en la clave de la bandeja de entrada, y la segunda espera a la primera.
- **Webhooks.** La fila de un destino se bloquea `FOR NO KEY UPDATE`, y luego sus entregas `FOR UPDATE`: al pausar,
  reanudar, desactivar, rotar, reenviar y anotar un intento. El consumidor solo inserta entregas (con un bloqueo
  key-share sobre el destino, que ese bloqueo nunca detiene); el remitente toma con `FOR UPDATE SKIP LOCKED` las
  entregas que ya deben enviarse y lee sus destinos sin bloqueo. Ningún camino de los webhooks toma un bloqueo del
  camino del dinero.

## Consecuencias

- Ningún interbloqueo entre los eventos, los consumidores, los webhooks y todo lo que ordena el ADR 66, por
  construcción.
- Ni Kafka, ni un publicador, ni un destino lentos hacen esperar nunca a una transacción de dinero.
- El código nuevo que bloquee estas filas sigue el orden.
