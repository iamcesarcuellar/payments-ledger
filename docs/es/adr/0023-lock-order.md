# 23. Un solo orden de los bloqueos para los asientos, el cierre y la reapertura

[English](../../adr/0023-lock-order.md) <!-- source: sha256 01949fc9ef8442ac -->

- Estado: reemplazada por [ADR 31](0031-lock-order-with-holds.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Un asiento bloquea los saldos que cambia; cerrar una cuenta debe ver un saldo final mientras llegan asientos; crear,
cerrar y reabrir cuentas ya bloquean una cuenta superior antes que su cuenta hija (ADR 14). Dos transacciones que
toman las mismas filas en órdenes distintos pueden caer en un interbloqueo, y un estado leído antes de un bloqueo
puede estar desactualizado cuando el asiento escribe.

## Opciones consideradas

1. Bloquear lo que necesite cada camino del código, sobre la marcha, y reintentar los interbloqueos.
2. Aislamiento serializable y reintentos ante las fallas de serialización.
3. Un solo orden documentado para cada camino, con cada estado leído después de los bloqueos de los que depende.

## Decisión

Opción 3, en READ COMMITTED.

1. **La clave de idempotencia** (ADR 24) se toma primero: una solicitud duplicada espera ahí y no toca nada más.
2. **Las filas de cuentas** (módulo de cuentas): la cuenta superior `FOR SHARE` antes que su cuenta hija
   `FOR UPDATE`, cuando se crea, se cierra o se reabre una cuenta o una billetera. Los asientos nunca bloquean
   filas de cuentas.
3. **Las filas de saldo** (libro mayor), siempre en el orden del identificador de la cuenta:
   - un asiento toma `FOR NO KEY UPDATE` sobre los saldos que actualiza directamente (las cuentas que no pueden
     quedar en negativo) y luego `FOR KEY SHARE` sobre los saldos de las cuentas que se pueden cerrar y que solo
     reciben deltas. Los bloqueos key-share nunca chocan entre sí ni con el trabajo de incorporación, así que ningún
     asiento espera a otro por ellos. Las cuentas de sistema nunca se bloquean: nunca se cierran (una restricción
     check).
   - cerrar una cuenta auxiliar o una billetera toma su fila de cuentas `FOR UPDATE` y luego su fila de saldo
     `FOR UPDATE`, que espera a los asientos que ya la tienen y frena a los nuevos, y solo entonces lee el saldo, en
     una sentencia propia.
   - el trabajo de incorporación borra una tanda de deltas (`SKIP LOCKED`) y luego actualiza las filas de saldo en el
     orden de las cuentas.
4. **Las filas nuevas**: el asiento, sus líneas y sus deltas. Una segunda reversión del mismo asiento solo espera en
   el índice único de la primera.

Un asiento lee el estado, el tipo y la moneda de sus cuentas después de tomar sus bloqueos, así que ve un cierre que
se confirmó mientras esperaba. Quien cierra tiene tomada una fila de cuentas y solo espera una fila de saldo, que los
asientos toman sin esperar nunca filas de cuentas: no se puede formar ningún ciclo.

## Consecuencias

- Ningún interbloqueo entre asientos, cierres, reaperturas e incorporación, por construcción y no por reintento.
- Cerrar una billetera con mucho uso espera, brevemente, a sus asientos en curso.
- El orden es parte del diseño: el código nuevo que bloquea filas del libro mayor lo sigue, y las pruebas del orden
  deberían mantenerlo así.
