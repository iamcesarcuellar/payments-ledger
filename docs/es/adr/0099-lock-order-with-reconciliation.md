# 99. Un solo orden de los bloqueos con la conciliación

[English](../../adr/0099-lock-order-with-reconciliation.md) <!-- source: sha256 04e5f0d2f3d9b509 -->

- Estado: aceptada; modifica [ADR 84](0084-lock-order-with-events-and-webhooks.md); modificada por [ADR 111](0111-lock-order-with-tokens-and-seals.md) y [ADR 280](0280-reconciliation-locks-in-the-order-each-path-takes.md)
- Fecha: 27 de noviembre de 2026

## Contexto

La conciliación agrega filas que varios caminos cambian a la vez: los lectores del buzón (el worker y la API), la
conciliación que hace el worker de los archivos y de lo que llega después de un corte, el consumidor que guarda el
lado del libro mayor, y los miembros que proponen y deciden ajustes, cuya aprobación registra un asiento
por el libro mayor. La liquidación del riel le agrega a cada liquidación un bloqueo compartido sobre su fecha de
liquidación, y a cada cierre, uno exclusivo.

## Opciones consideradas

1. Tomar los bloqueos nuevos donde cada camino los necesite, y reintentar los interbloqueos.
2. El orden del ADR 84, con las filas de la conciliación antes de las del libro mayor y después de la clave de
   idempotencia, y la fila de conciliación de la organización como el único bloqueo que serializa
   todo lo que cambia su conciliación.

## Decisión

Opción 2, en READ COMMITTED.

- **La fila de conciliación de la organización** (`reconciliation.participants`, `FOR UPDATE`)
  la toma primero cada transacción que cambia los archivos, los elementos, las diferencias o los ajustes de la
  organización: un archivo tomado del buzón, una conciliación, lo que llegó después de un corte, una propuesta y
  cada decisión. Después de la clave de idempotencia (ADR 24), que la escritura de un miembro toma primero.
- **Luego**, la fila del archivo, la de una diferencia y la de un ajuste, `FOR UPDATE`, en ese orden, a medida que
  cada camino las necesita.
- **Luego, el libro mayor**, por su punto de entrada: las líneas de un ajuste están en cuentas de sistema
  (1100, 2800, 5300), cuyos saldos nunca se bloquean (ADR 22), así que una aprobación no toma ningún bloqueo del
  camino del dinero; su asiento y sus líneas son filas nuevas.
- **Las filas nuevas, al final**: elementos, diferencias, historial, ajustes, los eventos de la bandeja de salida.
- **El consumidor** del lado del libro mayor escribe su fila de la bandeja de entrada y luego la línea:
  filas nuevas, y ningún bloqueo de la conciliación.
- **El simulador**: una liquidación bloquea su transferencia y sus posiciones, y luego lee la fecha de liquidación
  `FOR SHARE`; un cierre bloquea la fecha `FOR UPDATE` antes que cualquier otra cosa y lee las liquidaciones sin
  bloqueos.
- Ninguna transacción espera al riel ni a Kafka: los archivos se descargan sin ninguna abierta.

## Consecuencias

- Ningún interbloqueo entre la conciliación, los consumidores, los pagos que llegan a 1100 y todo lo que ordena el
  ADR 84, por construcción; la conciliación de una organización corre una transacción a la vez.
- Lo que cuesta: la decisión de un miembro espera a una conciliación de la misma organización que esté en curso,
  y al revés.
