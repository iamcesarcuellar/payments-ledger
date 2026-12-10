# Dispersiones

[English](../../../api/reference/payouts.md) <!-- source: sha256 a2ac34e4b2e844a8 -->

Las dispersiones a cuentas bancarias, sus cuentas de destino y los lotes en los que viajan.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/payouts`](#get-apiv1payouts) | Lista las dispersiones de la organización |
| [`POST /api/v1/payouts`](#post-apiv1payouts) | Solicita una dispersión de una billetera a una cuenta bancaria |
| [`GET /api/v1/payouts/banks`](#get-apiv1payoutsbanks) | Lista los bancos a los que paga el banco simulado |
| [`GET /api/v1/payouts/batches`](#get-apiv1payoutsbatches) | Lista los lotes de dispersiones de la organización |
| [`POST /api/v1/payouts/batches`](#post-apiv1payoutsbatches) | Corta ahora en lotes las dispersiones solicitadas, antes del corte programado |
| [`GET /api/v1/payouts/batches/{batchId}`](#get-apiv1payoutsbatchesbatchid) | Lee un lote de dispersiones con sus dispersiones |
| [`GET /api/v1/payouts/batches/{batchId}/file`](#get-apiv1payoutsbatchesbatchidfile) | Descarga el archivo de un lote de dispersiones |
| [`GET /api/v1/payouts/{payoutId}`](#get-apiv1payoutspayoutid) | Lee una dispersión con su cronología |
| [`POST /api/v1/payouts/{payoutId}/cancel`](#post-apiv1payoutspayoutidcancel) | Cancela una dispersión antes de que un lote la tome |
| [`GET /api/v1/wallets/{walletId}/payout-destinations`](#get-apiv1walletswalletidpayout-destinations) | Lista las cuentas de destino de una billetera |
| [`POST /api/v1/wallets/{walletId}/payout-destinations`](#post-apiv1walletswalletidpayout-destinations) | Agrega una cuenta de destino a una billetera |
| [`POST /api/v1/wallets/{walletId}/payout-destinations/{destinationId}/deactivate`](#post-apiv1walletswalletidpayout-destinationsdestinationiddeactivate) | Desactiva una cuenta de destino |

## `GET /api/v1/payouts`

**Lista las dispersiones de la organización**

Lee las dispersiones de la organización, cada una con su billetera, su cuenta de destino, su lote y sus pasos. Una dispersión en una lista no lleva respuestas del banco simulado: léela por separado para ver `bankAnswers` y `waitingReturn`.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `payouts.view`; una sesión o un token de API | no se lee | por cursor |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `status` | consulta | string | Solo las dispersiones en este estado. `requested`: en espera de un lote; `cancelled`: cancelada antes de entrar en un lote; `batched`: en un lote de cuyo archivo el banco simulado no ha acusado recibo; `sent`: en un lote de cuyo archivo el banco simulado acusó recibo; `paid`: pagada por el banco simulado; `rejected`: rechazada por el banco simulado; `returned`: devuelta por el banco simulado después de pagarla. |
| `walletId` | consulta | string (uuid) | Solo las dispersiones de esta billetera; una billetera que la organización no tiene no coincide con ninguna. |
| `batchId` | consulta | string (uuid) | Solo las dispersiones de este lote; un lote que la organización no tiene no coincide con ninguna. |
| `from` | consulta | string (date-time) | El inicio del periodo, incluido, sobre `requestedAt`: un instante ISO 8601, como 2026-03-01T05:00:00Z. |
| `to` | consulta | string (date-time) | El final del periodo, excluido, sobre `requestedAt`: un instante ISO 8601, posterior a `from` cuando se dan los dos. |
| `cursor` | consulta | string | El `nextCursor` de la página anterior; se omite para la primera página. |
| `limit` | consulta | integer (int32) | El tamaño de la página, de 1 a 200; 50 si se omite. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Las dispersiones de la página, primero la más reciente. |
| `items[].amount` | integer (int64) | El monto de la dispersión, en la unidad menor de su moneda. |
| `items[].bankAnswers` | object[] | Lo que dijeron los archivos del banco simulado sobre la dispersión, primero lo más antiguo. Solo una dispersión leída por separado, con `GET /api/v1/payouts/{payoutId}` o con su cancelación, lo lleva; en cualquier otro lugar, la lista está vacía. |
| `items[].bankAnswers[].answer` | string | Lo que dijo el banco simulado. `paid`: pagó la dispersión; `rejected`: la rechazó; `returned`: la devolvió después de pagarla. |
| `items[].bankAnswers[].outcome` | string | Lo que hizo la respuesta. `applied`: hizo avanzar la dispersión un paso; `repeated`: la dispersión ya tenía esa respuesta, y nada cambió; `contradictory`: contradice cómo terminó la dispersión, y nada cambió; `waiting`: una devolución de una dispersión que el libro mayor todavía no ha visto pagada; el libro mayor la aplica una vez que se registra el pago, y esta respuesta sigue diciendo `waiting`. |
| `items[].bankAnswers[].reason` | string | El motivo del banco simulado para un rechazo o una devolución; null para `paid`. `AC01`: número de cuenta incorrecto; `AC04`: cuenta cerrada; `AC06`: cuenta bloqueada; `AM04`: fondos insuficientes; `RC01`: identificador del banco incorrecto; `MS03`: motivo no especificado, que el libro mayor también guarda para cualquier otro código o para ninguno. |
| `items[].bankAnswers[].recordedAt` | string (date-time) | Cuándo el libro mayor registró la respuesta. |
| `items[].batchId` | string (uuid) | El identificador del lote de la dispersión; null hasta que un corte toma la dispersión, y en una cancelada. |
| `items[].batchNumber` | integer (int32) | El número del lote de la dispersión en la organización; null hasta que un corte toma la dispersión, y en una cancelada. |
| `items[].batchPosition` | integer (int32) | La posición de la dispersión en el archivo de su lote, desde 1; null hasta que un corte toma la dispersión, y en una cancelada. |
| `items[].creditedTo` | string | Adónde volvió el monto, en una dispersión cancelada, rechazada o devuelta; si no, null. `wallet`: a la billetera de la dispersión; `payouts_to_return`: a dispersiones por devolver (2700), porque la billetera estaba cerrada. |
| `items[].currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `items[].destination` | object | La cuenta bancaria a la que va la dispersión, tal como está ahora. |
| `items[].destination.accountNumber` | string | El número de la cuenta, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). Solo el archivo del lote lo lleva completo. |
| `items[].destination.accountType` | string | El tipo de cuenta bancaria. `savings`: una cuenta de ahorros; `checking`: una cuenta corriente. |
| `items[].destination.bankCode` | string | El código del banco de la cuenta de destino: cuatro dígitos. |
| `items[].destination.bankName` | string | El nombre del banco, tal como lo dio el directorio del banco simulado cuando se agregó la cuenta de destino; null cuando el directorio no listaba `bankCode`, y entonces el banco simulado rechaza las dispersiones a ella con `RC01`. |
| `items[].destination.createdAt` | string (date-time) | Cuándo se creó la cuenta de destino. |
| `items[].destination.createdBy` | string (uuid) | Quién agregó la cuenta de destino: el identificador de un miembro o el de un token de API. |
| `items[].destination.createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `items[].destination.deactivatedAt` | string (date-time) | Cuándo se desactivó la cuenta de destino; null mientras está activa. |
| `items[].destination.deactivatedBy` | string (uuid) | Quién desactivó la cuenta de destino: el identificador de un miembro o el de un token de API; null mientras está activa. |
| `items[].destination.deactivatedByKind` | string | El tipo de actor que es `deactivatedBy`; null mientras la cuenta de destino está activa. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `items[].destination.holder` | object | El titular de la cuenta: el titular de la billetera cuando se agregó la cuenta de destino. |
| `items[].destination.holder.documentNumber` | string | El número del documento, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). |
| `items[].destination.holder.documentType` | string | El tipo de documento. `cc`: cédula de ciudadanía; `ce`: cédula de extranjería; `nit`: número de identificación tributaria, con su dígito de verificación; `pp`: pasaporte. |
| `items[].destination.holder.name` | string | El nombre del titular, tal como lo tenía la billetera cuando se agregó la cuenta de destino. |
| `items[].destination.id` | string (uuid) | El identificador de la cuenta de destino. |
| `items[].destination.status` | string | En qué estado está la cuenta de destino. `active`: recibe dispersiones; `inactive`: desactivada, no recibe dispersiones nuevas. |
| `items[].destination.walletId` | string (uuid) | El identificador de la billetera de la cuenta de destino. |
| `items[].id` | string (uuid) | El identificador de la dispersión. |
| `items[].reason` | string | El motivo del banco simulado, en una dispersión rechazada o devuelta; si no, null. `AC01`: número de cuenta incorrecto; `AC04`: cuenta cerrada; `AC06`: cuenta bloqueada; `AM04`: fondos insuficientes; `RC01`: identificador del banco incorrecto; `MS03`: motivo no especificado, que el libro mayor también guarda para cualquier otro código o para ninguno. |
| `items[].requestedAt` | string (date-time) | Cuándo se solicitó la dispersión. |
| `items[].requestedBy` | string (uuid) | Quién solicitó la dispersión: el identificador de un miembro o el de un token de API. |
| `items[].requestedByKind` | string | El tipo de actor que es `requestedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `items[].status` | string | En qué estado está la dispersión. `requested`: en espera de un lote, con su monto ya fuera de la billetera; `cancelled`: cancelada antes de entrar en un lote, con su monto devuelto; `batched`: en un lote de cuyo archivo el banco simulado todavía no ha acusado recibo; `sent`: en un lote del que el banco simulado acusó recibo, en espera de su respuesta; `paid`: pagada por el banco simulado; `rejected`: rechazada por el banco simulado, con su monto devuelto; `returned`: devuelta por el banco simulado después de pagarla, con su monto devuelto. |
| `items[].steps` | object[] | Los pasos de la dispersión, primero el más antiguo: `requested`, luego `cancelled`, o `batched` y `sent`, luego `paid` o `rejected`, y `returned` después de `paid`. |
| `items[].steps[].at` | string (date-time) | Cuándo ocurrió el paso. |
| `items[].steps[].batchId` | string (uuid) | El identificador del lote de la dispersión, en `batched` y `sent`; si no, null. |
| `items[].steps[].batchNumber` | integer (int32) | El número del lote de la dispersión en la organización, en `batched` y `sent`; si no, null. |
| `items[].steps[].by` | string (uuid) | Quién dio el paso: en `requested` y `cancelled`, quien solicitó o canceló la dispersión; en `paid`, `rejected` y `returned`, el UUID nulo, el del sistema; null en `batched` y `sent`. |
| `items[].steps[].byKind` | string | El tipo de actor que es `by`; null cuando `by` lo es. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor, por lo que respondió el banco simulado. |
| `items[].steps[].creditedTo` | string | Adónde volvió el monto, en `cancelled`, `rejected` y `returned`; null en los demás pasos. `wallet`: a la billetera de la dispersión; `payouts_to_return`: a dispersiones por devolver (2700), porque la billetera estaba cerrada. |
| `items[].steps[].entryId` | string (uuid) | El identificador del asiento que el paso registró; null en `batched` y `sent`, que no mueven dinero. |
| `items[].steps[].reason` | string | El motivo del banco simulado, en `rejected` y `returned`; null en los demás pasos. `AC01`: número de cuenta incorrecto; `AC04`: cuenta cerrada; `AC06`: cuenta bloqueada; `AM04`: fondos insuficientes; `RC01`: identificador del banco incorrecto; `MS03`: motivo no especificado, que el libro mayor también guarda para cualquier otro código o para ninguno. |
| `items[].steps[].step` | string | El paso. `requested`: se solicitó la dispersión y su monto salió de la billetera; `cancelled`: se canceló antes de entrar en un lote, y su monto volvió; `batched`: un corte la puso en un lote; `sent`: el banco simulado acusó recibo del archivo del lote; `paid`: el banco simulado la pagó; `rejected`: el banco simulado la rechazó, y su monto volvió; `returned`: el banco simulado la devolvió después de pagarla, y su monto volvió. |
| `items[].waitingReturn` | object | Una devolución del banco simulado que espera a que se registre el pago de la dispersión, porque el reporte del banco sobre el pago no ha llegado; null cuando no espera ninguna. Solo una dispersión leída por separado la lleva. |
| `items[].waitingReturn.reason` | string | El motivo del banco simulado para la devolución. `AC01`: número de cuenta incorrecto; `AC04`: cuenta cerrada; `AC06`: cuenta bloqueada; `AM04`: fondos insuficientes; `RC01`: identificador del banco incorrecto; `MS03`: motivo no especificado, que el libro mayor también guarda para cualquier otro código o para ninguno. |
| `items[].waitingReturn.receivedAt` | string (date-time) | Cuándo el libro mayor dejó aparte la devolución para que espere el pago. |
| `items[].wallet` | object | La billetera de la que salió el monto de la dispersión, tal como está ahora. |
| `items[].wallet.accountCode` | string | El código de la cuenta de la billetera en el plan de cuentas. |
| `items[].wallet.accountId` | string (uuid) | El identificador de la cuenta de la billetera en el libro mayor. |
| `items[].wallet.holderName` | string | El nombre del titular de la billetera. |
| `items[].wallet.id` | string (uuid) | El identificador de la billetera. |
| `nextCursor` | string | El cursor de la página siguiente, que se envía de vuelta como `cursor`; null en la última página. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payouts?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000073",
      "status": "cancelled",
      "amount": 3000000,
      "currency": "COP",
      "wallet": {
        "id": "019ae000-0000-7000-8000-000000000043",
        "holderName": "Café Demo Manila",
        "accountId": "019ae000-0000-7000-8000-000000000034",
        "accountCode": "2200.0000002"
      },
      "destination": {
        "id": "019ae000-0000-7000-8000-000000000074",
        "walletId": "019ae000-0000-7000-8000-000000000043",
        "bankCode": "9001",
        "bankName": "Banco Simulado Uno",
        "accountType": "savings",
        "accountNumber": "****4242",
        "holder": {
          "name": "Café Demo Manila",
          "documentType": "nit",
          "documentNumber": "****33-2"
        },
        "status": "active",
        "createdAt": "2026-12-02T15:15:50Z",
        "createdBy": "019ae000-0000-7000-8000-000000000003",
        "createdByKind": "token",
        "deactivatedAt": null,
        "deactivatedBy": null,
        "deactivatedByKind": null
      },
      "reason": null,
      "creditedTo": "wallet",
      "requestedAt": "2026-12-02T15:15:55Z",
      "requestedBy": "019ae000-0000-7000-8000-000000000003",
      "requestedByKind": "token",
      "batchId": null,
      "batchNumber": null,
      "batchPosition": null,
      "steps": [
        {
          "step": "requested",
          "at": "2026-12-02T15:15:55Z",
          "entryId": "019ae000-0000-7000-8000-000000000075",
          "reason": null,
          "creditedTo": null,
          "by": "019ae000-0000-7000-8000-000000000003",
          "byKind": "token",
          "batchId": null,
          "batchNumber": null
        },
        {
          "step": "cancelled",
          "at": "2026-12-02T15:16:00Z",
          "entryId": "019ae000-0000-7000-8000-000000000076",
          "reason": null,
          "creditedTo": "wallet",
          "by": "019ae000-0000-7000-8000-000000000003",
          "byKind": "token",
          "batchId": null,
          "batchNumber": null
        }
      ],
      "bankAnswers": [],
      "waitingReturn": null
    },
    {
      "id": "019ae000-0000-7000-8000-000000000077",
      "status": "paid",
      "amount": 25000000,
      "currency": "COP",
      "wallet": {
        "id": "019ae000-0000-7000-8000-000000000043",
        "holderName": "Café Demo Manila",
        "accountId": "019ae000-0000-7000-8000-000000000034",
        "accountCode": "2200.0000002"
      },
      "destination": {
        "id": "019ae000-0000-7000-8000-000000000074",
        "walletId": "019ae000-0000-7000-8000-000000000043",
        "bankCode": "9001",
        "bankName": "Banco Simulado Uno",
        "accountType": "savings",
        "accountNumber": "****4242",
        "holder": {
          "name": "Café Demo Manila",
          "documentType": "nit",
          "documentNumber": "****33-2"
        },
        "status": "active",
        "createdAt": "2026-12-02T15:15:50Z",
        "createdBy": "019ae000-0000-7000-8000-000000000003",
        "createdByKind": "token",
        "deactivatedAt": null,
        "deactivatedBy": null,
        "deactivatedByKind": null
      },
      "reason": null,
      "creditedTo": null,
      "requestedAt": "2026-12-02T15:15:55Z",
      "requestedBy": "019ae000-0000-7000-8000-000000000003",
      "requestedByKind": "token",
      "batchId": "019ae000-0000-7000-8000-000000000078",
      "batchNumber": 2,
      "batchPosition": 2,
      "steps": [
        {
          "step": "requested",
          "at": "2026-12-02T15:15:55Z",
          "entryId": "019ae000-0000-7000-8000-000000000079",
          "reason": null,
          "creditedTo": null,
          "by": "019ae000-0000-7000-8000-000000000003",
          "byKind": "token",
          "batchId": null,
          "batchNumber": null
        },
        {
          "step": "batched",
          "at": "2026-12-02T15:16:10Z",
          "entryId": null,
          "reason": null,
          "creditedTo": null,
          "by": null,
          "byKind": null,
          "batchId": "019ae000-0000-7000-8000-000000000078",
          "batchNumber": 2
        },
        {
          "step": "sent",
          "at": "2026-12-02T15:16:10Z",
          "entryId": null,
          "reason": null,
          "creditedTo": null,
          "by": null,
          "byKind": null,
          "batchId": "019ae000-0000-7000-8000-000000000078",
          "batchNumber": 2
        }
      ],
      "bankAnswers": [],
      "waitingReturn": null
    }
  ],
  "nextCursor": "EXAMPLE-cursor-5"
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/payouts.json) las trae enteras.

## `POST /api/v1/payouts`

**Solicita una dispersión de una billetera a una cuenta bancaria**

Saca de inmediato el monto de una billetera activa en COP, para pagarlo a una de las cuentas de destino activas de la billetera. Un asiento de tipo `payout_request` lo mueve de la billetera a dispersiones en tránsito (2300), así que la billetera debe tenerlo disponible: lo que aparta una reserva, incluida la del plazo de liberación, no cuenta. Luego la dispersión espera un lote y la respuesta del banco simulado; no se cobra comisión. Responde 201 con la dispersión solicitada.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `payouts.request`; una sesión o un token de API | obligatorio | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string, obligatorio | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. Obligatoria: una solicitud sin ella se responde con 400 idempotency-key-required. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `amount` | integer (int64), obligatorio | El monto que se dispersa, en la unidad menor de su moneda: de 100.000 a 5.000.000.000 (de COP 1.000 a COP 50.000.000), salvo que se configure de otra forma. |
| `destinationId` | string (uuid), obligatorio | El identificador de la cuenta de destino a la que se paga: una cuenta de destino activa de la misma billetera. |
| `walletId` | string (uuid), obligatorio | El identificador de la billetera de la que la dispersión toma su monto: una billetera activa en COP. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `amount` | integer (int64) | El monto de la dispersión, en la unidad menor de su moneda. |
| `bankAnswers` | object[] | Lo que dijeron los archivos del banco simulado sobre la dispersión, primero lo más antiguo. Solo una dispersión leída por separado, con `GET /api/v1/payouts/{payoutId}` o con su cancelación, lo lleva; en cualquier otro lugar, la lista está vacía. |
| `bankAnswers[].answer` | string | Lo que dijo el banco simulado. `paid`: pagó la dispersión; `rejected`: la rechazó; `returned`: la devolvió después de pagarla. |
| `bankAnswers[].outcome` | string | Lo que hizo la respuesta. `applied`: hizo avanzar la dispersión un paso; `repeated`: la dispersión ya tenía esa respuesta, y nada cambió; `contradictory`: contradice cómo terminó la dispersión, y nada cambió; `waiting`: una devolución de una dispersión que el libro mayor todavía no ha visto pagada; el libro mayor la aplica una vez que se registra el pago, y esta respuesta sigue diciendo `waiting`. |
| `bankAnswers[].reason` | string | El motivo del banco simulado para un rechazo o una devolución; null para `paid`. `AC01`: número de cuenta incorrecto; `AC04`: cuenta cerrada; `AC06`: cuenta bloqueada; `AM04`: fondos insuficientes; `RC01`: identificador del banco incorrecto; `MS03`: motivo no especificado, que el libro mayor también guarda para cualquier otro código o para ninguno. |
| `bankAnswers[].recordedAt` | string (date-time) | Cuándo el libro mayor registró la respuesta. |
| `batchId` | string (uuid) | El identificador del lote de la dispersión; null hasta que un corte toma la dispersión, y en una cancelada. |
| `batchNumber` | integer (int32) | El número del lote de la dispersión en la organización; null hasta que un corte toma la dispersión, y en una cancelada. |
| `batchPosition` | integer (int32) | La posición de la dispersión en el archivo de su lote, desde 1; null hasta que un corte toma la dispersión, y en una cancelada. |
| `creditedTo` | string | Adónde volvió el monto, en una dispersión cancelada, rechazada o devuelta; si no, null. `wallet`: a la billetera de la dispersión; `payouts_to_return`: a dispersiones por devolver (2700), porque la billetera estaba cerrada. |
| `currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `destination` | object | La cuenta bancaria a la que va la dispersión, tal como está ahora. |
| `destination.accountNumber` | string | El número de la cuenta, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). Solo el archivo del lote lo lleva completo. |
| `destination.accountType` | string | El tipo de cuenta bancaria. `savings`: una cuenta de ahorros; `checking`: una cuenta corriente. |
| `destination.bankCode` | string | El código del banco de la cuenta de destino: cuatro dígitos. |
| `destination.bankName` | string | El nombre del banco, tal como lo dio el directorio del banco simulado cuando se agregó la cuenta de destino; null cuando el directorio no listaba `bankCode`, y entonces el banco simulado rechaza las dispersiones a ella con `RC01`. |
| `destination.createdAt` | string (date-time) | Cuándo se creó la cuenta de destino. |
| `destination.createdBy` | string (uuid) | Quién agregó la cuenta de destino: el identificador de un miembro o el de un token de API. |
| `destination.createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `destination.deactivatedAt` | string (date-time) | Cuándo se desactivó la cuenta de destino; null mientras está activa. |
| `destination.deactivatedBy` | string (uuid) | Quién desactivó la cuenta de destino: el identificador de un miembro o el de un token de API; null mientras está activa. |
| `destination.deactivatedByKind` | string | El tipo de actor que es `deactivatedBy`; null mientras la cuenta de destino está activa. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `destination.holder` | object | El titular de la cuenta: el titular de la billetera cuando se agregó la cuenta de destino. |
| `destination.holder.documentNumber` | string | El número del documento, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). |
| `destination.holder.documentType` | string | El tipo de documento. `cc`: cédula de ciudadanía; `ce`: cédula de extranjería; `nit`: número de identificación tributaria, con su dígito de verificación; `pp`: pasaporte. |
| `destination.holder.name` | string | El nombre del titular, tal como lo tenía la billetera cuando se agregó la cuenta de destino. |
| `destination.id` | string (uuid) | El identificador de la cuenta de destino. |
| `destination.status` | string | En qué estado está la cuenta de destino. `active`: recibe dispersiones; `inactive`: desactivada, no recibe dispersiones nuevas. |
| `destination.walletId` | string (uuid) | El identificador de la billetera de la cuenta de destino. |
| `id` | string (uuid) | El identificador de la dispersión. |
| `reason` | string | El motivo del banco simulado, en una dispersión rechazada o devuelta; si no, null. `AC01`: número de cuenta incorrecto; `AC04`: cuenta cerrada; `AC06`: cuenta bloqueada; `AM04`: fondos insuficientes; `RC01`: identificador del banco incorrecto; `MS03`: motivo no especificado, que el libro mayor también guarda para cualquier otro código o para ninguno. |
| `requestedAt` | string (date-time) | Cuándo se solicitó la dispersión. |
| `requestedBy` | string (uuid) | Quién solicitó la dispersión: el identificador de un miembro o el de un token de API. |
| `requestedByKind` | string | El tipo de actor que es `requestedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `status` | string | En qué estado está la dispersión. `requested`: en espera de un lote, con su monto ya fuera de la billetera; `cancelled`: cancelada antes de entrar en un lote, con su monto devuelto; `batched`: en un lote de cuyo archivo el banco simulado todavía no ha acusado recibo; `sent`: en un lote del que el banco simulado acusó recibo, en espera de su respuesta; `paid`: pagada por el banco simulado; `rejected`: rechazada por el banco simulado, con su monto devuelto; `returned`: devuelta por el banco simulado después de pagarla, con su monto devuelto. |
| `steps` | object[] | Los pasos de la dispersión, primero el más antiguo: `requested`, luego `cancelled`, o `batched` y `sent`, luego `paid` o `rejected`, y `returned` después de `paid`. |
| `steps[].at` | string (date-time) | Cuándo ocurrió el paso. |
| `steps[].batchId` | string (uuid) | El identificador del lote de la dispersión, en `batched` y `sent`; si no, null. |
| `steps[].batchNumber` | integer (int32) | El número del lote de la dispersión en la organización, en `batched` y `sent`; si no, null. |
| `steps[].by` | string (uuid) | Quién dio el paso: en `requested` y `cancelled`, quien solicitó o canceló la dispersión; en `paid`, `rejected` y `returned`, el UUID nulo, el del sistema; null en `batched` y `sent`. |
| `steps[].byKind` | string | El tipo de actor que es `by`; null cuando `by` lo es. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor, por lo que respondió el banco simulado. |
| `steps[].creditedTo` | string | Adónde volvió el monto, en `cancelled`, `rejected` y `returned`; null en los demás pasos. `wallet`: a la billetera de la dispersión; `payouts_to_return`: a dispersiones por devolver (2700), porque la billetera estaba cerrada. |
| `steps[].entryId` | string (uuid) | El identificador del asiento que el paso registró; null en `batched` y `sent`, que no mueven dinero. |
| `steps[].reason` | string | El motivo del banco simulado, en `rejected` y `returned`; null en los demás pasos. `AC01`: número de cuenta incorrecto; `AC04`: cuenta cerrada; `AC06`: cuenta bloqueada; `AM04`: fondos insuficientes; `RC01`: identificador del banco incorrecto; `MS03`: motivo no especificado, que el libro mayor también guarda para cualquier otro código o para ninguno. |
| `steps[].step` | string | El paso. `requested`: se solicitó la dispersión y su monto salió de la billetera; `cancelled`: se canceló antes de entrar en un lote, y su monto volvió; `batched`: un corte la puso en un lote; `sent`: el banco simulado acusó recibo del archivo del lote; `paid`: el banco simulado la pagó; `rejected`: el banco simulado la rechazó, y su monto volvió; `returned`: el banco simulado la devolvió después de pagarla, y su monto volvió. |
| `waitingReturn` | object | Una devolución del banco simulado que espera a que se registre el pago de la dispersión, porque el reporte del banco sobre el pago no ha llegado; null cuando no espera ninguna. Solo una dispersión leída por separado la lleva. |
| `waitingReturn.reason` | string | El motivo del banco simulado para la devolución. `AC01`: número de cuenta incorrecto; `AC04`: cuenta cerrada; `AC06`: cuenta bloqueada; `AM04`: fondos insuficientes; `RC01`: identificador del banco incorrecto; `MS03`: motivo no especificado, que el libro mayor también guarda para cualquier otro código o para ninguno. |
| `waitingReturn.receivedAt` | string (date-time) | Cuándo el libro mayor dejó aparte la devolución para que espere el pago. |
| `wallet` | object | La billetera de la que salió el monto de la dispersión, tal como está ahora. |
| `wallet.accountCode` | string | El código de la cuenta de la billetera en el plan de cuentas. |
| `wallet.accountId` | string (uuid) | El identificador de la cuenta de la billetera en el libro mayor. |
| `wallet.holderName` | string | El nombre del titular de la billetera. |
| `wallet.id` | string (uuid) | El identificador de la billetera. |

**Errores**

Propios: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`payout-destination-not-found`](../problems.md#payout-destination-not-found) (404), [`payout-amount-out-of-range`](../problems.md#payout-amount-out-of-range) (422), [`wallet-takes-no-payouts`](../problems.md#wallet-takes-no-payouts) (422), [`payout-destination-inactive`](../problems.md#payout-destination-inactive) (422), [`account-closed`](../problems.md#account-closed) (422), [`insufficient-funds`](../problems.md#insufficient-funds) (422), [`amount-out-of-range`](../problems.md#amount-out-of-range) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave obligatoria.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-payout-0001' -H 'Content-Type: application/json' "$API/payouts" \
  --data-binary @- <<'JSON'
{
  "walletId": "019ae000-0000-7000-8000-000000000043",
  "destinationId": "019ae000-0000-7000-8000-000000000074",
  "amount": 25000000
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000077",
  "status": "requested",
  "amount": 25000000,
  "currency": "COP",
  "wallet": {
    "id": "019ae000-0000-7000-8000-000000000043",
    "holderName": "Café Demo Manila",
    "accountId": "019ae000-0000-7000-8000-000000000034",
    "accountCode": "2200.0000002"
  },
  "destination": {
    "id": "019ae000-0000-7000-8000-000000000074",
    "walletId": "019ae000-0000-7000-8000-000000000043",
    "bankCode": "9001",
    "bankName": "Banco Simulado Uno",
    "accountType": "savings",
    "accountNumber": "****4242",
    "holder": {
      "name": "Café Demo Manila",
      "documentType": "nit",
      "documentNumber": "****33-2"
    },
    "status": "active",
    "createdAt": "2026-12-02T15:15:50Z",
    "createdBy": "019ae000-0000-7000-8000-000000000003",
    "createdByKind": "token",
    "deactivatedAt": null,
    "deactivatedBy": null,
    "deactivatedByKind": null
  },
  "reason": null,
  "creditedTo": null,
  "requestedAt": "2026-12-02T15:15:55Z",
  "requestedBy": "019ae000-0000-7000-8000-000000000003",
  "requestedByKind": "token",
  "batchId": null,
  "batchNumber": null,
  "batchPosition": null,
  "steps": [
    {
      "step": "requested",
      "at": "2026-12-02T15:15:55Z",
      "entryId": "019ae000-0000-7000-8000-000000000079",
      "reason": null,
      "creditedTo": null,
      "by": "019ae000-0000-7000-8000-000000000003",
      "byKind": "token",
      "batchId": null,
      "batchNumber": null
    }
  ],
  "bankAnswers": [],
  "waitingReturn": null
}
```

## `GET /api/v1/payouts/banks`

**Lista los bancos a los que paga el banco simulado**

Lee el directorio de bancos del banco simulado: los códigos que puede tener el banco de una cuenta de destino, cada uno con su nombre. Una organización que todavía no es participante del riel simulado de pagos inmediatos se inscribe primero: el banco simulado conoce a una organización por su participante.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `payouts.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Los bancos a los que paga el banco simulado, por código. |
| `items[].code` | string | El código del banco: cuatro dígitos. |
| `items[].name` | string | El nombre del banco en el directorio del banco simulado. |

**Errores**

Propios: [`rail-unavailable`](../problems.md#rail-unavailable) (503), [`bank-unavailable`](../problems.md#bank-unavailable) (503); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payouts/banks"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "code": "9001",
      "name": "Banco Simulado Uno"
    },
    {
      "code": "9002",
      "name": "Banco Simulado Dos"
    },
    {
      "code": "9003",
      "name": "Cooperativa Simulada Tres"
    }
  ]
}
```

## `GET /api/v1/payouts/batches`

**Lista los lotes de dispersiones de la organización**

Lee los lotes de dispersiones de la organización, cada uno con su conteo, su suma de control, los detalles de su archivo y cómo va su envío al banco simulado.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `payouts.view`; una sesión o un token de API | no se lee | por cursor |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `status` | consulta | string | Solo los lotes en este estado. `closed`: cortado, con su archivo todavía sin acuse de recibo del banco simulado; `sent`: el banco simulado acusó recibo de su archivo; `answered`: cada dispersión del lote tiene la respuesta del banco simulado. |
| `cursor` | consulta | string | El `nextCursor` de la página anterior; se omite para la primera página. |
| `limit` | consulta | integer (int32) | El tamaño de la página, de 1 a 200; 50 si se omite. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Los lotes de la página, primero el más reciente. |
| `items[].answeredAt` | string (date-time) | Cuándo cada dispersión del lote tuvo la respuesta del banco simulado; null hasta entonces. |
| `items[].bankFileId` | string | El identificador que el banco simulado le dio al archivo cuando acusó recibo de él; null mientras el lote está en `closed`. |
| `items[].closedAt` | string (date-time) | Cuándo se cortó el lote. |
| `items[].closedBy` | string (uuid) | Quién cortó el lote: para un corte a mano, el identificador de un miembro o el de un token de API; para uno programado, el UUID nulo, el del sistema. |
| `items[].closedByKind` | string | El tipo de actor que es `closedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor, en el corte programado. |
| `items[].controlSum` | integer (int64) | Lo que suman las dispersiones del lote, en la unidad menor de su moneda. |
| `items[].currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `items[].cutoff` | string | Cómo se cortó el lote. `scheduled`: por el libro mayor en el corte programado, de lunes a viernes a las 15:00 en la zona horaria America/Bogota, salvo que se configure de otra forma; `manual`: por `POST /api/v1/payouts/batches`. |
| `items[].file` | object | El archivo del lote, generado una sola vez cuando se cortó el lote; nunca cambia. |
| `items[].file.messageId` | string | El identificador del mensaje en el archivo: el identificador del lote sin guiones. |
| `items[].file.name` | string | El nombre del archivo: `payouts-`, el número del lote completado con ceros hasta seis dígitos, un guion, el día del corte en la zona horaria America/Bogota como YYYYMMDD, y `.xml`. |
| `items[].file.sha256` | string | El SHA-256 del archivo, en hexadecimal en minúsculas. |
| `items[].file.size` | integer (int32) | El tamaño del archivo, en bytes. |
| `items[].file.type` | string | El tipo de mensaje del archivo: siempre `pain.001.001.09`. |
| `items[].id` | string (uuid) | El identificador del lote. |
| `items[].lastAttemptAt` | string (date-time) | Cuándo intentó el libro mayor enviar el archivo por última vez; null antes del primer intento. |
| `items[].lastError` | string | Por qué falló el último intento de enviar el archivo; null salvo que haya fallado. Empieza por `refused` (el banco simulado rechazó el archivo), `no_answer` (no llegó ninguna respuesta utilizable) o `failed` (el libro mayor no pudo enviarlo), luego dos puntos y un detalle; 300 caracteres como mucho. |
| `items[].number` | integer (int32) | El número del lote en la organización: 1 para su primer lote, y uno más por cada lote siguiente. |
| `items[].payoutCount` | integer (int32) | Cuántas dispersiones tiene el lote: de 1 al tamaño del lote, 500 salvo que se configure de otra forma. |
| `items[].sendAttempts` | integer (int32) | Cuántas veces ha intentado el libro mayor enviar el archivo, incluido el intento del que el banco simulado acusó recibo. |
| `items[].sentAt` | string (date-time) | Cuándo el banco simulado acusó recibo del archivo del lote; null mientras está en `closed`. |
| `items[].status` | string | En qué estado está el lote. `closed`: cortado, con su archivo generado y todavía sin acuse de recibo del banco simulado; `sent`: el banco simulado acusó recibo de su archivo; `answered`: cada dispersión del lote tiene la respuesta del banco simulado. |
| `items[].statusQueries` | integer (int32) | Cuántas veces le ha preguntado el libro mayor al banco simulado en qué estado está el lote. Pregunta por un lote en `sent` desde 1 minuto después de enviarlo, y no más de una vez cada 30 segundos, salvo que se configure de otra forma. |
| `nextCursor` | string | El cursor de la página siguiente, que se envía de vuelta como `cursor`; null en la última página. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payouts/batches?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000078",
      "number": 2,
      "status": "answered",
      "cutoff": "manual",
      "closedAt": "2026-12-02T15:16:10Z",
      "closedBy": "019ae000-0000-7000-8000-000000000003",
      "closedByKind": "token",
      "payoutCount": 2,
      "controlSum": 37000000,
      "currency": "COP",
      "file": {
        "name": "payouts-000002-20261209.xml",
        "type": "pain.001.001.09",
        "messageId": "0001dddddddddddddddddddddddddddd",
        "sha256": "0001eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
        "size": 2017
      },
      "sentAt": "2026-12-02T15:16:10Z",
      "bankFileId": "019ae000-0000-7000-8000-000000000081",
      "sendAttempts": 1,
      "lastAttemptAt": "2026-12-02T15:16:10Z",
      "lastError": null,
      "statusQueries": 0,
      "answeredAt": "2026-12-02T15:16:10Z"
    },
    {
      "id": "019ae000-0000-7000-8000-000000000082",
      "number": 1,
      "status": "answered",
      "cutoff": "manual",
      "closedAt": "2026-12-02T15:05:00Z",
      "closedBy": "019ac7a0-0000-7000-8000-000000000101",
      "closedByKind": "person",
      "payoutCount": 3,
      "controlSum": 85000000,
      "currency": "COP",
      "file": {
        "name": "payouts-000001-20261209.xml",
        "type": "pain.001.001.09",
        "messageId": "0002dddddddddddddddddddddddddddd",
        "sha256": "0002eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
        "size": 2573
      },
      "sentAt": "2026-12-02T15:05:00Z",
      "bankFileId": "019ae000-0000-7000-8000-000000000083",
      "sendAttempts": 1,
      "lastAttemptAt": "2026-12-02T15:05:00Z",
      "lastError": null,
      "statusQueries": 0,
      "answeredAt": "2026-12-02T15:05:00Z"
    }
  ],
  "nextCursor": null
}
```

## `POST /api/v1/payouts/batches`

**Corta ahora en lotes las dispersiones solicitadas, antes del corte programado**

Pone las dispersiones solicitadas de la organización, tal como las encuentra el corte, en orden de llegada, en un lote, o en varios de 500 dispersiones como mucho cada uno, salvo que se configure de otra forma. Cada lote toma el número siguiente de la organización y un archivo generado una sola vez, un mensaje pain.001.001.09 que el libro mayor le envía después al banco simulado; una dispersión solicitada después de que el corte las lee espera el próximo corte. Una organización que todavía no es participante del riel simulado de pagos inmediatos se inscribe primero, aunque no espere ninguna dispersión. Responde 201 con los lotes armados, o 200 con una lista vacía cuando no armó ninguno: no esperaba ninguna dispersión, o cada una se canceló o la tomó otro corte mientras tanto.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `payout.batches.close`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200` o `201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Los lotes que armó el corte, por número; vacío cuando no esperaba ninguna dispersión, o cada una se canceló o la tomó otro corte mientras tanto. |
| `items[].answeredAt` | string (date-time) | Cuándo cada dispersión del lote tuvo la respuesta del banco simulado; null hasta entonces. |
| `items[].bankFileId` | string | El identificador que el banco simulado le dio al archivo cuando acusó recibo de él; null mientras el lote está en `closed`. |
| `items[].closedAt` | string (date-time) | Cuándo se cortó el lote. |
| `items[].closedBy` | string (uuid) | Quién cortó el lote: para un corte a mano, el identificador de un miembro o el de un token de API; para uno programado, el UUID nulo, el del sistema. |
| `items[].closedByKind` | string | El tipo de actor que es `closedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor, en el corte programado. |
| `items[].controlSum` | integer (int64) | Lo que suman las dispersiones del lote, en la unidad menor de su moneda. |
| `items[].currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `items[].cutoff` | string | Cómo se cortó el lote. `scheduled`: por el libro mayor en el corte programado, de lunes a viernes a las 15:00 en la zona horaria America/Bogota, salvo que se configure de otra forma; `manual`: por `POST /api/v1/payouts/batches`. |
| `items[].file` | object | El archivo del lote, generado una sola vez cuando se cortó el lote; nunca cambia. |
| `items[].file.messageId` | string | El identificador del mensaje en el archivo: el identificador del lote sin guiones. |
| `items[].file.name` | string | El nombre del archivo: `payouts-`, el número del lote completado con ceros hasta seis dígitos, un guion, el día del corte en la zona horaria America/Bogota como YYYYMMDD, y `.xml`. |
| `items[].file.sha256` | string | El SHA-256 del archivo, en hexadecimal en minúsculas. |
| `items[].file.size` | integer (int32) | El tamaño del archivo, en bytes. |
| `items[].file.type` | string | El tipo de mensaje del archivo: siempre `pain.001.001.09`. |
| `items[].id` | string (uuid) | El identificador del lote. |
| `items[].lastAttemptAt` | string (date-time) | Cuándo intentó el libro mayor enviar el archivo por última vez; null antes del primer intento. |
| `items[].lastError` | string | Por qué falló el último intento de enviar el archivo; null salvo que haya fallado. Empieza por `refused` (el banco simulado rechazó el archivo), `no_answer` (no llegó ninguna respuesta utilizable) o `failed` (el libro mayor no pudo enviarlo), luego dos puntos y un detalle; 300 caracteres como mucho. |
| `items[].number` | integer (int32) | El número del lote en la organización: 1 para su primer lote, y uno más por cada lote siguiente. |
| `items[].payoutCount` | integer (int32) | Cuántas dispersiones tiene el lote: de 1 al tamaño del lote, 500 salvo que se configure de otra forma. |
| `items[].sendAttempts` | integer (int32) | Cuántas veces ha intentado el libro mayor enviar el archivo, incluido el intento del que el banco simulado acusó recibo. |
| `items[].sentAt` | string (date-time) | Cuándo el banco simulado acusó recibo del archivo del lote; null mientras está en `closed`. |
| `items[].status` | string | En qué estado está el lote. `closed`: cortado, con su archivo generado y todavía sin acuse de recibo del banco simulado; `sent`: el banco simulado acusó recibo de su archivo; `answered`: cada dispersión del lote tiene la respuesta del banco simulado. |
| `items[].statusQueries` | integer (int32) | Cuántas veces le ha preguntado el libro mayor al banco simulado en qué estado está el lote. Pregunta por un lote en `sent` desde 1 minuto después de enviarlo, y no más de una vez cada 30 segundos, salvo que se configure de otra forma. |

**Errores**

Propios: [`rail-unavailable`](../problems.md#rail-unavailable) (503); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/payouts/batches"
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000078",
      "number": 2,
      "status": "closed",
      "cutoff": "manual",
      "closedAt": "2026-12-02T15:16:10Z",
      "closedBy": "019ae000-0000-7000-8000-000000000003",
      "closedByKind": "token",
      "payoutCount": 2,
      "controlSum": 37000000,
      "currency": "COP",
      "file": {
        "name": "payouts-000002-20261209.xml",
        "type": "pain.001.001.09",
        "messageId": "0001dddddddddddddddddddddddddddd",
        "sha256": "0001eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
        "size": 2017
      },
      "sentAt": null,
      "bankFileId": null,
      "sendAttempts": 0,
      "lastAttemptAt": null,
      "lastError": null,
      "statusQueries": 0,
      "answeredAt": null
    }
  ]
}
```

## `GET /api/v1/payouts/batches/{batchId}`

**Lee un lote de dispersiones con sus dispersiones**

Lee un lote de dispersiones de la organización con sus dispersiones, en el orden de su archivo, y los archivos del banco simulado que las respondieron. Las dispersiones no llevan respuestas del banco simulado: lee una dispersión por separado para verlas.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `payouts.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `batchId` | ruta | string (uuid), obligatorio | El identificador del lote. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `bankFiles` | object[] | Los archivos del banco simulado que respondieron las dispersiones del lote, en el orden en que el banco simulado los publicó; vacío hasta que se registra la primera respuesta. |
| `bankFiles[].appliedAt` | string (date-time) | Cuándo el libro mayor terminó con el archivo; null mientras está en `received`. |
| `bankFiles[].bankFileId` | string | El identificador que el banco simulado le dio al archivo. |
| `bankFiles[].id` | string (uuid) | El identificador del archivo en el libro mayor. |
| `bankFiles[].messageId` | string | El identificador del mensaje, tal como lo escribió el banco simulado; dos archivos con el mismo son copias de un mismo mensaje. |
| `bankFiles[].receivedAt` | string (date-time) | Cuándo el libro mayor tomó el archivo de la bandeja de salida del banco simulado. |
| `bankFiles[].sequence` | integer (int64) | La posición del archivo en la bandeja de salida de la organización en el banco simulado, desde 1. |
| `bankFiles[].sha256` | string | El SHA-256 del archivo, en hexadecimal en minúsculas. |
| `bankFiles[].status` | string | Lo que hizo el libro mayor con el archivo. `received`: guardado, con algunas de sus transacciones todavía sin registrar; `applied`: cada una de sus transacciones registrada; `repeated`: una copia de un mensaje que el libro mayor ya había aplicado, sin efecto. |
| `bankFiles[].type` | string | El tipo de mensaje del archivo. `pain.002.001.10`: un reporte de estado, que paga o rechaza las dispersiones de un lote; `camt.054.001.08`: un aviso de dispersiones devueltas después de que se pagaron. |
| `batch` | object | El lote. |
| `batch.answeredAt` | string (date-time) | Cuándo cada dispersión del lote tuvo la respuesta del banco simulado; null hasta entonces. |
| `batch.bankFileId` | string | El identificador que el banco simulado le dio al archivo cuando acusó recibo de él; null mientras el lote está en `closed`. |
| `batch.closedAt` | string (date-time) | Cuándo se cortó el lote. |
| `batch.closedBy` | string (uuid) | Quién cortó el lote: para un corte a mano, el identificador de un miembro o el de un token de API; para uno programado, el UUID nulo, el del sistema. |
| `batch.closedByKind` | string | El tipo de actor que es `closedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor, en el corte programado. |
| `batch.controlSum` | integer (int64) | Lo que suman las dispersiones del lote, en la unidad menor de su moneda. |
| `batch.currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `batch.cutoff` | string | Cómo se cortó el lote. `scheduled`: por el libro mayor en el corte programado, de lunes a viernes a las 15:00 en la zona horaria America/Bogota, salvo que se configure de otra forma; `manual`: por `POST /api/v1/payouts/batches`. |
| `batch.file` | object | El archivo del lote, generado una sola vez cuando se cortó el lote; nunca cambia. |
| `batch.file.messageId` | string | El identificador del mensaje en el archivo: el identificador del lote sin guiones. |
| `batch.file.name` | string | El nombre del archivo: `payouts-`, el número del lote completado con ceros hasta seis dígitos, un guion, el día del corte en la zona horaria America/Bogota como YYYYMMDD, y `.xml`. |
| `batch.file.sha256` | string | El SHA-256 del archivo, en hexadecimal en minúsculas. |
| `batch.file.size` | integer (int32) | El tamaño del archivo, en bytes. |
| `batch.file.type` | string | El tipo de mensaje del archivo: siempre `pain.001.001.09`. |
| `batch.id` | string (uuid) | El identificador del lote. |
| `batch.lastAttemptAt` | string (date-time) | Cuándo intentó el libro mayor enviar el archivo por última vez; null antes del primer intento. |
| `batch.lastError` | string | Por qué falló el último intento de enviar el archivo; null salvo que haya fallado. Empieza por `refused` (el banco simulado rechazó el archivo), `no_answer` (no llegó ninguna respuesta utilizable) o `failed` (el libro mayor no pudo enviarlo), luego dos puntos y un detalle; 300 caracteres como mucho. |
| `batch.number` | integer (int32) | El número del lote en la organización: 1 para su primer lote, y uno más por cada lote siguiente. |
| `batch.payoutCount` | integer (int32) | Cuántas dispersiones tiene el lote: de 1 al tamaño del lote, 500 salvo que se configure de otra forma. |
| `batch.sendAttempts` | integer (int32) | Cuántas veces ha intentado el libro mayor enviar el archivo, incluido el intento del que el banco simulado acusó recibo. |
| `batch.sentAt` | string (date-time) | Cuándo el banco simulado acusó recibo del archivo del lote; null mientras está en `closed`. |
| `batch.status` | string | En qué estado está el lote. `closed`: cortado, con su archivo generado y todavía sin acuse de recibo del banco simulado; `sent`: el banco simulado acusó recibo de su archivo; `answered`: cada dispersión del lote tiene la respuesta del banco simulado. |
| `batch.statusQueries` | integer (int32) | Cuántas veces le ha preguntado el libro mayor al banco simulado en qué estado está el lote. Pregunta por un lote en `sent` desde 1 minuto después de enviarlo, y no más de una vez cada 30 segundos, salvo que se configure de otra forma. |
| `payouts` | object[] | Las dispersiones del lote, en el orden de su archivo. No llevan respuestas del banco simulado: lee una dispersión por separado para verlas. |
| `payouts[].amount` | integer (int64) | El monto de la dispersión, en la unidad menor de su moneda. |
| `payouts[].bankAnswers` | object[] | Lo que dijeron los archivos del banco simulado sobre la dispersión, primero lo más antiguo. Solo una dispersión leída por separado, con `GET /api/v1/payouts/{payoutId}` o con su cancelación, lo lleva; en cualquier otro lugar, la lista está vacía. |
| `payouts[].bankAnswers[].answer` | string | Lo que dijo el banco simulado. `paid`: pagó la dispersión; `rejected`: la rechazó; `returned`: la devolvió después de pagarla. |
| `payouts[].bankAnswers[].outcome` | string | Lo que hizo la respuesta. `applied`: hizo avanzar la dispersión un paso; `repeated`: la dispersión ya tenía esa respuesta, y nada cambió; `contradictory`: contradice cómo terminó la dispersión, y nada cambió; `waiting`: una devolución de una dispersión que el libro mayor todavía no ha visto pagada; el libro mayor la aplica una vez que se registra el pago, y esta respuesta sigue diciendo `waiting`. |
| `payouts[].bankAnswers[].reason` | string | El motivo del banco simulado para un rechazo o una devolución; null para `paid`. `AC01`: número de cuenta incorrecto; `AC04`: cuenta cerrada; `AC06`: cuenta bloqueada; `AM04`: fondos insuficientes; `RC01`: identificador del banco incorrecto; `MS03`: motivo no especificado, que el libro mayor también guarda para cualquier otro código o para ninguno. |
| `payouts[].bankAnswers[].recordedAt` | string (date-time) | Cuándo el libro mayor registró la respuesta. |
| `payouts[].batchId` | string (uuid) | El identificador del lote de la dispersión; null hasta que un corte toma la dispersión, y en una cancelada. |
| `payouts[].batchNumber` | integer (int32) | El número del lote de la dispersión en la organización; null hasta que un corte toma la dispersión, y en una cancelada. |
| `payouts[].batchPosition` | integer (int32) | La posición de la dispersión en el archivo de su lote, desde 1; null hasta que un corte toma la dispersión, y en una cancelada. |
| `payouts[].creditedTo` | string | Adónde volvió el monto, en una dispersión cancelada, rechazada o devuelta; si no, null. `wallet`: a la billetera de la dispersión; `payouts_to_return`: a dispersiones por devolver (2700), porque la billetera estaba cerrada. |
| `payouts[].currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `payouts[].destination` | object | La cuenta bancaria a la que va la dispersión, tal como está ahora. |
| `payouts[].destination.accountNumber` | string | El número de la cuenta, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). Solo el archivo del lote lo lleva completo. |
| `payouts[].destination.accountType` | string | El tipo de cuenta bancaria. `savings`: una cuenta de ahorros; `checking`: una cuenta corriente. |
| `payouts[].destination.bankCode` | string | El código del banco de la cuenta de destino: cuatro dígitos. |
| `payouts[].destination.bankName` | string | El nombre del banco, tal como lo dio el directorio del banco simulado cuando se agregó la cuenta de destino; null cuando el directorio no listaba `bankCode`, y entonces el banco simulado rechaza las dispersiones a ella con `RC01`. |
| `payouts[].destination.createdAt` | string (date-time) | Cuándo se creó la cuenta de destino. |
| `payouts[].destination.createdBy` | string (uuid) | Quién agregó la cuenta de destino: el identificador de un miembro o el de un token de API. |
| `payouts[].destination.createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `payouts[].destination.deactivatedAt` | string (date-time) | Cuándo se desactivó la cuenta de destino; null mientras está activa. |
| `payouts[].destination.deactivatedBy` | string (uuid) | Quién desactivó la cuenta de destino: el identificador de un miembro o el de un token de API; null mientras está activa. |
| `payouts[].destination.deactivatedByKind` | string | El tipo de actor que es `deactivatedBy`; null mientras la cuenta de destino está activa. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `payouts[].destination.holder` | object | El titular de la cuenta: el titular de la billetera cuando se agregó la cuenta de destino. |
| `payouts[].destination.holder.documentNumber` | string | El número del documento, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). |
| `payouts[].destination.holder.documentType` | string | El tipo de documento. `cc`: cédula de ciudadanía; `ce`: cédula de extranjería; `nit`: número de identificación tributaria, con su dígito de verificación; `pp`: pasaporte. |
| `payouts[].destination.holder.name` | string | El nombre del titular, tal como lo tenía la billetera cuando se agregó la cuenta de destino. |
| `payouts[].destination.id` | string (uuid) | El identificador de la cuenta de destino. |
| `payouts[].destination.status` | string | En qué estado está la cuenta de destino. `active`: recibe dispersiones; `inactive`: desactivada, no recibe dispersiones nuevas. |
| `payouts[].destination.walletId` | string (uuid) | El identificador de la billetera de la cuenta de destino. |
| `payouts[].id` | string (uuid) | El identificador de la dispersión. |
| `payouts[].reason` | string | El motivo del banco simulado, en una dispersión rechazada o devuelta; si no, null. `AC01`: número de cuenta incorrecto; `AC04`: cuenta cerrada; `AC06`: cuenta bloqueada; `AM04`: fondos insuficientes; `RC01`: identificador del banco incorrecto; `MS03`: motivo no especificado, que el libro mayor también guarda para cualquier otro código o para ninguno. |
| `payouts[].requestedAt` | string (date-time) | Cuándo se solicitó la dispersión. |
| `payouts[].requestedBy` | string (uuid) | Quién solicitó la dispersión: el identificador de un miembro o el de un token de API. |
| `payouts[].requestedByKind` | string | El tipo de actor que es `requestedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `payouts[].status` | string | En qué estado está la dispersión. `requested`: en espera de un lote, con su monto ya fuera de la billetera; `cancelled`: cancelada antes de entrar en un lote, con su monto devuelto; `batched`: en un lote de cuyo archivo el banco simulado todavía no ha acusado recibo; `sent`: en un lote del que el banco simulado acusó recibo, en espera de su respuesta; `paid`: pagada por el banco simulado; `rejected`: rechazada por el banco simulado, con su monto devuelto; `returned`: devuelta por el banco simulado después de pagarla, con su monto devuelto. |
| `payouts[].steps` | object[] | Los pasos de la dispersión, primero el más antiguo: `requested`, luego `cancelled`, o `batched` y `sent`, luego `paid` o `rejected`, y `returned` después de `paid`. |
| `payouts[].steps[].at` | string (date-time) | Cuándo ocurrió el paso. |
| `payouts[].steps[].batchId` | string (uuid) | El identificador del lote de la dispersión, en `batched` y `sent`; si no, null. |
| `payouts[].steps[].batchNumber` | integer (int32) | El número del lote de la dispersión en la organización, en `batched` y `sent`; si no, null. |
| `payouts[].steps[].by` | string (uuid) | Quién dio el paso: en `requested` y `cancelled`, quien solicitó o canceló la dispersión; en `paid`, `rejected` y `returned`, el UUID nulo, el del sistema; null en `batched` y `sent`. |
| `payouts[].steps[].byKind` | string | El tipo de actor que es `by`; null cuando `by` lo es. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor, por lo que respondió el banco simulado. |
| `payouts[].steps[].creditedTo` | string | Adónde volvió el monto, en `cancelled`, `rejected` y `returned`; null en los demás pasos. `wallet`: a la billetera de la dispersión; `payouts_to_return`: a dispersiones por devolver (2700), porque la billetera estaba cerrada. |
| `payouts[].steps[].entryId` | string (uuid) | El identificador del asiento que el paso registró; null en `batched` y `sent`, que no mueven dinero. |
| `payouts[].steps[].reason` | string | El motivo del banco simulado, en `rejected` y `returned`; null en los demás pasos. `AC01`: número de cuenta incorrecto; `AC04`: cuenta cerrada; `AC06`: cuenta bloqueada; `AM04`: fondos insuficientes; `RC01`: identificador del banco incorrecto; `MS03`: motivo no especificado, que el libro mayor también guarda para cualquier otro código o para ninguno. |
| `payouts[].steps[].step` | string | El paso. `requested`: se solicitó la dispersión y su monto salió de la billetera; `cancelled`: se canceló antes de entrar en un lote, y su monto volvió; `batched`: un corte la puso en un lote; `sent`: el banco simulado acusó recibo del archivo del lote; `paid`: el banco simulado la pagó; `rejected`: el banco simulado la rechazó, y su monto volvió; `returned`: el banco simulado la devolvió después de pagarla, y su monto volvió. |
| `payouts[].waitingReturn` | object | Una devolución del banco simulado que espera a que se registre el pago de la dispersión, porque el reporte del banco sobre el pago no ha llegado; null cuando no espera ninguna. Solo una dispersión leída por separado la lleva. |
| `payouts[].waitingReturn.reason` | string | El motivo del banco simulado para la devolución. `AC01`: número de cuenta incorrecto; `AC04`: cuenta cerrada; `AC06`: cuenta bloqueada; `AM04`: fondos insuficientes; `RC01`: identificador del banco incorrecto; `MS03`: motivo no especificado, que el libro mayor también guarda para cualquier otro código o para ninguno. |
| `payouts[].waitingReturn.receivedAt` | string (date-time) | Cuándo el libro mayor dejó aparte la devolución para que espere el pago. |
| `payouts[].wallet` | object | La billetera de la que salió el monto de la dispersión, tal como está ahora. |
| `payouts[].wallet.accountCode` | string | El código de la cuenta de la billetera en el plan de cuentas. |
| `payouts[].wallet.accountId` | string (uuid) | El identificador de la cuenta de la billetera en el libro mayor. |
| `payouts[].wallet.holderName` | string | El nombre del titular de la billetera. |
| `payouts[].wallet.id` | string (uuid) | El identificador de la billetera. |

**Errores**

Propios: [`payout-batch-not-found`](../problems.md#payout-batch-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payouts/batches/019ae000-0000-7000-8000-000000000078"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "batch": {
    "id": "019ae000-0000-7000-8000-000000000078",
    "number": 2,
    "status": "answered",
    "cutoff": "manual",
    "closedAt": "2026-12-02T15:16:10Z",
    "closedBy": "019ae000-0000-7000-8000-000000000003",
    "closedByKind": "token",
    "payoutCount": 2,
    "controlSum": 37000000,
    "currency": "COP",
    "file": {
      "name": "payouts-000002-20261209.xml",
      "type": "pain.001.001.09",
      "messageId": "0001dddddddddddddddddddddddddddd",
      "sha256": "0001eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "size": 2017
    },
    "sentAt": "2026-12-02T15:16:10Z",
    "bankFileId": "019ae000-0000-7000-8000-000000000081",
    "sendAttempts": 1,
    "lastAttemptAt": "2026-12-02T15:16:10Z",
    "lastError": null,
    "statusQueries": 0,
    "answeredAt": "2026-12-02T15:16:10Z"
  },
  "payouts": [
    {
      "id": "019ae000-0000-7000-8000-000000000084",
      "status": "paid",
      "amount": 12000000,
      "currency": "COP",
      "wallet": {
        "id": "019ae000-0000-7000-8000-000000000052",
        "holderName": "Flores Demo Santa Elena",
        "accountId": "019ae000-0000-7000-8000-000000000039",
        "accountCode": "2200.0000001"
      },
      "destination": {
        "id": "019ae000-0000-7000-8000-000000000085",
        "walletId": "019ae000-0000-7000-8000-000000000052",
        "bankCode": "9001",
        "bankName": "Banco Simulado Uno",
        "accountType": "savings",
        "accountNumber": "****0201",
        "holder": {
          "name": "Flores Demo Santa Elena",
          "documentType": "nit",
          "documentNumber": "****22-3"
        },
        "status": "active",
        "createdAt": "2026-12-02T15:05:00Z",
        "createdBy": "019ac7a0-0000-7000-8000-000000000101",
        "createdByKind": "person",
        "deactivatedAt": null,
        "deactivatedBy": null,
        "deactivatedByKind": null
      },
      "reason": null,
      "creditedTo": null,
      "requestedAt": "2026-12-02T15:05:00Z",
      "requestedBy": "019ac7a0-0000-7000-8000-000000000101",
      "requestedByKind": "person",
      "batchId": "019ae000-0000-7000-8000-000000000078",
      "batchNumber": 2,
      "batchPosition": 1,
      "steps": [
        {
          "step": "requested",
          "at": "2026-12-02T15:05:00Z",
          "entryId": "019ae000-0000-7000-8000-000000000086",
          "reason": null,
          "creditedTo": null,
          "by": "019ac7a0-0000-7000-8000-000000000101",
          "byKind": "person",
          "batchId": null,
          "batchNumber": null
        },
        {
          "step": "batched",
          "at": "2026-12-02T15:16:10Z",
          "entryId": null,
          "reason": null,
          "creditedTo": null,
          "by": null,
          "byKind": null,
          "batchId": "019ae000-0000-7000-8000-000000000078",
          "batchNumber": 2
        },
        {
          "step": "sent",
          "at": "2026-12-02T15:16:10Z",
          "entryId": null,
          "reason": null,
          "creditedTo": null,
          "by": null,
          "byKind": null,
          "batchId": "019ae000-0000-7000-8000-000000000078",
          "batchNumber": 2
        }
      ],
      "bankAnswers": [],
      "waitingReturn": null
    },
    {
      "id": "019ae000-0000-7000-8000-000000000077",
      "status": "paid",
      "amount": 25000000,
      "currency": "COP",
      "wallet": {
        "id": "019ae000-0000-7000-8000-000000000043",
        "holderName": "Café Demo Manila",
        "accountId": "019ae000-0000-7000-8000-000000000034",
        "accountCode": "2200.0000002"
      },
      "destination": {
        "id": "019ae000-0000-7000-8000-000000000074",
        "walletId": "019ae000-0000-7000-8000-000000000043",
        "bankCode": "9001",
        "bankName": "Banco Simulado Uno",
        "accountType": "savings",
        "accountNumber": "****4242",
        "holder": {
          "name": "Café Demo Manila",
          "documentType": "nit",
          "documentNumber": "****33-2"
        },
        "status": "active",
        "createdAt": "2026-12-02T15:15:50Z",
        "createdBy": "019ae000-0000-7000-8000-000000000003",
        "createdByKind": "token",
        "deactivatedAt": null,
        "deactivatedBy": null,
        "deactivatedByKind": null
      },
      "reason": null,
      "creditedTo": null,
      "requestedAt": "2026-12-02T15:15:55Z",
      "requestedBy": "019ae000-0000-7000-8000-000000000003",
      "requestedByKind": "token",
      "batchId": "019ae000-0000-7000-8000-000000000078",
      "batchNumber": 2,
      "batchPosition": 2,
      "steps": [
        {
          "step": "requested",
          "at": "2026-12-02T15:15:55Z",
          "entryId": "019ae000-0000-7000-8000-000000000079",
          "reason": null,
          "creditedTo": null,
          "by": "019ae000-0000-7000-8000-000000000003",
          "byKind": "token",
          "batchId": null,
          "batchNumber": null
        },
        {
          "step": "batched",
          "at": "2026-12-02T15:16:10Z",
          "entryId": null,
          "reason": null,
          "creditedTo": null,
          "by": null,
          "byKind": null,
          "batchId": "019ae000-0000-7000-8000-000000000078",
          "batchNumber": 2
        },
        {
          "step": "sent",
          "at": "2026-12-02T15:16:10Z",
          "entryId": null,
          "reason": null,
          "creditedTo": null,
          "by": null,
          "byKind": null,
          "batchId": "019ae000-0000-7000-8000-000000000078",
          "batchNumber": 2
        }
      ],
      "bankAnswers": [],
      "waitingReturn": null
    }
  ],
  "bankFiles": [
    {
      "id": "019ae000-0000-7000-8000-000000000088",
      "bankFileId": "019ae000-0000-7000-8000-000000000089",
      "sequence": 3,
      "type": "pain.002.001.10",
      "messageId": "0003dddddddddddddddddddddddddddd",
      "sha256": "0003eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "status": "applied",
      "receivedAt": "2026-12-02T15:16:10Z",
      "appliedAt": "2026-12-02T15:16:10Z"
    }
  ]
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/payouts.json) las trae enteras.

## `GET /api/v1/payouts/batches/{batchId}/file`

**Descarga el archivo de un lote de dispersiones**

Responde el archivo mismo del lote (application/xml), no JSON: el mensaje pain.001.001.09 para el banco simulado, los mismos bytes cada vez, como un adjunto que se guarda con el `name` del archivo. El encabezado `Repr-Digest` lleva su SHA-256 en Base64. El archivo nombra cada dispersión por su identificador sin guiones y lleva su monto, el código del banco, el tipo de cuenta y el número de cuenta de la cuenta de destino, y el nombre y el documento del titular, con los números completos.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `payout.batches.close`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `batchId` | ruta | string (uuid), obligatorio | El identificador del lote. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/xml`)

Sin cuerpo.

**Errores**

Propios: [`payout-batch-not-found`](../problems.md#payout-batch-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payouts/batches/019ae000-0000-7000-8000-000000000078/file"
```

```http
HTTP/1.1 200
Content-Type: application/xml

<?xml version="1.0" encoding="UTF-8"?><Document xmlns="urn:iso:std:iso:20022:tech:xsd:pain.001.001.09"><CstmrCdtTrfInitn><GrpHdr><MsgId>0001dddddddddddddddddddddddddddd</MsgId><CreDtTm>2026-12-02T15:16:10Z</CreDtTm><NbOfTxs>2</NbOfTxs><CtrlSum>370000.00</CtrlSum><InitgPty><Id><OrgId><Othr><Id>100002</Id><SchmeNm><Prtry>SIMULATED-BANK-CLIENT</Prtry></SchmeNm></Othr></OrgId></Id></InitgPty></GrpHdr><PmtInf><PmtInfId>BATCH-000002</PmtInfId><PmtMtd>TRF</PmtMtd><NbOfTxs>2</NbOfTxs><CtrlSum>370000.00</CtrlSum><ReqdExctnDt><Dt>2026-12-02</Dt></ReqdExctnDt><Dbtr><Id><OrgId><Othr><Id>100002</Id><SchmeNm><Prtry>SIMULATED-BANK-CLIENT</Prtry></SchmeNm></Othr></OrgId></Id></Dbtr><DbtrAcct><Id><Othr><Id>100002</Id><SchmeNm><Prtry>SIMULATED-BANK-CLIENT</Prtry></SchmeNm></Othr></Id></DbtrAcct><DbtrAgt><FinInstnId><Othr><Id>SIMULATED-BANK</Id></Othr></FinInstnId></DbtrAgt><CdtTrfTxInf><PmtId><InstrId>2-1</InstrId><EndToEndId>0004dddddddddddddddddddddddddddd</EndToEndId></PmtId><Amt><InstdAmt Ccy="COP">120000.00</InstdAmt></Amt><CdtrAgt><FinInstnId><ClrSysMmbId><MmbId>9001</MmbId></ClrSysMmbId></FinInstnId></CdtrAgt><Cdtr><Nm>Flores Demo Santa Elena</Nm><Id><OrgId><Othr><Id>999000222-3</Id><SchmeNm><Prtry>NIT</Prtry></SchmeNm></Othr></OrgId></Id></Cdtr><CdtrAcct><Id><Othr><Id>4005550201</Id></Othr></Id><Tp><Cd>SVGS</Cd></Tp></CdtrAcct><RmtInf><Ustrd>Payout 0004dddddddddddddddddddddddddddd</Ustrd></RmtInf></CdtTrfTxInf><CdtTrfTxInf><PmtId><InstrId>2-2</InstrId><EndToEndId>0005dddddddddddddddddddddddddddd</EndToEndId></PmtId><Amt><InstdAmt Ccy="COP">250000.00</InstdAmt></Amt><CdtrAgt><FinInstnId><ClrSysMmbId><MmbId>9001</MmbId></ClrSysMmbId></FinInstnId></CdtrAgt><Cdtr><Nm>Café Demo Manila</Nm><Id><OrgId><Othr><Id>999000333-2</Id><SchmeNm><Prtry>NIT</Prtry></SchmeNm></Othr></OrgId></Id></Cdtr><CdtrAcct><Id><Othr><Id>9990004242</Id></Othr></Id><Tp><Cd>SVGS</Cd></Tp></CdtrAcct><RmtInf><Ustrd>Payout 0005dddddddddddddddddddddddddddd</Ustrd></RmtInf></CdtTrfTxInf></PmtInf></CstmrCdtTrfInitn></Document>
```

## `GET /api/v1/payouts/{payoutId}`

**Lee una dispersión con su cronología**

Lee una dispersión de la organización con su billetera, su cuenta de destino y sus pasos, cada respuesta que dieron sobre ella los archivos del banco simulado y la devolución que espera su pago, si hay una.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `payouts.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `payoutId` | ruta | string (uuid), obligatorio | El identificador de la dispersión. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `amount` | integer (int64) | El monto de la dispersión, en la unidad menor de su moneda. |
| `bankAnswers` | object[] | Lo que dijeron los archivos del banco simulado sobre la dispersión, primero lo más antiguo. Solo una dispersión leída por separado, con `GET /api/v1/payouts/{payoutId}` o con su cancelación, lo lleva; en cualquier otro lugar, la lista está vacía. |
| `bankAnswers[].answer` | string | Lo que dijo el banco simulado. `paid`: pagó la dispersión; `rejected`: la rechazó; `returned`: la devolvió después de pagarla. |
| `bankAnswers[].outcome` | string | Lo que hizo la respuesta. `applied`: hizo avanzar la dispersión un paso; `repeated`: la dispersión ya tenía esa respuesta, y nada cambió; `contradictory`: contradice cómo terminó la dispersión, y nada cambió; `waiting`: una devolución de una dispersión que el libro mayor todavía no ha visto pagada; el libro mayor la aplica una vez que se registra el pago, y esta respuesta sigue diciendo `waiting`. |
| `bankAnswers[].reason` | string | El motivo del banco simulado para un rechazo o una devolución; null para `paid`. `AC01`: número de cuenta incorrecto; `AC04`: cuenta cerrada; `AC06`: cuenta bloqueada; `AM04`: fondos insuficientes; `RC01`: identificador del banco incorrecto; `MS03`: motivo no especificado, que el libro mayor también guarda para cualquier otro código o para ninguno. |
| `bankAnswers[].recordedAt` | string (date-time) | Cuándo el libro mayor registró la respuesta. |
| `batchId` | string (uuid) | El identificador del lote de la dispersión; null hasta que un corte toma la dispersión, y en una cancelada. |
| `batchNumber` | integer (int32) | El número del lote de la dispersión en la organización; null hasta que un corte toma la dispersión, y en una cancelada. |
| `batchPosition` | integer (int32) | La posición de la dispersión en el archivo de su lote, desde 1; null hasta que un corte toma la dispersión, y en una cancelada. |
| `creditedTo` | string | Adónde volvió el monto, en una dispersión cancelada, rechazada o devuelta; si no, null. `wallet`: a la billetera de la dispersión; `payouts_to_return`: a dispersiones por devolver (2700), porque la billetera estaba cerrada. |
| `currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `destination` | object | La cuenta bancaria a la que va la dispersión, tal como está ahora. |
| `destination.accountNumber` | string | El número de la cuenta, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). Solo el archivo del lote lo lleva completo. |
| `destination.accountType` | string | El tipo de cuenta bancaria. `savings`: una cuenta de ahorros; `checking`: una cuenta corriente. |
| `destination.bankCode` | string | El código del banco de la cuenta de destino: cuatro dígitos. |
| `destination.bankName` | string | El nombre del banco, tal como lo dio el directorio del banco simulado cuando se agregó la cuenta de destino; null cuando el directorio no listaba `bankCode`, y entonces el banco simulado rechaza las dispersiones a ella con `RC01`. |
| `destination.createdAt` | string (date-time) | Cuándo se creó la cuenta de destino. |
| `destination.createdBy` | string (uuid) | Quién agregó la cuenta de destino: el identificador de un miembro o el de un token de API. |
| `destination.createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `destination.deactivatedAt` | string (date-time) | Cuándo se desactivó la cuenta de destino; null mientras está activa. |
| `destination.deactivatedBy` | string (uuid) | Quién desactivó la cuenta de destino: el identificador de un miembro o el de un token de API; null mientras está activa. |
| `destination.deactivatedByKind` | string | El tipo de actor que es `deactivatedBy`; null mientras la cuenta de destino está activa. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `destination.holder` | object | El titular de la cuenta: el titular de la billetera cuando se agregó la cuenta de destino. |
| `destination.holder.documentNumber` | string | El número del documento, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). |
| `destination.holder.documentType` | string | El tipo de documento. `cc`: cédula de ciudadanía; `ce`: cédula de extranjería; `nit`: número de identificación tributaria, con su dígito de verificación; `pp`: pasaporte. |
| `destination.holder.name` | string | El nombre del titular, tal como lo tenía la billetera cuando se agregó la cuenta de destino. |
| `destination.id` | string (uuid) | El identificador de la cuenta de destino. |
| `destination.status` | string | En qué estado está la cuenta de destino. `active`: recibe dispersiones; `inactive`: desactivada, no recibe dispersiones nuevas. |
| `destination.walletId` | string (uuid) | El identificador de la billetera de la cuenta de destino. |
| `id` | string (uuid) | El identificador de la dispersión. |
| `reason` | string | El motivo del banco simulado, en una dispersión rechazada o devuelta; si no, null. `AC01`: número de cuenta incorrecto; `AC04`: cuenta cerrada; `AC06`: cuenta bloqueada; `AM04`: fondos insuficientes; `RC01`: identificador del banco incorrecto; `MS03`: motivo no especificado, que el libro mayor también guarda para cualquier otro código o para ninguno. |
| `requestedAt` | string (date-time) | Cuándo se solicitó la dispersión. |
| `requestedBy` | string (uuid) | Quién solicitó la dispersión: el identificador de un miembro o el de un token de API. |
| `requestedByKind` | string | El tipo de actor que es `requestedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `status` | string | En qué estado está la dispersión. `requested`: en espera de un lote, con su monto ya fuera de la billetera; `cancelled`: cancelada antes de entrar en un lote, con su monto devuelto; `batched`: en un lote de cuyo archivo el banco simulado todavía no ha acusado recibo; `sent`: en un lote del que el banco simulado acusó recibo, en espera de su respuesta; `paid`: pagada por el banco simulado; `rejected`: rechazada por el banco simulado, con su monto devuelto; `returned`: devuelta por el banco simulado después de pagarla, con su monto devuelto. |
| `steps` | object[] | Los pasos de la dispersión, primero el más antiguo: `requested`, luego `cancelled`, o `batched` y `sent`, luego `paid` o `rejected`, y `returned` después de `paid`. |
| `steps[].at` | string (date-time) | Cuándo ocurrió el paso. |
| `steps[].batchId` | string (uuid) | El identificador del lote de la dispersión, en `batched` y `sent`; si no, null. |
| `steps[].batchNumber` | integer (int32) | El número del lote de la dispersión en la organización, en `batched` y `sent`; si no, null. |
| `steps[].by` | string (uuid) | Quién dio el paso: en `requested` y `cancelled`, quien solicitó o canceló la dispersión; en `paid`, `rejected` y `returned`, el UUID nulo, el del sistema; null en `batched` y `sent`. |
| `steps[].byKind` | string | El tipo de actor que es `by`; null cuando `by` lo es. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor, por lo que respondió el banco simulado. |
| `steps[].creditedTo` | string | Adónde volvió el monto, en `cancelled`, `rejected` y `returned`; null en los demás pasos. `wallet`: a la billetera de la dispersión; `payouts_to_return`: a dispersiones por devolver (2700), porque la billetera estaba cerrada. |
| `steps[].entryId` | string (uuid) | El identificador del asiento que el paso registró; null en `batched` y `sent`, que no mueven dinero. |
| `steps[].reason` | string | El motivo del banco simulado, en `rejected` y `returned`; null en los demás pasos. `AC01`: número de cuenta incorrecto; `AC04`: cuenta cerrada; `AC06`: cuenta bloqueada; `AM04`: fondos insuficientes; `RC01`: identificador del banco incorrecto; `MS03`: motivo no especificado, que el libro mayor también guarda para cualquier otro código o para ninguno. |
| `steps[].step` | string | El paso. `requested`: se solicitó la dispersión y su monto salió de la billetera; `cancelled`: se canceló antes de entrar en un lote, y su monto volvió; `batched`: un corte la puso en un lote; `sent`: el banco simulado acusó recibo del archivo del lote; `paid`: el banco simulado la pagó; `rejected`: el banco simulado la rechazó, y su monto volvió; `returned`: el banco simulado la devolvió después de pagarla, y su monto volvió. |
| `waitingReturn` | object | Una devolución del banco simulado que espera a que se registre el pago de la dispersión, porque el reporte del banco sobre el pago no ha llegado; null cuando no espera ninguna. Solo una dispersión leída por separado la lleva. |
| `waitingReturn.reason` | string | El motivo del banco simulado para la devolución. `AC01`: número de cuenta incorrecto; `AC04`: cuenta cerrada; `AC06`: cuenta bloqueada; `AM04`: fondos insuficientes; `RC01`: identificador del banco incorrecto; `MS03`: motivo no especificado, que el libro mayor también guarda para cualquier otro código o para ninguno. |
| `waitingReturn.receivedAt` | string (date-time) | Cuándo el libro mayor dejó aparte la devolución para que espere el pago. |
| `wallet` | object | La billetera de la que salió el monto de la dispersión, tal como está ahora. |
| `wallet.accountCode` | string | El código de la cuenta de la billetera en el plan de cuentas. |
| `wallet.accountId` | string (uuid) | El identificador de la cuenta de la billetera en el libro mayor. |
| `wallet.holderName` | string | El nombre del titular de la billetera. |
| `wallet.id` | string (uuid) | El identificador de la billetera. |

**Errores**

Propios: [`payout-not-found`](../problems.md#payout-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payouts/019ae000-0000-7000-8000-000000000077"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000077",
  "status": "requested",
  "amount": 25000000,
  "currency": "COP",
  "wallet": {
    "id": "019ae000-0000-7000-8000-000000000043",
    "holderName": "Café Demo Manila",
    "accountId": "019ae000-0000-7000-8000-000000000034",
    "accountCode": "2200.0000002"
  },
  "destination": {
    "id": "019ae000-0000-7000-8000-000000000074",
    "walletId": "019ae000-0000-7000-8000-000000000043",
    "bankCode": "9001",
    "bankName": "Banco Simulado Uno",
    "accountType": "savings",
    "accountNumber": "****4242",
    "holder": {
      "name": "Café Demo Manila",
      "documentType": "nit",
      "documentNumber": "****33-2"
    },
    "status": "active",
    "createdAt": "2026-12-02T15:15:50Z",
    "createdBy": "019ae000-0000-7000-8000-000000000003",
    "createdByKind": "token",
    "deactivatedAt": null,
    "deactivatedBy": null,
    "deactivatedByKind": null
  },
  "reason": null,
  "creditedTo": null,
  "requestedAt": "2026-12-02T15:15:55Z",
  "requestedBy": "019ae000-0000-7000-8000-000000000003",
  "requestedByKind": "token",
  "batchId": null,
  "batchNumber": null,
  "batchPosition": null,
  "steps": [
    {
      "step": "requested",
      "at": "2026-12-02T15:15:55Z",
      "entryId": "019ae000-0000-7000-8000-000000000079",
      "reason": null,
      "creditedTo": null,
      "by": "019ae000-0000-7000-8000-000000000003",
      "byKind": "token",
      "batchId": null,
      "batchNumber": null
    }
  ],
  "bankAnswers": [],
  "waitingReturn": null
}
```

## `POST /api/v1/payouts/{payoutId}/cancel`

**Cancela una dispersión antes de que un lote la tome**

Cancela una dispersión solicitada que todavía no ha tomado ningún lote. Un asiento de tipo `payout_cancellation` devuelve el monto desde dispersiones en tránsito (2300) a la billetera o, cuando la billetera estaba cerrada, a dispersiones por devolver (2700); `creditedTo` dice a cuál. Una dispersión cancelada se responde tal como está.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `payouts.request`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `payoutId` | ruta | string (uuid), obligatorio | El identificador de la dispersión. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `amount` | integer (int64) | El monto de la dispersión, en la unidad menor de su moneda. |
| `bankAnswers` | object[] | Lo que dijeron los archivos del banco simulado sobre la dispersión, primero lo más antiguo. Solo una dispersión leída por separado, con `GET /api/v1/payouts/{payoutId}` o con su cancelación, lo lleva; en cualquier otro lugar, la lista está vacía. |
| `bankAnswers[].answer` | string | Lo que dijo el banco simulado. `paid`: pagó la dispersión; `rejected`: la rechazó; `returned`: la devolvió después de pagarla. |
| `bankAnswers[].outcome` | string | Lo que hizo la respuesta. `applied`: hizo avanzar la dispersión un paso; `repeated`: la dispersión ya tenía esa respuesta, y nada cambió; `contradictory`: contradice cómo terminó la dispersión, y nada cambió; `waiting`: una devolución de una dispersión que el libro mayor todavía no ha visto pagada; el libro mayor la aplica una vez que se registra el pago, y esta respuesta sigue diciendo `waiting`. |
| `bankAnswers[].reason` | string | El motivo del banco simulado para un rechazo o una devolución; null para `paid`. `AC01`: número de cuenta incorrecto; `AC04`: cuenta cerrada; `AC06`: cuenta bloqueada; `AM04`: fondos insuficientes; `RC01`: identificador del banco incorrecto; `MS03`: motivo no especificado, que el libro mayor también guarda para cualquier otro código o para ninguno. |
| `bankAnswers[].recordedAt` | string (date-time) | Cuándo el libro mayor registró la respuesta. |
| `batchId` | string (uuid) | El identificador del lote de la dispersión; null hasta que un corte toma la dispersión, y en una cancelada. |
| `batchNumber` | integer (int32) | El número del lote de la dispersión en la organización; null hasta que un corte toma la dispersión, y en una cancelada. |
| `batchPosition` | integer (int32) | La posición de la dispersión en el archivo de su lote, desde 1; null hasta que un corte toma la dispersión, y en una cancelada. |
| `creditedTo` | string | Adónde volvió el monto, en una dispersión cancelada, rechazada o devuelta; si no, null. `wallet`: a la billetera de la dispersión; `payouts_to_return`: a dispersiones por devolver (2700), porque la billetera estaba cerrada. |
| `currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `destination` | object | La cuenta bancaria a la que va la dispersión, tal como está ahora. |
| `destination.accountNumber` | string | El número de la cuenta, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). Solo el archivo del lote lo lleva completo. |
| `destination.accountType` | string | El tipo de cuenta bancaria. `savings`: una cuenta de ahorros; `checking`: una cuenta corriente. |
| `destination.bankCode` | string | El código del banco de la cuenta de destino: cuatro dígitos. |
| `destination.bankName` | string | El nombre del banco, tal como lo dio el directorio del banco simulado cuando se agregó la cuenta de destino; null cuando el directorio no listaba `bankCode`, y entonces el banco simulado rechaza las dispersiones a ella con `RC01`. |
| `destination.createdAt` | string (date-time) | Cuándo se creó la cuenta de destino. |
| `destination.createdBy` | string (uuid) | Quién agregó la cuenta de destino: el identificador de un miembro o el de un token de API. |
| `destination.createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `destination.deactivatedAt` | string (date-time) | Cuándo se desactivó la cuenta de destino; null mientras está activa. |
| `destination.deactivatedBy` | string (uuid) | Quién desactivó la cuenta de destino: el identificador de un miembro o el de un token de API; null mientras está activa. |
| `destination.deactivatedByKind` | string | El tipo de actor que es `deactivatedBy`; null mientras la cuenta de destino está activa. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `destination.holder` | object | El titular de la cuenta: el titular de la billetera cuando se agregó la cuenta de destino. |
| `destination.holder.documentNumber` | string | El número del documento, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). |
| `destination.holder.documentType` | string | El tipo de documento. `cc`: cédula de ciudadanía; `ce`: cédula de extranjería; `nit`: número de identificación tributaria, con su dígito de verificación; `pp`: pasaporte. |
| `destination.holder.name` | string | El nombre del titular, tal como lo tenía la billetera cuando se agregó la cuenta de destino. |
| `destination.id` | string (uuid) | El identificador de la cuenta de destino. |
| `destination.status` | string | En qué estado está la cuenta de destino. `active`: recibe dispersiones; `inactive`: desactivada, no recibe dispersiones nuevas. |
| `destination.walletId` | string (uuid) | El identificador de la billetera de la cuenta de destino. |
| `id` | string (uuid) | El identificador de la dispersión. |
| `reason` | string | El motivo del banco simulado, en una dispersión rechazada o devuelta; si no, null. `AC01`: número de cuenta incorrecto; `AC04`: cuenta cerrada; `AC06`: cuenta bloqueada; `AM04`: fondos insuficientes; `RC01`: identificador del banco incorrecto; `MS03`: motivo no especificado, que el libro mayor también guarda para cualquier otro código o para ninguno. |
| `requestedAt` | string (date-time) | Cuándo se solicitó la dispersión. |
| `requestedBy` | string (uuid) | Quién solicitó la dispersión: el identificador de un miembro o el de un token de API. |
| `requestedByKind` | string | El tipo de actor que es `requestedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `status` | string | En qué estado está la dispersión. `requested`: en espera de un lote, con su monto ya fuera de la billetera; `cancelled`: cancelada antes de entrar en un lote, con su monto devuelto; `batched`: en un lote de cuyo archivo el banco simulado todavía no ha acusado recibo; `sent`: en un lote del que el banco simulado acusó recibo, en espera de su respuesta; `paid`: pagada por el banco simulado; `rejected`: rechazada por el banco simulado, con su monto devuelto; `returned`: devuelta por el banco simulado después de pagarla, con su monto devuelto. |
| `steps` | object[] | Los pasos de la dispersión, primero el más antiguo: `requested`, luego `cancelled`, o `batched` y `sent`, luego `paid` o `rejected`, y `returned` después de `paid`. |
| `steps[].at` | string (date-time) | Cuándo ocurrió el paso. |
| `steps[].batchId` | string (uuid) | El identificador del lote de la dispersión, en `batched` y `sent`; si no, null. |
| `steps[].batchNumber` | integer (int32) | El número del lote de la dispersión en la organización, en `batched` y `sent`; si no, null. |
| `steps[].by` | string (uuid) | Quién dio el paso: en `requested` y `cancelled`, quien solicitó o canceló la dispersión; en `paid`, `rejected` y `returned`, el UUID nulo, el del sistema; null en `batched` y `sent`. |
| `steps[].byKind` | string | El tipo de actor que es `by`; null cuando `by` lo es. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor, por lo que respondió el banco simulado. |
| `steps[].creditedTo` | string | Adónde volvió el monto, en `cancelled`, `rejected` y `returned`; null en los demás pasos. `wallet`: a la billetera de la dispersión; `payouts_to_return`: a dispersiones por devolver (2700), porque la billetera estaba cerrada. |
| `steps[].entryId` | string (uuid) | El identificador del asiento que el paso registró; null en `batched` y `sent`, que no mueven dinero. |
| `steps[].reason` | string | El motivo del banco simulado, en `rejected` y `returned`; null en los demás pasos. `AC01`: número de cuenta incorrecto; `AC04`: cuenta cerrada; `AC06`: cuenta bloqueada; `AM04`: fondos insuficientes; `RC01`: identificador del banco incorrecto; `MS03`: motivo no especificado, que el libro mayor también guarda para cualquier otro código o para ninguno. |
| `steps[].step` | string | El paso. `requested`: se solicitó la dispersión y su monto salió de la billetera; `cancelled`: se canceló antes de entrar en un lote, y su monto volvió; `batched`: un corte la puso en un lote; `sent`: el banco simulado acusó recibo del archivo del lote; `paid`: el banco simulado la pagó; `rejected`: el banco simulado la rechazó, y su monto volvió; `returned`: el banco simulado la devolvió después de pagarla, y su monto volvió. |
| `waitingReturn` | object | Una devolución del banco simulado que espera a que se registre el pago de la dispersión, porque el reporte del banco sobre el pago no ha llegado; null cuando no espera ninguna. Solo una dispersión leída por separado la lleva. |
| `waitingReturn.reason` | string | El motivo del banco simulado para la devolución. `AC01`: número de cuenta incorrecto; `AC04`: cuenta cerrada; `AC06`: cuenta bloqueada; `AM04`: fondos insuficientes; `RC01`: identificador del banco incorrecto; `MS03`: motivo no especificado, que el libro mayor también guarda para cualquier otro código o para ninguno. |
| `waitingReturn.receivedAt` | string (date-time) | Cuándo el libro mayor dejó aparte la devolución para que espere el pago. |
| `wallet` | object | La billetera de la que salió el monto de la dispersión, tal como está ahora. |
| `wallet.accountCode` | string | El código de la cuenta de la billetera en el plan de cuentas. |
| `wallet.accountId` | string (uuid) | El identificador de la cuenta de la billetera en el libro mayor. |
| `wallet.holderName` | string | El nombre del titular de la billetera. |
| `wallet.id` | string (uuid) | El identificador de la billetera. |

**Errores**

Propios: [`payout-not-found`](../problems.md#payout-not-found) (404), [`payout-not-cancellable`](../problems.md#payout-not-cancellable) (409), [`account-closed`](../problems.md#account-closed) (422), [`amount-out-of-range`](../problems.md#amount-out-of-range) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/payouts/019ae000-0000-7000-8000-000000000073/cancel"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000073",
  "status": "cancelled",
  "amount": 3000000,
  "currency": "COP",
  "wallet": {
    "id": "019ae000-0000-7000-8000-000000000043",
    "holderName": "Café Demo Manila",
    "accountId": "019ae000-0000-7000-8000-000000000034",
    "accountCode": "2200.0000002"
  },
  "destination": {
    "id": "019ae000-0000-7000-8000-000000000074",
    "walletId": "019ae000-0000-7000-8000-000000000043",
    "bankCode": "9001",
    "bankName": "Banco Simulado Uno",
    "accountType": "savings",
    "accountNumber": "****4242",
    "holder": {
      "name": "Café Demo Manila",
      "documentType": "nit",
      "documentNumber": "****33-2"
    },
    "status": "active",
    "createdAt": "2026-12-02T15:15:50Z",
    "createdBy": "019ae000-0000-7000-8000-000000000003",
    "createdByKind": "token",
    "deactivatedAt": null,
    "deactivatedBy": null,
    "deactivatedByKind": null
  },
  "reason": null,
  "creditedTo": "wallet",
  "requestedAt": "2026-12-02T15:15:55Z",
  "requestedBy": "019ae000-0000-7000-8000-000000000003",
  "requestedByKind": "token",
  "batchId": null,
  "batchNumber": null,
  "batchPosition": null,
  "steps": [
    {
      "step": "requested",
      "at": "2026-12-02T15:15:55Z",
      "entryId": "019ae000-0000-7000-8000-000000000075",
      "reason": null,
      "creditedTo": null,
      "by": "019ae000-0000-7000-8000-000000000003",
      "byKind": "token",
      "batchId": null,
      "batchNumber": null
    },
    {
      "step": "cancelled",
      "at": "2026-12-02T15:16:00Z",
      "entryId": "019ae000-0000-7000-8000-000000000076",
      "reason": null,
      "creditedTo": "wallet",
      "by": "019ae000-0000-7000-8000-000000000003",
      "byKind": "token",
      "batchId": null,
      "batchNumber": null
    }
  ],
  "bankAnswers": [],
  "waitingReturn": null
}
```

## `GET /api/v1/wallets/{walletId}/payout-destinations`

**Lista las cuentas de destino de una billetera**

Lee cada cuenta bancaria que la billetera ha tenido como cuenta de destino de dispersiones, las activas y las inactivas.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `payouts.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `walletId` | ruta | string (uuid), obligatorio | El identificador de la billetera. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Las cuentas de destino de la billetera, primero la más reciente, las activas y las inactivas. |
| `items[].accountNumber` | string | El número de la cuenta, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). Solo el archivo del lote lo lleva completo. |
| `items[].accountType` | string | El tipo de cuenta bancaria. `savings`: una cuenta de ahorros; `checking`: una cuenta corriente. |
| `items[].bankCode` | string | El código del banco de la cuenta de destino: cuatro dígitos. |
| `items[].bankName` | string | El nombre del banco, tal como lo dio el directorio del banco simulado cuando se agregó la cuenta de destino; null cuando el directorio no listaba `bankCode`, y entonces el banco simulado rechaza las dispersiones a ella con `RC01`. |
| `items[].createdAt` | string (date-time) | Cuándo se creó la cuenta de destino. |
| `items[].createdBy` | string (uuid) | Quién agregó la cuenta de destino: el identificador de un miembro o el de un token de API. |
| `items[].createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `items[].deactivatedAt` | string (date-time) | Cuándo se desactivó la cuenta de destino; null mientras está activa. |
| `items[].deactivatedBy` | string (uuid) | Quién desactivó la cuenta de destino: el identificador de un miembro o el de un token de API; null mientras está activa. |
| `items[].deactivatedByKind` | string | El tipo de actor que es `deactivatedBy`; null mientras la cuenta de destino está activa. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `items[].holder` | object | El titular de la cuenta: el titular de la billetera cuando se agregó la cuenta de destino. |
| `items[].holder.documentNumber` | string | El número del documento, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). |
| `items[].holder.documentType` | string | El tipo de documento. `cc`: cédula de ciudadanía; `ce`: cédula de extranjería; `nit`: número de identificación tributaria, con su dígito de verificación; `pp`: pasaporte. |
| `items[].holder.name` | string | El nombre del titular, tal como lo tenía la billetera cuando se agregó la cuenta de destino. |
| `items[].id` | string (uuid) | El identificador de la cuenta de destino. |
| `items[].status` | string | En qué estado está la cuenta de destino. `active`: recibe dispersiones; `inactive`: desactivada, no recibe dispersiones nuevas. |
| `items[].walletId` | string (uuid) | El identificador de la billetera de la cuenta de destino. |

**Errores**

Propios: [`wallet-not-found`](../problems.md#wallet-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/wallets/019ae000-0000-7000-8000-000000000043/payout-destinations"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000090",
      "walletId": "019ae000-0000-7000-8000-000000000043",
      "bankCode": "9003",
      "bankName": "Cooperativa Simulada Tres",
      "accountType": "savings",
      "accountNumber": "****0004",
      "holder": {
        "name": "Café Demo Manila",
        "documentType": "nit",
        "documentNumber": "****33-2"
      },
      "status": "active",
      "createdAt": "2026-12-02T15:05:00Z",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person",
      "deactivatedAt": null,
      "deactivatedBy": null,
      "deactivatedByKind": null
    }
  ]
}
```

## `POST /api/v1/wallets/{walletId}/payout-destinations`

**Agrega una cuenta de destino a una billetera**

Agrega una cuenta bancaria a la que pueden ir las dispersiones de la billetera, con una copia del nombre y del documento de identidad del titular tal como los tiene ahora la billetera. Solo una billetera activa en COP cuyo titular tiene documento admite cuentas de destino, y una billetera tiene una cuenta de destino activa por código de banco y número de cuenta. El nombre del banco viene del directorio del banco simulado; un código que el directorio no lista se guarda sin nombre, y el banco simulado rechaza las dispersiones a él con `RC01`. Una organización que todavía no es participante del riel simulado de pagos inmediatos se inscribe primero. Responde 201 con la cuenta de destino activa.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `payouts.request`; una sesión o un token de API | opcional | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `walletId` | ruta | string (uuid), obligatorio | El identificador de la billetera. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `accountNumber` | string, obligatorio | El número de la cuenta: de 6 a 20 dígitos. Las respuestas lo muestran enmascarado. |
| `accountType` | string, obligatorio | El tipo de cuenta bancaria. `savings`: una cuenta de ahorros; `checking`: una cuenta corriente. |
| `bankCode` | string, obligatorio | El código del banco de la cuenta de destino: cuatro dígitos, como los lista `GET /api/v1/payouts/banks`. Un código que la lista no tiene se guarda sin nombre, y el banco simulado rechaza las dispersiones a él con `RC01`. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `accountNumber` | string | El número de la cuenta, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). Solo el archivo del lote lo lleva completo. |
| `accountType` | string | El tipo de cuenta bancaria. `savings`: una cuenta de ahorros; `checking`: una cuenta corriente. |
| `bankCode` | string | El código del banco de la cuenta de destino: cuatro dígitos. |
| `bankName` | string | El nombre del banco, tal como lo dio el directorio del banco simulado cuando se agregó la cuenta de destino; null cuando el directorio no listaba `bankCode`, y entonces el banco simulado rechaza las dispersiones a ella con `RC01`. |
| `createdAt` | string (date-time) | Cuándo se creó la cuenta de destino. |
| `createdBy` | string (uuid) | Quién agregó la cuenta de destino: el identificador de un miembro o el de un token de API. |
| `createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `deactivatedAt` | string (date-time) | Cuándo se desactivó la cuenta de destino; null mientras está activa. |
| `deactivatedBy` | string (uuid) | Quién desactivó la cuenta de destino: el identificador de un miembro o el de un token de API; null mientras está activa. |
| `deactivatedByKind` | string | El tipo de actor que es `deactivatedBy`; null mientras la cuenta de destino está activa. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `holder` | object | El titular de la cuenta: el titular de la billetera cuando se agregó la cuenta de destino. |
| `holder.documentNumber` | string | El número del documento, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). |
| `holder.documentType` | string | El tipo de documento. `cc`: cédula de ciudadanía; `ce`: cédula de extranjería; `nit`: número de identificación tributaria, con su dígito de verificación; `pp`: pasaporte. |
| `holder.name` | string | El nombre del titular, tal como lo tenía la billetera cuando se agregó la cuenta de destino. |
| `id` | string (uuid) | El identificador de la cuenta de destino. |
| `status` | string | En qué estado está la cuenta de destino. `active`: recibe dispersiones; `inactive`: desactivada, no recibe dispersiones nuevas. |
| `walletId` | string (uuid) | El identificador de la billetera de la cuenta de destino. |

**Errores**

Propios: [`wallet-not-found`](../problems.md#wallet-not-found) (404), [`payout-destination-already-exists`](../problems.md#payout-destination-already-exists) (409), [`wallet-takes-no-payouts`](../problems.md#wallet-takes-no-payouts) (422), [`payout-destination-document-required`](../problems.md#payout-destination-document-required) (422), [`rail-unavailable`](../problems.md#rail-unavailable) (503), [`bank-unavailable`](../problems.md#bank-unavailable) (503); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave opcional.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-destination-0001' -H 'Content-Type: application/json' "$API/wallets/019ae000-0000-7000-8000-000000000043/payout-destinations" \
  -d '{"bankCode":"9001","accountType":"savings","accountNumber":"9990004242"}'
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000074",
  "walletId": "019ae000-0000-7000-8000-000000000043",
  "bankCode": "9001",
  "bankName": "Banco Simulado Uno",
  "accountType": "savings",
  "accountNumber": "****4242",
  "holder": {
    "name": "Café Demo Manila",
    "documentType": "nit",
    "documentNumber": "****33-2"
  },
  "status": "active",
  "createdAt": "2026-12-02T15:15:50Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "deactivatedAt": null,
  "deactivatedBy": null,
  "deactivatedByKind": null
}
```

## `POST /api/v1/wallets/{walletId}/payout-destinations/{destinationId}/deactivate`

**Desactiva una cuenta de destino**

Desactiva una de las cuentas de destino de la billetera: no recibe dispersiones nuevas y nunca vuelve a estar activa, aunque la misma cuenta bancaria se puede agregar otra vez como una cuenta de destino nueva. Las dispersiones ya solicitadas a ella siguen su curso. Una cuenta de destino inactiva se responde tal como está.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `payouts.request`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `walletId` | ruta | string (uuid), obligatorio | El identificador de la billetera. |
| `destinationId` | ruta | string (uuid), obligatorio | El identificador de la cuenta de destino. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `accountNumber` | string | El número de la cuenta, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). Solo el archivo del lote lo lleva completo. |
| `accountType` | string | El tipo de cuenta bancaria. `savings`: una cuenta de ahorros; `checking`: una cuenta corriente. |
| `bankCode` | string | El código del banco de la cuenta de destino: cuatro dígitos. |
| `bankName` | string | El nombre del banco, tal como lo dio el directorio del banco simulado cuando se agregó la cuenta de destino; null cuando el directorio no listaba `bankCode`, y entonces el banco simulado rechaza las dispersiones a ella con `RC01`. |
| `createdAt` | string (date-time) | Cuándo se creó la cuenta de destino. |
| `createdBy` | string (uuid) | Quién agregó la cuenta de destino: el identificador de un miembro o el de un token de API. |
| `createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `deactivatedAt` | string (date-time) | Cuándo se desactivó la cuenta de destino; null mientras está activa. |
| `deactivatedBy` | string (uuid) | Quién desactivó la cuenta de destino: el identificador de un miembro o el de un token de API; null mientras está activa. |
| `deactivatedByKind` | string | El tipo de actor que es `deactivatedBy`; null mientras la cuenta de destino está activa. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `holder` | object | El titular de la cuenta: el titular de la billetera cuando se agregó la cuenta de destino. |
| `holder.documentNumber` | string | El número del documento, enmascarado: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad). |
| `holder.documentType` | string | El tipo de documento. `cc`: cédula de ciudadanía; `ce`: cédula de extranjería; `nit`: número de identificación tributaria, con su dígito de verificación; `pp`: pasaporte. |
| `holder.name` | string | El nombre del titular, tal como lo tenía la billetera cuando se agregó la cuenta de destino. |
| `id` | string (uuid) | El identificador de la cuenta de destino. |
| `status` | string | En qué estado está la cuenta de destino. `active`: recibe dispersiones; `inactive`: desactivada, no recibe dispersiones nuevas. |
| `walletId` | string (uuid) | El identificador de la billetera de la cuenta de destino. |

**Errores**

Propios: [`payout-destination-not-found`](../problems.md#payout-destination-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/wallets/019ae000-0000-7000-8000-000000000043/payout-destinations/019ae000-0000-7000-8000-000000000091/deactivate"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000091",
  "walletId": "019ae000-0000-7000-8000-000000000043",
  "bankCode": "9001",
  "bankName": "Banco Simulado Uno",
  "accountType": "checking",
  "accountNumber": "****4343",
  "holder": {
    "name": "Café Demo Manila",
    "documentType": "nit",
    "documentNumber": "****33-2"
  },
  "status": "inactive",
  "createdAt": "2026-12-02T15:16:30Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "deactivatedAt": "2026-12-02T15:16:35Z",
  "deactivatedBy": "019ae000-0000-7000-8000-000000000003",
  "deactivatedByKind": "token"
}
```
