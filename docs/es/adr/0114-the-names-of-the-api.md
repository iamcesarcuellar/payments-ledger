# 114. Los nombres de la API siguen un solo vocabulario

[English](../../adr/0114-the-names-of-the-api.md) <!-- source: sha256 518c2a07a81bc650 -->

- Estado: aceptada; modifica [ADR 41](0041-qr-codes.md), [ADR 56](0056-the-withholding-summary.md), [ADR 61](0061-batches-with-a-fixed-file-and-a-cutoff.md), [ADR 85](0085-consumer-lag-measured-by-the-worker.md) y [ADR 91](0091-the-ledger-side-as-a-third-consumer.md); modificada por [ADR 140](0140-the-events-say-adjustment.md)
- Fecha: 27 de noviembre de 2026

## Contexto

El vocabulario de la API para el dinero es payments, refunds, payouts, balance, movements, reports y webhooks. Algunas
rutas usaban otras palabras para esas cosas, o nombres que el panel y los eventos no usan: los lotes de dispersiones
estaban en una raíz propia; un resumen de retenciones, bajo la billetera, aunque es un reporte; los ajustes de la
conciliación se llamaban resolutions en las rutas y adjustments en todo lo demás; sus archivos de liquidación eran
«files»; las llaves de una billetera eran «keys» (ahora que existen los tokens de API, una palabra ambigua); su código
QR, una consulta propia; el estado de los eventos tenía una raíz mientras que la salud del sistema estaba por tener
otra; y el saldo de la organización no estaba en ninguna parte. Nadie se integra todavía: los nombres pueden cambiar
una vez, sin dejar el viejo como alias.

## Opciones consideradas

1. Conservar cada nombre y solo documentar el vocabulario.
2. Renombrarlo todo con las siete palabras, incluidos los asientos y las reservas.
3. Una regla: a lo que pertenece a un recurso del vocabulario se llega bajo él; lo que pertenece a una billetera se
   queda bajo la billetera, nombrado con la palabra del vocabulario; los datos propios del libro mayor y la
   administración de la organización conservan los sustantivos del producto (accounts, wallets, currencies, entries,
   holds, pricing, reconciliation, seals, organization, members, tokens), para los que el vocabulario no tiene otra
   palabra; una acción sobre un recurso es un verbo bajo él, como ahora.

## Decisión

La opción 3, aplicada una sola vez a las rutas, los parámetros y los campos de las respuestas, en la API, el documento
OpenAPI, la guía y el panel:

| Antes | Después |
| --- | --- |
| `/payout-batches`, `/payout-batches/{id}`, `/payout-batches/{id}/file` | `/payouts/batches`, `/payouts/batches/{id}`, `/payouts/batches/{id}/file` |
| `/wallets/{id}/keys`, `/wallets/{id}/keys/{keyId}/cancel` | `/wallets/{id}/payment-keys`, `/wallets/{id}/payment-keys/{keyId}/cancel` |
| `/wallets/{id}/qr?keyId=` | `/wallets/{id}/payment-keys/{keyId}/qr-code` |
| `/wallets/{id}/withholding-summaries/{year}` | `/reports/withholding-summary?walletId=&year=` |
| `/reconciliation/files`, `/files/{id}`, `/files/{id}/content` | `/reconciliation/settlement-files`, `…/{id}`, `…/{id}/content` |
| `/reconciliation/differences/{id}/resolutions` | `/reconciliation/differences/{id}/adjustments` |
| `/reconciliation/resolutions/{id}` y sus `/approve`, `/reject`, `/withdraw` | `/reconciliation/adjustments/{id}` y las mismas acciones |
| los `resolutions` de una diferencia, el `resolutionId` de un ítem del historial | `adjustments`, `adjustmentId` |
| los problemas `resolution-not-found`, `resolution-pending`, `resolution-not-pending` y sus miembros `resolutionId`, `resolutionStatus` | `adjustment-not-found`, `adjustment-pending`, `adjustment-not-pending`, `adjustmentId`, `adjustmentStatus` |
| `/events/status` | `/health`, que también lleva los trabajos de fondo (ADR 116) |
| (sin recurso de saldo) | `/balance`, el saldo de la organización por función (ADR 117) |

Se conservan, cada uno por su razón: `/wallets/{id}/payout-destinations` (propio de una billetera, nombrado con la
palabra del vocabulario, como sus llaves), `/entries`, `/holds`, `/accounts`, `/wallets`, `/currencies`, `/pricing`,
`/seals`, `/reconciliation` con `differences`, `proof` y `mailbox/read`, y las acciones (`/close`, `/reopen`,
`/cancel`, `/approve`, `/reject`, `/withdraw`, `/pause`, `/resume`, `/disable`, `/revoke`, `/capture`, `/release`,
`/reverse`, `/return`, `/deactivate`, `/resend`), un verbo por acción. No cambian, porque los contiene una migración
ya escrita, un tópico, un tipo o un campo de un evento: el tipo de origen `reconciliation_resolution` de un asiento de
ajuste (y del recorrido), el campo `resolutionId` de los eventos, los tipos de evento y los tópicos, y los códigos de
permiso `keys.view`, `keys.manage` y `events.view`, que los tokens de API conservan como alcances.

En el panel, las pantallas cuya ruta llevaba un nombre viejo siguen el cambio: un archivo de liquidación pasa de
`/reconciliation/files/{id}` a `/reconciliation/settlement-files/{id}`; un ajuste, de
`/reconciliation/resolutions/{id}` a `/reconciliation/adjustments/{id}`; y la vista de impresión de un resumen de
retenciones, de `/wallets/{id}/withholding-summaries/{year}` a `/reports/withholding-summary?walletId=&year=`; los
nombres propios del panel para un ajuste (el parámetro de su ruta, su tipo, su consulta, sus claves de traducción)
dicen adjustment. Las pantallas de los lotes de dispersiones ya vivían en `/payouts/batches`.

## Consecuencias

- Quien lee encuentra bajo payouts los lotes de las dispersiones y los hermanos de las cuentas de destino,
  los reportes bajo reports, y una sola palabra para los ajustes y los archivos de liquidación en toda la API y el
  panel, la palabra que ya usaban los tipos de los eventos.
- Lo que cuesta: cualquier programa cliente de los nombres viejos se rompería; todavía no hay ninguno, y la guía dice
  que la política de no romper lo publicado aplica desde la primera versión publicada. Algunos nombres viejos quedan
  en las actas anteriores a esta (41, 56, 61 y 85, marcadas en el índice como modificadas por esta), que no se
  reescriben.
