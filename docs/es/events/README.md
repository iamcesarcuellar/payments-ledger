# Eventos

[English](../../events/README.md) <!-- source: sha256 7f1b550e3319d001 -->

Cada hecho del libro mayor sale de él como un evento: cada línea de un asiento, cada cambio de una reserva, cada paso de
un pago, una devolución, un reembolso o una dispersión, cada hecho de la conciliación con el riel y cada sello. Esta
página es su catálogo (ADR 71), para quien los consume o agrega uno: el sobre que comparten, sus tópicos, claves y
orden, cada tipo con su cuerpo, y cómo un tipo cambia de versión. El JSON Schema de cada tipo está en
[schemas](../../events/schemas); [Webhooks](webhooks.md) describe cómo los eventos de pagos, devoluciones, reembolsos, dispersiones
y conciliación llegan a otros sistemas por HTTP.

## Qué es un evento

Un evento se escribe en una bandeja de salida, una tabla de la base de datos del libro mayor, en la misma transacción
que el hecho que cuenta (ADR 70). Ningún hecho se confirma sin su evento, y ningún evento existe sin su hecho. Un
publicador dentro de la API sondea la bandeja de salida y publica cada evento en Apache Kafka en modo
KRaft (versión 4.4.0, un solo nodo, en la pila local), y los consumidores del worker lo leen de allí. El publicador corre
en hilos propios: la API sigue respondiendo mientras Kafka no está disponible, y los eventos esperan en la bandeja de
salida hasta que vuelve.

En los dos pasos, cada evento llega al menos una vez: de la bandeja de salida a Kafka, y de Kafka a cada consumidor. Un
publicador que se detiene después de publicar un evento y antes de marcarlo como publicado lo envía otra vez; un
consumidor que se detiene después de aplicar un evento y antes de confirmar su offset lo lee otra vez. Los consumidores
son idempotentes: cada uno lleva una bandeja de entrada de los eventos que aplicó, escrita en la misma transacción que
el efecto, así que una copia encuentra su marca y no cambia nada. Por eso cada evento tiene un solo efecto en cada
consumidor. Aquí no se garantiza que un evento llegue «exactamente una vez»: las copias sí llegan, y las bandejas de
entrada las absorben.

![Un evento que llega dos veces tiene un solo efecto. La primera vez, una transacción escribe el evento 7 en la bandeja de entrada del consumidor y agrega su movimiento de 100.000. Cuando el evento 7 llega otra vez, la bandeja de entrada ya lo tiene, y no pasa nada.](../drawings/one-effect.svg)

## El sobre

| Campo | Tipo | Significado |
| --- | --- | --- |
| `id` | uuid | El identificador del evento: un UUID versión 7, que lleva el instante en que se escribió el evento. Una copia de un evento tiene el mismo `id`. |
| `type` | cadena | El tipo del evento, como `payment.completed` (ver el [catálogo](#catálogo)). |
| `schemaVersion` | entero | La versión del esquema del tipo que sigue el evento. |
| `occurredAt` | instante | Cuándo se escribió el evento, en la transacción de su hecho. |
| `organizationId` | uuid | La organización a la que pertenece el hecho. |
| `key` | uuid | La cuenta cuyo orden guarda el evento (ver [claves](#claves)). |
| `traceparent` | cadena o null | El contexto de traza W3C de quien produjo el evento, o null cuando no se estaba trazando nada. El publicador y los consumidores continúan esa traza, así que una sola traza sigue una operación desde su solicitud HTTP, por la base de datos, la bandeja de salida y Kafka, hasta el efecto de cada consumidor. |
| `data` | objeto | El cuerpo, que depende del tipo y de su versión (ver [cuerpos](#cuerpos)). |

Un instante es una cadena ISO 8601 en UTC, como `2026-11-24T15:04:05.120Z`; un uuid es un UUID en su forma de texto, en
minúsculas.

Los cuerpos llevan identificadores, estados, motivos y montos. Los montos son enteros de la unidad menor de la moneda
(centavos, en COP y en USD), nunca decimales. Ningún cuerpo lleva el nombre de una persona, un documento de identidad ni
un número de cuenta bancaria, y las descripciones quedan por fuera, porque pueden nombrar personas.

Cada evento viaja como un mensaje de Kafka:

- **Clave**: el `key` del sobre, como texto.
- **Valor**: el sobre entero, como JSON en UTF-8, exactamente como se escribió en la bandeja de salida.
- **Marca de tiempo**: `occurredAt`.
- **Encabezados**: `event-id`, `event-type`, `event-schema-version` y `organization-id`, copias de los campos del sobre
  que le permiten a un consumidor enrutar u omitir un mensaje sin leer su valor; y `traceparent`, presente cuando el
  evento tiene un contexto de traza, que lo continúa por el span de publicación del publicador.

## Tópicos

Un tópico por tipo de hecho:

| Tópico | Eventos |
| --- | --- |
| `ledger.movements.v1` | `movement.recorded` |
| `ledger.holds.v1` | `hold.placed`, `hold.captured`, `hold.released`, `hold.expired` |
| `ledger.payments.v1` | Pagos, sus devoluciones y los reembolsos |
| `ledger.payouts.v1` | Dispersiones |
| `ledger.reconciliation.v1` | Archivos de liquidación, diferencias y ajustes de la conciliación con el riel |
| `ledger.seals.v1` | `seal.created`: los sellos del libro mayor de cada organización |

Cada tópico tiene un nombre que termina en su versión, y 6 particiones (3 para `ledger.seals.v1`). Ninguno vence, ni por
tiempo ni por tamaño (`retention.ms` y `retention.bytes` valen -1), porque las proyecciones se reconstruyen desde el
principio de sus tópicos (ADR 78). En la pila local cada tópico tiene una réplica (`min.insync.replicas` 1);
`ledger.events.relay.replication-factor` y `ledger.events.relay.min-insync-replicas` suben los dos donde hay más
brókeres. El bróker no crea ningún tópico por su cuenta: el publicador los declara antes de publicar por primera vez, y
deja como está un tópico que ya existe.

El productor del publicador es idempotente, espera a que cada réplica sincronizada acuse recibo de cada evento, y
mantiene como mucho cinco solicitudes en curso, para que un reintento nunca cambie el orden de una partición.

## Claves

La clave de un evento es una cuenta, para que los eventos de una cuenta queden juntos y en orden (la de un sello es su
organización):

- `movement.recorded`: la cuenta que mueve la línea.
- Eventos de reservas: la cuenta de la reserva.
- Eventos de pagos, sus devoluciones y los reembolsos: la cuenta del libro mayor de la billetera del pago.
- Eventos de dispersiones: la cuenta del libro mayor de la billetera de la dispersión.
- Eventos de la conciliación: la cuenta de compensación del riel de la organización (1100), para cada archivo,
  diferencia y ajuste.
- `seal.created`: la organización misma: cada sello de una organización cae en la misma partición, en el orden de sus
  números (ADR 108).

Un pago rechazado antes de encontrar alguna billetera, por ejemplo porque la llave que nombra no es de ninguna billetera
de la organización, no tiene cuenta: la clave de su evento es el identificador del propio pago.

El particionador por defecto de Kafka envía cada mensaje de una clave a la misma partición de su tópico.

## Orden

El orden se garantiza por clave (la cuenta) dentro de un tópico. No se garantiza entre tópicos ni entre cuentas. En las
cuentas de sistema que los asientos no bloquean, tampoco se garantiza entre asientos simultáneos.

Dicho de forma sencilla: los eventos de una clave salen en el orden en que sus transacciones los escribieron, siempre
que un bloqueo ponga esas transacciones en orden (ADR 74).

- Cada asiento y cada reserva sobre una cuenta que no puede quedar por debajo de cero (cada billetera, y cualquier otra
  cuenta creada con esa regla) bloquea el saldo de la cuenta. En cada tópico, los eventos de esa cuenta siguen el orden
  en que se hicieron esos asientos y esas reservas.
- Cada paso de un pago, una devolución, un reembolso o una dispersión bloquea la fila de esa operación. Sus eventos
  siguen el orden de sus pasos.
- Cada transacción de la conciliación de una organización (un archivo guardado, una conciliación, una propuesta y cada
  decisión) bloquea la fila de conciliación de la organización, así que los eventos de la conciliación de una
  organización siguen el orden de esas transacciones (ADR 98 y 99). No tienen orden frente a los movimientos ni a los
  pagos de las mismas operaciones, que están en otros tópicos.

Donde ningún bloqueo ordena las transacciones, sus eventos tampoco tienen orden.

- Los asientos nunca bloquean las cuentas de sistema, como la cuenta de compensación del riel (1100) o los ingresos por
  comisiones (4100), y en las cuentas propias de la organización creadas sin esa regla solo toman un bloqueo key-share,
  que ningún asiento espera. Los movimientos de dos asientos registrados al mismo tiempo en una cuenta así pueden salir
  en cualquier orden. Las líneas de un asiento se confirman juntas y siempre conservan su orden.
- Dos pagos, devoluciones, reembolsos o dispersiones distintos de la misma billetera que ocurren al mismo tiempo bloquean
  filas distintas, así que sus eventos no tienen orden entre sí.

El publicador conserva el orden de lo que se escribió. Los eventos de una clave los publica un solo publicador a la vez,
el más antiguo primero; un evento se marca como publicado solo después de que Kafka lo haya confirmado, a él y a cada
evento anterior; lo que Kafka no confirmó se envía otra vez, en orden, salvo un evento que Kafka rechaza de forma
definitiva, que detiene su carril hasta que quien opera el producto levanta la detención (ADR 137). Esto se cumple
con varios publicadores a la vez y después de una caída. Un publicador que muere entre publicar y marcar publica esos
eventos otra vez, así que un consumidor puede ver un evento una segunda vez (una copia), después de los eventos que lo
siguieron. Los consumidores reconocen una copia por su `id`.

## Lo que se publicó desde el principio

Cuando empezaron los eventos, los movimientos de cada asiento registrado hasta entonces se escribieron en la bandeja de
salida, en el orden de sus asientos y de sus líneas. Por eso `ledger.movements.v1` tiene cada movimiento desde el primer
asiento, y la proyección de movimientos está completa. Las reservas, los pagos, las devoluciones, los reembolsos y las
dispersiones que ocurrieron antes de entonces no se publicaron: sus eventos empiezan entonces, y su historia anterior se
lee por la API.

## Catálogo

Los webhooks pueden suscribirse a cada tipo de `ledger.payments.v1`, `ledger.payouts.v1` y `ledger.reconciliation.v1`;
los movimientos, las reservas y los sellos no se ofrecen.

| Tipo | Versión | Tópico | Clave | Se escribe cuando |
| --- | --- | --- | --- | --- |
| `movement.recorded` | 1 | `ledger.movements.v1` | La cuenta de la línea | Se registra un asiento: un evento por línea, en la transacción del asiento |
| `hold.placed` | 1 | `ledger.holds.v1` | La cuenta de la reserva | Una reserva aparta dinero |
| `hold.captured` | 1 | `ledger.holds.v1` | La cuenta de la reserva | Un asiento captura una reserva, entera o en parte |
| `hold.released` | 1 | `ledger.holds.v1` | La cuenta de la reserva | Se libera una reserva |
| `hold.expired` | 1 | `ledger.holds.v1` | La cuenta de la reserva | El trabajo de vencimientos del worker termina una reserva en su vencimiento |
| `payment.accepted` | 1 | `ledger.payments.v1` | La cuenta de la billetera | El libro mayor acepta la orden del riel; todavía no se acredita nada |
| `payment.rejected` | 1 | `ledger.payments.v1` | La cuenta de la billetera, o el pago | El libro mayor rechaza la orden del riel, con su motivo |
| `payment.completed` | 1 | `ledger.payments.v1` | La cuenta de la billetera | El riel liquidó el pago: su asiento acredita la billetera y toma sus cargos |
| `payment.unapplied` | 1 | `ledger.payments.v1` | La cuenta de la billetera | El riel liquidó el pago, pero la billetera ya no lo recibe: su asiento acredita la cuenta 2600 (pagos entrantes por devolver) |
| `payment.failed` | 1 | `ledger.payments.v1` | La cuenta de la billetera | El riel no liquidó el pago; nada se movió |
| `payment.returned` | 1 | `ledger.payments.v1` | La cuenta de la billetera | Se completó la devolución del pago entero |
| `payment_return.requested` | 1 | `ledger.payments.v1` | La cuenta de la billetera | Se pide una devolución entera y se envía al riel |
| `payment_return.completed` | 1 | `ledger.payments.v1` | La cuenta de la billetera | El riel liquidó la devolución: el pagador tiene de vuelta el monto entero y los cargos se deshacen |
| `payment_return.rejected` | 1 | `ledger.payments.v1` | La cuenta de la billetera | El riel rechazó la devolución: su reserva se libera y los cargos se quedan |
| `refund.requested` | 1 | `ledger.payments.v1` | La cuenta de la billetera | Se pide un reembolso y se envía al riel; una reserva aparta su monto |
| `refund.completed` | 1 | `ledger.payments.v1` | La cuenta de la billetera | El riel liquidó el reembolso: su reserva se captura |
| `refund.rejected` | 1 | `ledger.payments.v1` | La cuenta de la billetera | El riel rechazó el reembolso: su reserva se libera |
| `payout.requested` | 1 | `ledger.payouts.v1` | La cuenta de la billetera | Se solicita una dispersión: su monto sale de la billetera hacia la cuenta 2300 (dispersiones en tránsito) |
| `payout.cancelled` | 1 | `ledger.payouts.v1` | La cuenta de la billetera | La dispersión se cancela antes de que algún lote la tome, y el dinero vuelve |
| `payout.batched` | 1 | `ledger.payouts.v1` | La cuenta de la billetera | Un lote toma la dispersión, en el corte o a mano |
| `payout.sent` | 1 | `ledger.payouts.v1` | La cuenta de la billetera | El archivo de su lote se envía al banco |
| `payout.paid` | 1 | `ledger.payouts.v1` | La cuenta de la billetera | El banco la pagó: el dinero pasa de la 2300 a la cuenta del banco de dispersiones (1200) |
| `payout.rejected` | 1 | `ledger.payouts.v1` | La cuenta de la billetera | El banco la rechazó, con su motivo, y el dinero vuelve |
| `payout.returned` | 1 | `ledger.payouts.v1` | La cuenta de la billetera | El banco la devolvió después de pagarla, con su motivo, y el dinero regresa |
| `settlement_file.received` | 1 | `ledger.reconciliation.v1` | La cuenta de compensación del riel | Un archivo de liquidación se toma del buzón del riel y se guarda una vez, válido por sí solo |
| `settlement_file.rejected` | 1 | `ledger.reconciliation.v1` | La cuenta de compensación del riel | Un archivo de liquidación se guarda como rechazado, con el motivo, y nunca se aplica |
| `settlement_file.reconciled` | 1 | `ledger.reconciliation.v1` | La cuenta de compensación del riel | Un archivo de liquidación se concilia, una vez, con su foto |
| `reconciliation_difference.opened` | 1 | `ledger.reconciliation.v1` | La cuenta de compensación del riel | Se abre una diferencia entre un archivo y la cuenta de compensación |
| `reconciliation_difference.closed` | 1 | `ledger.reconciliation.v1` | La cuenta de compensación del riel | Una diferencia se cierra: ajustada, tardía o reversada |
| `reconciliation_adjustment.proposed` | 1 | `ledger.reconciliation.v1` | La cuenta de compensación del riel | Un miembro propone el asiento de ajuste de una diferencia |
| `reconciliation_adjustment.approved` | 1 | `ledger.reconciliation.v1` | La cuenta de compensación del riel | Otro miembro lo aprueba, y su asiento se registra en la misma transacción |
| `reconciliation_adjustment.rejected` | 1 | `ledger.reconciliation.v1` | La cuenta de compensación del riel | Otro miembro lo rechaza; la diferencia sigue abierta |
| `reconciliation_adjustment.withdrawn` | 1 | `ledger.reconciliation.v1` | La cuenta de compensación del riel | Quien lo propuso lo retira; la diferencia sigue abierta |
| `seal.created` | 1 | `ledger.seals.v1` | La organización | Se hace un sello del libro mayor de la organización, en la transacción que lo hace; ningún webhook lo toma |

## Cuerpos

Cada cuerpo es lo que el evento cuenta, tal como queda después del cambio, con cada campo presente (null donde no tiene
valor), en el orden que se da aquí; `payment.returned` deja en null `netAmount`, `chargesAmount` y `availableAt`. Cada
identificador, instante y monto de los ejemplos es inventado; los montos son centavos de COP.

### Movimientos

Hay un `movement.recorded` por cada línea de cada asiento, escrito en la transacción del asiento. Un consumidor que
tiene las `lineCount` líneas de un asiento lo tiene completo.

| Campo | Tipo | Significado |
| --- | --- | --- |
| `entryId` | uuid | El asiento; su identificador está ordenado por tiempo y lleva `recordedAt`. |
| `lineNumber` | entero | El número de la línea en su asiento, desde 1. |
| `lineCount` | entero | Cuántas líneas tiene el asiento: de 2 a 100. |
| `accountId` | uuid | La cuenta auxiliar que mueve la línea: la clave del evento. |
| `side` | cadena | `debit` o `credit`. |
| `amount` | entero | Un monto positivo en unidades menores, hasta 999.999.999.999.999. |
| `currency` | cadena | La moneda de la cuenta, tres letras: `COP` o `USD`. |
| `entryKind` | cadena | Por qué existe el asiento: `manual`, `reversal`, `hold_capture`, `incoming_payment`, `payment_return`, `payout_request`, `payout_cancellation`, `payout_settlement`, `payout_rejection`, `payout_return` o `reconciliation_adjustment`. |
| `origin` | objeto o null | La operación de la que viene el asiento, como su `type` y su `id`: la reserva capturada (`hold`) para `hold_capture`; el pago (`incoming_payment`), la devolución (`payment_return`) o la dispersión (`payout`) para los tipos de esas operaciones; el ajuste aprobado (`reconciliation_resolution`) para `reconciliation_adjustment`; null para `manual` y `reversal`. |
| `reverses` | uuid o null | El asiento que una reversión deshace; null para cualquier otro tipo. |
| `recordedAt` | instante | Cuándo se registró el asiento. |

El tipo de origen de un ajuste conserva el nombre `reconciliation_resolution`, un nombre anterior del ajuste, porque los
asientos sellados lo llevan (ADR 140).

La línea 2 de las ocho líneas del asiento de un pago: el crédito a la billetera de un comercio por el pago entero,
COP 150.000,00. La línea 1 debita la cuenta de compensación del riel (1100) por el mismo monto; las líneas 3 a 8 debitan
la billetera y acreditan los ingresos por comisiones (4100), el IVA por pagar (2400) y las retenciones por pagar (2500)
por los cargos del pago.

```json
{
  "id": "01a20e15-e300-7a3d-8f92-6c1b40e5d7a8",
  "type": "movement.recorded",
  "schemaVersion": 1,
  "occurredAt": "2026-11-24T15:04:05.120Z",
  "organizationId": "019f3c1e-7a42-7d10-8b6e-2c5d9f0a41e7",
  "key": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
  "traceparent": "00-5f3a9c0e7b214d8e9a6c3f1e0b7d2a48-3c9e1f7a0b2d4e65-01",
  "data": {
    "entryId": "01a20e15-e2fe-7c55-9b0a-d73e4f6182ac",
    "lineNumber": 2,
    "lineCount": 8,
    "accountId": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
    "side": "credit",
    "amount": 15000000,
    "currency": "COP",
    "entryKind": "incoming_payment",
    "origin": {
      "type": "incoming_payment",
      "id": "01a20e15-e0c2-7b19-8e3d-5a0c7f21d964"
    },
    "reverses": null,
    "recordedAt": "2026-11-24T15:04:05.118Z"
  }
}
```

### Reservas

`hold.placed`, `hold.captured`, `hold.released` y `hold.expired` comparten un cuerpo: la reserva tal como queda después
del cambio. Una reserva aparta dinero en una cuenta que no puede quedar por debajo de cero: el saldo disponible de la
cuenta baja, su saldo no. Termina una sola vez, capturada por un asiento, liberada o vencida en su fecha: `active` →
`captured`, `released` o `expired`.

| Campo | Tipo | Significado |
| --- | --- | --- |
| `holdId` | uuid | La reserva. |
| `accountId` | uuid | La cuenta de la reserva: la clave del evento. |
| `status` | cadena | `active`, `captured`, `released` o `expired`. |
| `amount` | entero | Lo que apartó la reserva, en unidades menores (al menos 1). |
| `currency` | cadena | La moneda de la cuenta. |
| `createdAt` | instante | Cuándo se creó la reserva. |
| `expiresAt` | instante | Cuándo vence la reserva si sigue activa. |
| `origin` | objeto o null | La operación que la creó: el plazo de liberación de un pago (`incoming_payment`), una devolución (`payment_return`) o un reembolso (`payment_refund`); null para una reserva creada a mano. |
| `capturedAmount` | entero | Lo que una captura sacó de la cuenta; si no, cero. |
| `releasedAmount` | entero | Lo que volvió a estar disponible: la parte que una captura no tomó, o el monto entero de una reserva liberada o vencida; cero mientras está activa. |
| `captureEntryId` | uuid o null | El asiento de la captura; null salvo que la reserva se haya capturado. |
| `resolvedAt` | instante o null | Cuándo la reserva se capturó, se liberó o venció; null mientras está activa. |

La reserva del reembolso que se muestra [más abajo](#reembolsos), capturada entera cuando el riel liquidó el reembolso:

```json
{
  "id": "01a2183a-bb8f-7b6e-9d13-c58a0e2f74b6",
  "type": "hold.captured",
  "schemaVersion": 1,
  "occurredAt": "2026-11-26T14:20:32.015Z",
  "organizationId": "019f3c1e-7a42-7d10-8b6e-2c5d9f0a41e7",
  "key": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
  "traceparent": "00-c3f08a6e1d5b47290e8c3a1f6b9d4e72-4a8d2c6e0f1b9735-01",
  "data": {
    "holdId": "01a2183a-b92a-7f63-8a07-3e9c5d1f24b8",
    "accountId": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
    "status": "captured",
    "amount": 4000000,
    "currency": "COP",
    "createdAt": "2026-11-26T14:20:31.402Z",
    "expiresAt": "2026-12-26T14:20:31.402Z",
    "origin": {
      "type": "payment_refund",
      "id": "01a2183a-b92a-7c18-9f4e-7a2d61b0c3e5"
    },
    "capturedAmount": 4000000,
    "releasedAmount": 0,
    "captureEntryId": "01a2183a-bb8d-7a41-b2e6-90d4c7f35a1e",
    "resolvedAt": "2026-11-26T14:20:32.013Z"
  }
}
```

### Pagos

Los seis eventos de pagos comparten un cuerpo: un pago entrante del riel simulado de pagos inmediatos, tal como queda
después del cambio; `payment.returned` deja en null `netAmount`, `chargesAmount` y `availableAt`. `accepted` →
`completed`, `unapplied` o `failed`; `completed` o `unapplied` → `returned`. Un rechazo se decide de inmediato, y
`rejected` es definitivo.

| Campo | Tipo | Significado |
| --- | --- | --- |
| `paymentId` | uuid | El pago. |
| `walletId` | uuid o null | La billetera a la que va el pago; null cuando se rechazó antes de encontrar alguna billetera. |
| `accountId` | uuid o null | La cuenta del libro mayor de esa billetera: la clave del evento. Null junto con `walletId`. |
| `status` | cadena | `accepted`, `rejected`, `completed`, `unapplied`, `failed` o `returned`. |
| `reason` | cadena o null | El código externo de motivo de estado ISO 20022 de un rechazo o una falla (abajo), o null. |
| `amount` | entero o null | El monto de la orden en unidades menores, tal como lo envió el riel; una orden rechazada puede traer uno fuera de rango. |
| `currency` | cadena | La moneda de la orden, tal como la envió el riel. |
| `railTransactionId` | cadena | El identificador que el riel le da a la transferencia, único en la organización. |
| `entryId` | uuid o null | El asiento que acreditó el pago, en su billetera o en la cuenta 2600; null hasta entonces. |
| `netAmount` | entero o null | Lo que la billetera conservó después de los cargos. |
| `chargesAmount` | entero o null | Lo que se le cobró al pago: la comisión, el IVA sobre la comisión y las retenciones. |
| `availableAt` | instante o null | Cuándo el neto queda disponible en la billetera. |
| `releaseHoldId` | uuid o null | La reserva que aparta el neto hasta `availableAt`; null cuando no se aparta nada. |
| `returnId` | uuid o null | La devolución que regresó el pago; null salvo que se haya devuelto. |

Los códigos de motivo, con el significado que tienen en este producto:

| Código | Significado |
| --- | --- |
| `AC03` | La llave no es una llave activa de una billetera de la organización, o la orden nombra una cuenta distinta de la de esa billetera |
| `AC04` | La billetera está cerrada |
| `AM02` | El monto no se pudo leer, no es positivo o supera el límite |
| `AM03` | La moneda no es COP |
| `AM05` | Un identificador ya usado, con otro contenido |
| `AB05` | El libro mayor no le respondió al riel a tiempo |
| `AB06` | El riel no terminó la transferencia a tiempo |
| `MS03` | Cualquier otro motivo |

El pago del movimiento de arriba, completado: de sus COP 150.000,00 el comercio conserva COP 143.287,50, después de
COP 6.712,50 de cargos (la comisión, el IVA sobre la comisión y una retención), y el plazo de liberación aparta el neto
por un día.

```json
{
  "id": "01a20e15-e300-7e07-b6d4-0f8a3c92e15b",
  "type": "payment.completed",
  "schemaVersion": 1,
  "occurredAt": "2026-11-24T15:04:05.120Z",
  "organizationId": "019f3c1e-7a42-7d10-8b6e-2c5d9f0a41e7",
  "key": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
  "traceparent": "00-5f3a9c0e7b214d8e9a6c3f1e0b7d2a48-3c9e1f7a0b2d4e65-01",
  "data": {
    "paymentId": "01a20e15-e0c2-7b19-8e3d-5a0c7f21d964",
    "walletId": "01a0b52d-4c19-7e83-9a27-61f4d08c3b95",
    "accountId": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
    "status": "completed",
    "reason": null,
    "amount": 15000000,
    "currency": "COP",
    "railTransactionId": "TX20261124150404546731",
    "entryId": "01a20e15-e2fe-7c55-9b0a-d73e4f6182ac",
    "netAmount": 14328750,
    "chargesAmount": 671250,
    "availableAt": "2026-11-25T15:04:05.118Z",
    "releaseHoldId": "01a20e15-e2fe-7d8a-a4c1-29b05e7f3d60",
    "returnId": null
  }
}
```

Un pago cuya llave no es de ninguna billetera de la organización, rechazado con `AC03`. No tiene billetera, así que la
clave de su evento es el propio pago:

```json
{
  "id": "01a21906-35b5-7e9b-9c34-0b7a6f8d21e5",
  "type": "payment.rejected",
  "schemaVersion": 1,
  "occurredAt": "2026-11-26T18:02:47.093Z",
  "organizationId": "019f3c1e-7a42-7d10-8b6e-2c5d9f0a41e7",
  "key": "01a21906-35b4-7c03-8a6f-e9d2b51c4f70",
  "traceparent": "00-a81c4e7f02d94b6e8f3a5c1d7e09b264-7e2b9d4c1a0f3856-01",
  "data": {
    "paymentId": "01a21906-35b4-7c03-8a6f-e9d2b51c4f70",
    "walletId": null,
    "accountId": null,
    "status": "rejected",
    "reason": "AC03",
    "amount": 2500000,
    "currency": "COP",
    "railTransactionId": "TX20261126180246981204",
    "entryId": null,
    "netAmount": null,
    "chargesAmount": null,
    "availableAt": null,
    "releaseHoldId": null,
    "returnId": null
  }
}
```

### Devoluciones

`payment_return.requested`, `payment_return.completed` y `payment_return.rejected` comparten un cuerpo: una devolución,
que le regresa un pago entero a su pagador por el riel y deshace sus cargos. `pending` → `completed` o `rejected`.
Cuando una devolución se completa, el `payment.returned` del pago se escribe con ella.

| Campo | Tipo | Significado |
| --- | --- | --- |
| `returnId` | uuid | La devolución. |
| `paymentId` | uuid | El pago que devuelve. |
| `walletId` | uuid o null | La billetera del pago. |
| `accountId` | uuid o null | La cuenta del libro mayor de esa billetera: la clave del evento. |
| `status` | cadena | `pending`, `completed` o `rejected`. |
| `reason` | cadena | Por qué vuelve el pago: `requested_by_holder`, `not_recognized`, `duplicate_payment`, `suspected_fraud`, `wallet_closed` o `other`. |
| `rejectionReason` | cadena o null | Por qué el riel rechazó la devolución; si no, null. |
| `amount` | entero | El monto entero del pago, en unidades menores. |
| `currency` | cadena | La moneda del pago. |
| `chargesAmount` | entero | Lo que la organización devuelve de los cargos (la comisión, su IVA y las retenciones): el monto menos el neto de la billetera; cero cuando no hubo cargos. |
| `holdId` | uuid o null | La reserva que aparta el neto de la billetera hasta que el riel responde; null cuando el neto es cero o el pago quedó sin aplicar. |
| `entryId` | uuid o null | El asiento que envía el dinero al riel: la captura de la reserva, o el asiento desde la cuenta 2600 para un pago sin aplicar; null mientras está pendiente, cuando se rechaza o cuando no había nada que capturar. |
| `chargesEntryId` | uuid o null | El asiento que deshace los cargos; null mientras está pendiente, cuando se rechaza o cuando no hubo cargos. |

Un pago que el pagador hizo dos veces, devuelto. El riel liquidó la devolución; la billetera devolvió su neto de
COP 57.315,00 con la captura de la reserva de la devolución, y un asiento propio deshizo los COP 2.685,00 de cargos,
así que la cuenta de compensación del riel devolvió los COP 60.000,00 enteros:

```json
{
  "id": "01a218bf-2957-7d4a-9b28-6e0c5f13a8d9",
  "type": "payment_return.completed",
  "schemaVersion": 1,
  "occurredAt": "2026-11-26T16:45:10.871Z",
  "organizationId": "019f3c1e-7a42-7d10-8b6e-2c5d9f0a41e7",
  "key": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
  "traceparent": "00-2d7e91b4c6a03f58e1b9d04a7c62f3e9-91c4a7e3b05d2f68-01",
  "data": {
    "returnId": "01a218bf-26ea-7a0c-9e71-5b3d84f2c06d",
    "paymentId": "01a21430-c6f0-7e2b-8a95-1d7f03c6b48e",
    "walletId": "01a0b52d-4c19-7e83-9a27-61f4d08c3b95",
    "accountId": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
    "status": "completed",
    "reason": "duplicate_payment",
    "rejectionReason": null,
    "amount": 6000000,
    "currency": "COP",
    "chargesAmount": 268500,
    "holdId": "01a218bf-26ea-7c94-b38f-e20a6d1574c9",
    "entryId": "01a218bf-2955-7b3f-8d06-4c9e1a7f25e3",
    "chargesEntryId": "01a218bf-2956-7e81-a5c2-08f3b6d94e17"
  }
}
```

### Reembolsos

`refund.requested`, `refund.completed` y `refund.rejected` comparten un cuerpo: un reembolso, que le regresa
por el riel a su pagador una parte o la totalidad de un pago completado, desde el saldo disponible de la billetera,
y deja los cargos como estaban. `pending` → `completed` o `rejected`. Un pago puede tener varios reembolsos, nunca
por más de su monto en total.

| Campo | Tipo | Significado |
| --- | --- | --- |
| `refundId` | uuid | El reembolso. |
| `paymentId` | uuid | El pago que reembolsa. |
| `walletId` | uuid | La billetera del pago, de donde sale el dinero. |
| `accountId` | uuid | La cuenta del libro mayor de esa billetera: la clave del evento. |
| `status` | cadena | `pending`, `completed` o `rejected`. |
| `reason` | cadena | Por qué vuelve el dinero: `requested_by_payer`, `goods_returned`, `order_cancelled`, `overpayment` o `other`. |
| `rejectionReason` | cadena o null | Por qué el riel rechazó el reembolso; si no, null. |
| `amount` | entero | Lo que se reembolsa, en unidades menores (al menos 1). |
| `currency` | cadena | La moneda del pago. |
| `holdId` | uuid | La reserva que aparta el monto en la billetera hasta que el riel responde. |
| `entryId` | uuid o null | La captura de esa reserva hacia la cuenta de compensación del riel; null hasta que el reembolso se completa. |

COP 40.000,00 del pago de arriba, reembolsados porque la mercancía volvió:

```json
{
  "id": "01a2183a-bb8f-7d29-8c50-4f1e6a3b97d2",
  "type": "refund.completed",
  "schemaVersion": 1,
  "occurredAt": "2026-11-26T14:20:32.015Z",
  "organizationId": "019f3c1e-7a42-7d10-8b6e-2c5d9f0a41e7",
  "key": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
  "traceparent": "00-c3f08a6e1d5b47290e8c3a1f6b9d4e72-4a8d2c6e0f1b9735-01",
  "data": {
    "refundId": "01a2183a-b92a-7c18-9f4e-7a2d61b0c3e5",
    "paymentId": "01a20e15-e0c2-7b19-8e3d-5a0c7f21d964",
    "walletId": "01a0b52d-4c19-7e83-9a27-61f4d08c3b95",
    "accountId": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
    "status": "completed",
    "reason": "goods_returned",
    "rejectionReason": null,
    "amount": 4000000,
    "currency": "COP",
    "holdId": "01a2183a-b92a-7f63-8a07-3e9c5d1f24b8",
    "entryId": "01a2183a-bb8d-7a41-b2e6-90d4c7f35a1e"
  }
}
```

### Dispersiones

Los siete eventos de dispersiones comparten un cuerpo: una dispersión desde una billetera en COP a una cuenta bancaria,
por los lotes del banco simulado. `requested` → `cancelled`, o `requested` → `batched` → `sent` → `paid` o `rejected`;
`paid` → `returned`.

| Campo | Tipo | Significado |
| --- | --- | --- |
| `payoutId` | uuid | La dispersión. |
| `walletId` | uuid | La billetera de la que sale el dinero. |
| `accountId` | uuid | La cuenta del libro mayor de esa billetera: la clave del evento. |
| `destinationId` | uuid | La cuenta bancaria a la que va el dinero, por el identificador propio de la cuenta de destino; nunca su número de cuenta. |
| `status` | cadena | `requested`, `cancelled`, `batched`, `sent`, `paid`, `rejected` o `returned`. |
| `amount` | entero | El monto de la dispersión, en unidades menores (al menos 1). |
| `currency` | cadena | La moneda de la billetera: `COP`. |
| `batchId` | uuid o null | El lote que lleva la dispersión; null hasta que entra en un lote. |
| `batchPosition` | entero o null | La posición de la dispersión en el archivo de su lote; null hasta que entra en un lote. |
| `reason` | cadena o null | El motivo del banco para un rechazo o una devolución (abajo); si no, null. |
| `creditedTo` | cadena o null | Dónde dejó el dinero una cancelación, un rechazo o una devolución: `wallet`, o `payouts_to_return` (la cuenta 2700, dispersiones por devolver a los titulares) cuando la billetera ya no recibía asientos; null hasta entonces. |
| `entryId` | uuid o null | El asiento de este paso, cuando el paso mueve dinero (`requested`, `cancelled`, `paid`, `rejected`, `returned`); null para `batched` y `sent`. |

Los motivos del banco son códigos externos ISO 20022: `AC01` (número de cuenta incorrecto), `AC04` (cuenta cerrada),
`AC06` (cuenta bloqueada), `AM04` (fondos insuficientes), `RC01` (identificador del banco incorrecto) y `MS03` (motivo
no especificado).

Una dispersión de COP 500.000,00 que el banco rechazó al día siguiente porque el número de cuenta estaba equivocado; el
dinero volvió a la billetera:

```json
{
  "id": "01a21d33-049c-7a5d-b0e3-71c8f29d46a5",
  "type": "payout.rejected",
  "schemaVersion": 1,
  "occurredAt": "2026-11-27T13:30:12.508Z",
  "organizationId": "019f3c1e-7a42-7d10-8b6e-2c5d9f0a41e7",
  "key": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
  "traceparent": "00-6b1e9f3a7c0d48e2b5a9c7d3e1f04a86-0d5f8b2a6c9e1437-01",
  "data": {
    "payoutId": "01a217fc-abbb-7f15-8e4c-2a6d09b73c51",
    "walletId": "01a0b52d-4c19-7e83-9a27-61f4d08c3b95",
    "accountId": "01a0b52d-4c1a-7f02-8d41-0e7b3a95c6f2",
    "destinationId": "01a1c8e2-5b07-7a14-8c33-9e0f2d6b4a18",
    "status": "rejected",
    "amount": 50000000,
    "currency": "COP",
    "batchId": "01a21971-8604-7c2e-9f57-d1a03e6b8c49",
    "batchPosition": 3,
    "reason": "AC01",
    "creditedTo": "wallet",
    "entryId": "01a21d33-049a-7b72-8e19-5f4c0d2a6e83"
  }
}
```

### Conciliación

Nueve cuerpos, uno por tipo, todos con la cuenta de compensación del riel de la organización (1100) como clave;
[Conciliación contra el archivo de liquidación del riel](../reconciliation.md) describe los archivos, las reglas y los
tipos. Los montos con signo son lo que dice
el archivo de liquidación menos lo que dice el libro mayor de una operación, como efecto en la posición de la
organización en el riel: positivos cuando el riel dice que hay más. Ningún cuerpo lleva una nota: las notas pueden
nombrar personas.

| Tipo | Campos |
| --- | --- |
| `settlement_file.received` | `fileId`, `sequence`, `settlementDate`, `periodFrom`, `periodTo`, `openingBalance`, `closingBalance`, `lineCount`, `creditSum`, `debitSum`, `currency`, `status` (`validated` o `waiting_previous`), `sha256` |
| `settlement_file.rejected` | `fileId`, `sequence` y `settlementDate` (null cuando no se puede leer), `reason`, `sha256` |
| `settlement_file.reconciled` | `fileId`, `sequence`, `settlementDate`, `matchedLines`, `differencesOpened` (por tipo), `ledgerBalance`, `closingBalance`, `inTransit`, `openAmount`, `unexplained` (cero salvo que el producto tenga un defecto, ADR 96), `currency` |
| `reconciliation_difference.opened` | `differenceId`, `fileId`, `type` (`missing_in_ledger`, `missing_in_rail`, `amount_mismatch`, `duplicate`, `late`), `amount` (con signo), `currency`, `reference` (la referencia del riel, o null), `cause` (para `late`: `rail`, `ledger` o `reversal`), `undoesDifferenceId` |
| `reconciliation_difference.closed` | `differenceId`, `fileId`, `type`, `amount`, `currency`, `closedHow` (`adjusted`, `late` o `reversed`), `lateByMs`, `adjustmentId` y `entryId` (cuando se ajusta), `cancelledAdjustmentId` (una propuesta pendiente que canceló) |
| `reconciliation_adjustment.proposed` | `adjustmentId`, `differenceId`, `amount`, `effect` (con signo), `currency`, `debitAccountId`, `creditAccountId`, `proposedBy` |
| `reconciliation_adjustment.approved` | `adjustmentId`, `differenceId`, `entryId`, `amount`, `effect` (con signo), `currency`, `debitAccountId`, `creditAccountId`, `proposedBy`, `approvedBy` |
| `reconciliation_adjustment.rejected` | `adjustmentId`, `differenceId`, `proposedBy`, `rejectedBy` |
| `reconciliation_adjustment.withdrawn` | `adjustmentId`, `differenceId`, `proposedBy` |

Antes de que la versión 1 de estos cuerpos quedara fija, los campos del ajuste se llamaban `resolutionId` y
`cancelledResolutionId`; los eventos de una pila local escritos entonces conservan esos nombres, y los lectores de este
repositorio aceptan los dos (ADR 140).

Una línea tardía que llegó en el archivo siguiente y cerró, por sí sola y sin asiento, la diferencia que había abierto
como falta en el riel:

```json
{
  "id": "01a21ed2-3b71-7c0e-9a14-5d2f8e6b0c37",
  "type": "reconciliation_difference.closed",
  "schemaVersion": 1,
  "occurredAt": "2026-11-27T21:15:42.318Z",
  "organizationId": "019f3c1e-7a42-7d10-8b6e-2c5d9f0a41e7",
  "key": "01a0b52d-3f20-7d41-8e05-9c1a6b2d4e70",
  "traceparent": null,
  "data": {
    "differenceId": "01a21ed1-d405-7b6e-8f31-2a9c0e5d7b14",
    "fileId": "01a21ed1-c9e2-7a03-b5d8-6e1f4a2c9b30",
    "type": "missing_in_rail",
    "amount": -1550000,
    "currency": "COP",
    "closedHow": "late",
    "lateByMs": 86400000,
    "adjustmentId": null,
    "entryId": null,
    "cancelledAdjustmentId": null
  }
}
```

Los asientos de ajuste no necesitan un evento propio: sus líneas salen como `movement.recorded`, de tipo
`reconciliation_adjustment`, como las de cualquier asiento.

### Sellos

Un cuerpo, con la organización como clave. Cada sello del libro mayor de una organización sale como un evento, escrito
en la transacción que hace el sello, en un tópico que nunca vence: así la última huella de cada cadena también se guarda
fuera de la base de datos, y quien lee el tópico tiene una copia con la cual comparar (ADR 108). Nada lo consume en la
pila; ningún webhook lo toma. Las huellas son SHA-256 en hexadecimal, en minúsculas; la forma canónica sobre la que se
calculan la describe el ADR 107.

| Campo | Tipo | Significado |
| --- | --- | --- |
| `number` | entero | El número del sello en la organización, consecutivo desde 1. |
| `previousNumber` | entero o null | El sello anterior; null para el primero. |
| `formatVersion` | entero | La versión de la forma canónica: 1. |
| `sealedAt` | instante | Cuándo se hizo. |
| `sealedBy`, `sealedByKind` | uuid, cadena | Quién lo pidió: `system` (el trabajo del worker, el UUID nulo), una `person` o un `token` de API. |
| `entryCount`, `lineCount` | entero | Cuántos asientos y líneas cubre (como mucho 5.000 asientos). |
| `firstEntryId`, `lastEntryId` | uuid | Su primer y su último asiento, por identificador. |
| `totals` | arreglo | Por moneda, los `debits` y `credits` que mueven sus asientos: siempre iguales. |
| `entriesSha256` | cadena | El SHA-256 de los resúmenes de sus asientos, en orden de identificador. |
| `previousSha256` | cadena o null | La huella encadenada del sello anterior; null para el primero. |
| `sha256` | cadena | Su propia huella encadenada. |

## Versiones y compatibilidad

Cada tipo y versión tiene un JSON Schema (draft 2020-12) en [schemas](../../events/schemas), con el nombre `<type>.v<version>.json`,
como [payment.completed.v1.json](../../events/schemas/payment.completed.v1.json). Cada uno es el
[sobre](../../events/schemas/envelope.v1.json) con su `type` y su `schemaVersion` fijos y su cuerpo tomado de
[bodies.v1.json](../../events/schemas/bodies.v1.json), donde viven los cuerpos de la versión 1: seis familias de hechos del libro
mayor, nueve cuerpos de la conciliación y el del sello.

- Agregar un campo opcional es un cambio compatible: el tipo conserva su versión, y su esquema gana el campo.
- Quitar o renombrar un campo, cambiar su tipo o su significado, o volver obligatorio un campo necesita una versión
  nueva del tipo, como la versión 2 de `payment.completed` con su esquema `payment.completed.v2.json`, o una línea en
  [declared-changes.txt](../../events/declared-changes.txt) que nombre el cambio y diga por qué (ADR 142). El esquema de una versión
  publicada se queda en [schemas](../../events/schemas): la comprobación de contratos falla cuando se quita uno sin una declaración
  en [declared-changes.txt](../../events/declared-changes.txt).
- Un cambio de la clave o de lo que significa el orden necesita un tópico de una versión nueva, como
  `ledger.payments.v2` (ADR 71 y 80).

Los consumidores ignoran los campos que no conocen, y los esquemas los aceptan. Las listas de valores que da esta página
(los tipos de un asiento, los tipos de un origen, los motivos) son las de hoy; los esquemas no las cierran. La proyección
de movimientos rechaza una versión de `movement.recorded` que no conoce: el evento pasa por los tópicos de reintentos
hasta el tópico de fallidos, y espera allí hasta que un código que conoce la versión lo reprocesa.

## Consumidores

| Consumidor | Grupo | Lee | Qué hace |
| --- | --- | --- | --- |
| `movements-projection` | `ledger.movements-projection` | `ledger.movements.v1` | Guarda los movimientos de cada cuenta; se reconstruye desde el principio de su tópico |
| `webhooks` | `ledger.webhooks` | `ledger.payments.v1`, `ledger.payouts.v1`, `ledger.reconciliation.v1` | Crea las entregas de cada evento para los destinos del webhook suscritos a su tipo ([Webhooks](webhooks.md)) |
| `reconciliation-movements` | `ledger.reconciliation-movements` | `ledger.movements.v1` | Guarda, una vez, cada línea de la cuenta de compensación del riel de cada organización con la referencia del riel de su operación: el lado del libro mayor en la conciliación (ADR 91) |

Los tres corren en el worker. Cada uno marca cada evento en su bandeja de entrada en la misma transacción que el
efecto, y confirma sus offsets a mano cuando esa transacción ya se confirmó (ADR 76). Un evento de un tipo que no toma se
omite.

Durante un cambio de versión en la forma azul-verde del clúster local, los workers de las dos versiones corren a la vez
en los mismos grupos y comparten las particiones, y las API de las dos versiones publican por la misma bandeja de salida
([ADR 230](../adr/0230-the-new-worker-consumes-from-birth.md)). La bandeja de entrada es la misma tabla para las dos,
así que un evento tiene un solo efecto sin importar qué worker lo tome, también cuando un rebalanceo le pasa su
partición a la otra versión después de que una lo tomó y antes de que lo confirmara. Un worker que se detiene con aviso
confirma lo que aplicó y le envía a Kafka su salida del grupo
([ADR 267](../adr/0267-a-stopping-service-ends-what-it-began.md)); uno al que se mata de golpe, o que se detiene
mientras Kafka no está disponible, puede dejar eventos que el worker que toma su partición recibe otra vez y encuentra
ya aplicados. El ensayo de los cambios de versión cuenta, por worker y por versión, los eventos que cada uno aplicó y
los que encontró ya aplicados, y falla cuando uno se aplicó dos veces
([Pruebas](../testing.md#los-cambios-de-versión)).

**La proyección de movimientos** contiene lo que resulta del conjunto de eventos que recibió, no de su orden (ADR 79):
un movimiento se guarda bajo su asiento y su línea, y los saldos se suman cuando se leen. Una copia, un evento tardío o
uno fuera de orden la dejan como si cada evento hubiera llegado una vez, en orden. `make projection-rebuild` la borra y
lee `ledger.movements.v1` otra vez desde el principio; figura en reconstrucción hasta que llega al final que tenía el
tópico cuando empezó la reconstrucción. `make projection-fingerprint` imprime un SHA-256 sobre sus movimientos, para
comparar antes y después (`BEFORE=<instant>` lo limita a los asientos registrados antes de ese instante).

**Reintentos** (ADR 77). Un evento que un consumidor no puede aplicar va a su primer tópico de reintentos y se intenta
otra vez después de una espera; si falla otra vez, pasa al siguiente:

| Tópico | Espera |
| --- | --- |
| `ledger.<consumer>.retry.1` | 5 segundos |
| `ledger.<consumer>.retry.2` | 20 segundos |
| `ledger.<consumer>.retry.3` | 1 minuto |

Después del último, va al tópico de fallidos del consumidor, `ledger.<consumer>.failed`, que se conserva para siempre;
los tópicos de reintentos conservan sus mensajes una semana. Un evento que pasa por ellos pierde su lugar: los eventos de
su clave que llegaron después de él pueden aplicarse primero. `make reprocess-failed CONSUMER=movements-projection` (o
`CONSUMER=webhooks`, o `CONSUMER=reconciliation-movements`) aplica una vez, por la bandeja de entrada del consumidor,
cada mensaje de su tópico de fallidos que todavía no se ha reprocesado; lo que vuelve a fallar regresa al tópico de
fallidos con su nuevo motivo.

En la pila local, `make drill-on CONSUMER=<consumer>` hace que un consumidor rechace eventos a propósito, para verlos
pasar por estos tópicos, y `make drill-off CONSUMER=<consumer>` detiene el simulacro. `make events` muestra los
consumidores, el estado de la proyección y los simulacros (ADR 83).
