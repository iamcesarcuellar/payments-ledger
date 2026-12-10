# Pagos

[English](../../../api/reference/payments.md) <!-- source: sha256 c6c0df90fd09ec32 -->

Los pagos entrantes por el riel simulado, sus devoluciones y sus reembolsos.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/payments`](#get-apiv1payments) | Lista los pagos entrantes de la organización |
| [`GET /api/v1/payments/{paymentId}`](#get-apiv1paymentspaymentid) | Obtiene un pago entrante |
| [`GET /api/v1/payments/{paymentId}/refunds`](#get-apiv1paymentspaymentidrefunds) | Lista los reembolsos de un pago |
| [`POST /api/v1/payments/{paymentId}/refunds`](#post-apiv1paymentspaymentidrefunds) | Reembolsa una parte o todo un pago a su pagador |
| [`GET /api/v1/payments/{paymentId}/refunds/{refundId}`](#get-apiv1paymentspaymentidrefundsrefundid) | Obtiene un reembolso de un pago |
| [`POST /api/v1/payments/{paymentId}/return`](#post-apiv1paymentspaymentidreturn) | Devuelve entero un pago entrante a su pagador |

## `GET /api/v1/payments`

**Lista los pagos entrantes de la organización**

Lee los pagos entrantes que el riel simulado de pagos inmediatos le entregó a la organización, incluidos los rechazados, cada uno con su billetera, sus cargos, su última devolución y lo que suman sus reembolsos.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `payments.view`; una sesión o un token de API | no se lee | por cursor |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `status` | consulta | string | Solo los pagos en este estado. `received`: no coincide con ninguno, porque un pago se decide en cuanto llega; `accepted`: en espera del riel; `rejected`: rechazado por el libro mayor; `completed`: acreditado en la billetera; `unapplied`: liquidado en la cuenta 2600; `failed`: no liquidado por el riel; `returned`: devuelto al pagador. |
| `walletId` | consulta | string (uuid) | Solo los pagos a esta billetera; una billetera que la organización no tiene no coincide con ninguno. |
| `from` | consulta | string (date-time) | El inicio del periodo, incluido, sobre `receivedAt`: un instante ISO 8601, como 2026-03-01T05:00:00Z. |
| `to` | consulta | string (date-time) | El final del periodo, excluido, sobre `receivedAt`: un instante ISO 8601, posterior a `from` cuando se dan los dos. |
| `cursor` | consulta | string | El `nextCursor` de la página anterior; se omite para la primera página. |
| `limit` | consulta | integer (int32) | El tamaño de la página, de 1 a 200; 50 si se omite. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Los pagos de la página, primero el más reciente. |
| `items[].amount` | integer (int64) | El monto del pago, en la unidad menor de su moneda; null solo para un pago rechazado cuyo monto no se pudo leer. |
| `items[].availableAt` | string (date-time) | Cuándo el neto del pago quedó o queda disponible en la billetera, una vez que su plazo de liberación lo suelta; null cuando nada llegó a una billetera. |
| `items[].charges` | object | Lo que se le cobró al pago cuando se acreditó en una billetera; null cuando su dinero no llegó a ninguna billetera, y para los pagos acreditados antes de que existieran los cargos. |
| `items[].charges.amount` | integer (int64) | El monto del pago, en la unidad menor de su moneda; es igual a `net` más `charged`. |
| `items[].charges.charged` | integer (int64) | Lo que cobró la organización, en la unidad menor de su moneda: la suma de los cargos. |
| `items[].charges.creditedAt` | string (date-time) | Cuándo se acreditó el pago en la billetera; las tarifas vigentes en ese momento son las que se aplicaron. |
| `items[].charges.currency` | string | La moneda, por su código ISO 4217. |
| `items[].charges.items` | object[] | Los cargos: primero la comisión, luego su IVA, luego las retenciones; un cargo de 0 también aparece. Vacío en la billetera de un cliente, y cuando no había ninguna comisión vigente ni ninguna regla de retención activa. |
| `items[].charges.items[].amount` | integer (int64) | Lo que se cobró, en la unidad menor de su moneda: `calculatedAmount`, o menos cuando los cargos no cupieron en el pago (las retenciones se toman primero, y luego la comisión se reduce con su IVA). Un cargo de 0 no deja ninguna línea en el asiento del pago. |
| `items[].charges.items[].base` | integer (int64) | A qué se aplicó el porcentaje, en la unidad menor de su moneda: el monto del pago, para la comisión y las retenciones; la comisión cobrada, para el IVA. |
| `items[].charges.items[].calculatedAmount` | integer (int64) | Lo que dio el porcentaje, redondeado con la mitad hacia arriba, en la unidad menor de su moneda; para la comisión, más su parte fija y dentro de su mínimo y su máximo. |
| `items[].charges.items[].concept` | string | Qué es el cargo. `fee`: la comisión, acreditada en ingresos por comisiones (4100); `vat`: el IVA sobre la comisión, acreditado en IVA por pagar (2400); `withholding`: una retención, acreditada en retenciones por pagar (2500). |
| `items[].charges.items[].fixedAmount` | integer (int64) | La parte fija de la comisión, sumada a lo que dio su porcentaje, en la unidad menor de su moneda; null para el IVA y las retenciones. |
| `items[].charges.items[].maximumAmount` | integer (int64) | El máximo de la comisión, en la unidad menor de su moneda; null cuando la comisión no tiene, y para el IVA y las retenciones. |
| `items[].charges.items[].minimumAmount` | integer (int64) | El mínimo de la comisión, en la unidad menor de su moneda; null cuando la comisión no tiene, y para el IVA y las retenciones. |
| `items[].charges.items[].name` | string | El nombre de la regla de retención, tal como era cuando se aplicó; null para la comisión y su IVA. |
| `items[].charges.items[].number` | integer (int32) | La posición del cargo entre los cargos del pago, desde 1: la comisión, luego su IVA, luego las retenciones. |
| `items[].charges.items[].rate` | integer (int32) | El porcentaje que se aplicó a `base`, en milésimas de punto porcentual (1200 es 1,2 %). |
| `items[].charges.items[].ruleId` | string (uuid) | La regla de retención de la que viene el cargo; null para la comisión y su IVA. |
| `items[].charges.items[].tax` | string | El impuesto a título del cual se practica una retención, tal como lo etiqueta su regla; null para la comisión y su IVA. `income`: renta; `vat`: IVA; `ica`: ICA. |
| `items[].charges.items[].versionId` | string (uuid) | La versión de la tarifa de la que viene el cargo: una versión de la comisión, del porcentaje de IVA o de la regla de retención. |
| `items[].charges.net` | integer (int64) | Lo que conservó la billetera después de los cargos, en la unidad menor de su moneda. |
| `items[].charges.releaseDelaySeconds` | integer (int64) | Cuánto tiempo mantiene aparte el neto el plazo de liberación después de que se acredita el pago, en segundos: 0 (disponible de inmediato) o de 60 a 2.592.000. Siempre 0 en la billetera de un cliente. |
| `items[].charges.undoneAt` | string (date-time) | Cuándo una devolución completada deshizo los cargos; null hasta entonces. |
| `items[].charges.undoneBy` | string (uuid) | El identificador de la devolución que deshizo los cargos; null hasta entonces. |
| `items[].currency` | string | La moneda, por su código ISO 4217: COP para cada pago que aceptó el libro mayor; uno rechazado conserva lo que decía la transferencia, que puede estar vacío. |
| `items[].decidedAt` | string (date-time) | Cuándo el libro mayor aceptó o rechazó el pago. |
| `items[].endToEndId` | string | El identificador de extremo a extremo que llevaba la transferencia; vacío cuando no llevaba ninguno. |
| `items[].entryId` | string (uuid) | El asiento que registró lo que liquidó el riel simulado, acreditando la billetera o, para un pago sin aplicar, la cuenta 2600; null salvo que el pago esté completado, sin aplicar o devuelto. |
| `items[].failedAt` | string (date-time) | Cuándo falló el pago; null salvo que esté fallido. |
| `items[].id` | string (uuid) | El identificador del pago. |
| `items[].key` | object | La llave a la que pagó el pagador, tal como la nombró la transferencia. |
| `items[].key.type` | string | El tipo de la llave a la que pagó el pagador, tal como lo nombró la transferencia, como `mobile`; vacío cuando no nombró ninguno. |
| `items[].key.value` | string | El valor de la llave, tal como lo nombró la transferencia; el valor de una llave `document` va enmascarado: cuatro asteriscos y sus últimos caracteres. Vacío cuando no nombró ninguno. |
| `items[].latestReturn` | object | La devolución del pago: la pendiente o la completada o, si no, la última rechazada; null cuando no tiene ninguna. |
| `items[].latestReturn.amount` | integer (int64) | El monto entero del pago, que vuelve al pagador, en la unidad menor de su moneda. |
| `items[].latestReturn.chargesAmount` | integer (int64) | Lo que la organización devuelve de lo que le cobró al pago, en la unidad menor de su moneda; 0 para un pago sin aplicar y cuando no se cobró nada. |
| `items[].latestReturn.chargesEntryId` | string (uuid) | El asiento que devolvió lo que cobró la organización, desde las cuentas a las que fueron los cargos (4100, 2400, 2500) hacia la 1100; null hasta que la devolución se completa, y cuando `chargesAmount` es 0. |
| `items[].latestReturn.currency` | string | La moneda, por su código ISO 4217. |
| `items[].latestReturn.entryId` | string (uuid) | El asiento que retiró el dinero de donde esperaba: la captura de la reserva hacia la cuenta de compensación del riel (1100) o, para un pago sin aplicar, el asiento desde la 2600. Null hasta que la devolución se completa, y cuando el neto era cero. |
| `items[].latestReturn.holdId` | string (uuid) | La reserva que mantiene aparte el neto de la billetera hasta que el riel simulado responde; null para un pago sin aplicar, cuyo dinero espera en la cuenta 2600, y cuando el neto era cero. |
| `items[].latestReturn.id` | string (uuid) | El identificador de la devolución. |
| `items[].latestReturn.reason` | string | Por qué el pago vuelve a su pagador; viaja al riel simulado con la devolución. `requested_by_holder`: el titular de la billetera lo pidió; `not_recognized`: el titular no reconoce el pago; `duplicate_payment`: el pagador pagó lo mismo dos veces; `suspected_fraud`: el pago parece fraudulento; `wallet_closed`: la billetera estaba cerrada cuando llegó el dinero (un pago sin aplicar); `other`: otro motivo. |
| `items[].latestReturn.rejectionReason` | string | Por qué el riel simulado rechazó la devolución; null salvo que esté rechazada. `AC03` y `AC04`: no se usan para las devoluciones; `AM02`: el monto falta, no es positivo o es más de lo que al riel le queda por devolver del pago; `AM03`: la moneda no es COP; `AM05`: el identificador del mensaje de la devolución ya se usó con otro contenido; `AB05` y `AB06`: no se usan para las devoluciones; `MS03`: cualquier otro motivo. |
| `items[].latestReturn.requestedAt` | string (date-time) | Cuándo se pidió la devolución. |
| `items[].latestReturn.requestedBy` | string (uuid) | Quién pidió la devolución: el identificador de un miembro o de un token de API. |
| `items[].latestReturn.requestedByKind` | string | El tipo de actor que es `requestedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `items[].latestReturn.resolvedAt` | string (date-time) | Cuándo la respuesta del riel simulado resolvió la devolución; null mientras está pendiente. |
| `items[].latestReturn.status` | string | En qué estado está la devolución. `pending`: en espera de la respuesta del riel simulado, con su dinero apartado; `completed`: el riel la liquidó y el dinero volvió al pagador; `rejected`: el riel la rechazó, su reserva, si tenía una, se liberó, y el pago se puede devolver otra vez. |
| `items[].orderedAt` | string (date-time) | Cuándo el riel simulado aceptó la orden del pagador; null cuando la transferencia no traía ese momento, o traía uno que no se pudo leer. |
| `items[].payer` | object | Quién pagó, tal como lo entregó el riel simulado. |
| `items[].payer.account` | string | La cuenta del pagador, enmascarada: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad); null cuando la transferencia no llevaba ninguna. |
| `items[].payer.name` | string | El nombre del pagador, tal como lo entregó el riel simulado; vacío cuando la transferencia no llevaba ninguno. |
| `items[].payer.participant` | string | El participante del pagador en el riel simulado, tal como lo nombró la transferencia; vacío cuando no nombró ninguno. |
| `items[].railTransactionId` | string | El identificador de la transacción en el riel simulado, único entre los pagos de la organización. |
| `items[].reason` | string | Por qué se rechazó o falló el pago; null para cualquier otro estado. `AC03`: la llave o la cuenta no nombra una billetera del participante receptor; `AC04`: la billetera está cerrada; `AM02`: el monto falta, no es positivo o supera el límite de un pago inmediato; `AM03`: la moneda no es COP; `AM05`: un identificador ya usado con otro contenido; `AB05`: el participante receptor no respondió a tiempo; `AB06`: el riel no terminó a tiempo; `MS03`: cualquier otro motivo. |
| `items[].receivedAt` | string (date-time) | Cuándo llegó la transferencia al libro mayor. |
| `items[].reference` | string | La referencia que llevaba la transferencia, como la de un código QR dinámico; null cuando no llevaba ninguna. |
| `items[].refundPendingAmount` | integer (int64) | Lo que mantienen aparte los reembolsos del pago que esperan al riel simulado, en la unidad menor de su moneda. Junto con `refundedAmount`, nunca supera `amount`. |
| `items[].refundedAmount` | integer (int64) | Lo que devolvieron los reembolsos completados del pago, en la unidad menor de su moneda. |
| `items[].releaseHoldId` | string (uuid) | La reserva del plazo de liberación que mantiene aparte el neto hasta `availableAt`; null cuando no se apartó nada. |
| `items[].returnedAt` | string (date-time) | Cuándo una devolución completada devolvió el dinero; null salvo que el pago esté devuelto. |
| `items[].settledAt` | string (date-time) | Cuándo el libro mayor registró lo que liquidó el riel simulado; null salvo que el pago esté completado, sin aplicar o devuelto. |
| `items[].status` | string | En qué estado está el pago. `received`: nunca se ve, porque el libro mayor decide un pago en la transacción que lo registra; `accepted`: en espera de que el riel simulado lo liquide; `rejected`: el libro mayor lo rechazó, `reason` dice por qué, y no se movió dinero; `completed`: liquidado y acreditado en la billetera; `unapplied`: liquidado, pero la billetera estaba cerrada, así que el dinero espera en la cuenta 2600 para volver; `failed`: el riel no lo liquidó, `reason` dice por qué; `returned`: una devolución completada le devolvió el dinero al pagador. |
| `items[].wallet` | object | La billetera que nombraba la llave; null cuando la llave no era una llave activa de una de las billeteras de la organización. |
| `items[].wallet.accountCode` | string | El código de la cuenta de la billetera en el plan de cuentas. |
| `items[].wallet.accountId` | string (uuid) | El identificador de la cuenta de la billetera en el libro mayor. |
| `items[].wallet.holderName` | string | El nombre del titular de la billetera. |
| `items[].wallet.id` | string (uuid) | El identificador de la billetera. |
| `nextCursor` | string | El cursor de la página siguiente, que se envía de vuelta como `cursor`; null en la última página. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payments?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000046",
      "status": "completed",
      "reason": null,
      "amount": 990000,
      "currency": "COP",
      "payer": {
        "name": "Jerónimo Arias (synthetic payer)",
        "account": "****0001",
        "participant": "900001"
      },
      "key": {
        "type": "mobile",
        "value": "3995550202"
      },
      "reference": null,
      "wallet": {
        "id": "019ae000-0000-7000-8000-000000000043",
        "holderName": "Café Demo Manila",
        "accountId": "019ae000-0000-7000-8000-000000000034",
        "accountCode": "2200.0000002"
      },
      "entryId": "019ae000-0000-7000-8000-000000000056",
      "railTransactionId": "019ae000-0000-7000-8000-000000000045",
      "endToEndId": "DEMOMKT0012",
      "orderedAt": "2026-12-02T15:05:00Z",
      "receivedAt": "2026-12-02T15:05:00Z",
      "decidedAt": "2026-12-02T15:05:00Z",
      "settledAt": "2026-12-02T15:05:00Z",
      "failedAt": null,
      "returnedAt": null,
      "charges": {
        "amount": 990000,
        "charged": 25453,
        "net": 964547,
        "currency": "COP",
        "creditedAt": "2026-12-02T15:05:00Z",
        "releaseDelaySeconds": 604800,
        "items": [
          {
            "number": 1,
            "concept": "fee",
            "tax": null,
            "name": null,
            "base": 990000,
            "rate": 900,
            "fixedAmount": 0,
            "minimumAmount": null,
            "maximumAmount": null,
            "calculatedAmount": 8910,
            "amount": 8910,
            "versionId": "019ae000-0000-7000-8000-000000000057",
            "ruleId": null
          },
          {
            "number": 2,
            "concept": "vat",
            "tax": null,
            "name": null,
            "base": 8910,
            "rate": 19000,
            "fixedAmount": null,
            "minimumAmount": null,
            "maximumAmount": null,
            "calculatedAmount": 1693,
            "amount": 1693,
            "versionId": "019ae000-0000-7000-8000-000000000058",
            "ruleId": null
          },
          {
            "number": 3,
            "concept": "withholding",
            "tax": "income",
            "name": "Income tax withholding (example rate)",
            "base": 990000,
            "rate": 1500,
            "fixedAmount": null,
            "minimumAmount": null,
            "maximumAmount": null,
            "calculatedAmount": 14850,
            "amount": 14850,
            "versionId": "019ae000-0000-7000-8000-000000000059",
            "ruleId": "019ae000-0000-7000-8000-000000000060"
          }
        ],
        "undoneAt": null,
        "undoneBy": null
      },
      "availableAt": "2026-12-09T15:05:00Z",
      "releaseHoldId": "019ae000-0000-7000-8000-000000000044",
      "latestReturn": null,
      "refundedAmount": 0,
      "refundPendingAmount": 0
    },
    {
      "id": "019ae000-0000-7000-8000-000000000035",
      "status": "completed",
      "reason": null,
      "amount": 4380000,
      "currency": "COP",
      "payer": {
        "name": "Natalia Bedoya (synthetic payer)",
        "account": "****0001",
        "participant": "900001"
      },
      "key": {
        "type": "mobile",
        "value": "3995550201"
      },
      "reference": null,
      "wallet": {
        "id": "019ae000-0000-7000-8000-000000000052",
        "holderName": "Flores Demo Santa Elena",
        "accountId": "019ae000-0000-7000-8000-000000000039",
        "accountCode": "2200.0000001"
      },
      "entryId": "019ae000-0000-7000-8000-000000000036",
      "railTransactionId": "019ae000-0000-7000-8000-000000000037",
      "endToEndId": "DEMOMKT0011",
      "orderedAt": "2026-12-02T15:05:00Z",
      "receivedAt": "2026-12-02T15:05:00Z",
      "decidedAt": "2026-12-02T15:05:00Z",
      "settledAt": "2026-12-02T15:05:00Z",
      "failedAt": null,
      "returnedAt": null,
      "charges": {
        "amount": 4380000,
        "charged": 163946,
        "net": 4216054,
        "currency": "COP",
        "creditedAt": "2026-12-02T15:05:00Z",
        "releaseDelaySeconds": 86400,
        "items": [
          {
            "number": 1,
            "concept": "fee",
            "tax": null,
            "name": null,
            "base": 4380000,
            "rate": 1200,
            "fixedAmount": 30000,
            "minimumAmount": null,
            "maximumAmount": null,
            "calculatedAmount": 82560,
            "amount": 82560,
            "versionId": "019ae000-0000-7000-8000-000000000061",
            "ruleId": null
          },
          {
            "number": 2,
            "concept": "vat",
            "tax": null,
            "name": null,
            "base": 82560,
            "rate": 19000,
            "fixedAmount": null,
            "minimumAmount": null,
            "maximumAmount": null,
            "calculatedAmount": 15686,
            "amount": 15686,
            "versionId": "019ae000-0000-7000-8000-000000000058",
            "ruleId": null
          },
          {
            "number": 3,
            "concept": "withholding",
            "tax": "income",
            "name": "Income tax withholding (example rate)",
            "base": 4380000,
            "rate": 1500,
            "fixedAmount": null,
            "minimumAmount": null,
            "maximumAmount": null,
            "calculatedAmount": 65700,
            "amount": 65700,
            "versionId": "019ae000-0000-7000-8000-000000000059",
            "ruleId": "019ae000-0000-7000-8000-000000000060"
          }
        ],
        "undoneAt": null,
        "undoneBy": null
      },
      "availableAt": "2026-12-03T15:00:02Z",
      "releaseHoldId": "019ae000-0000-7000-8000-000000000062",
      "latestReturn": null,
      "refundedAmount": 0,
      "refundPendingAmount": 0
    }
  ],
  "nextCursor": "EXAMPLE-cursor-4"
}
```

## `GET /api/v1/payments/{paymentId}`

**Obtiene un pago entrante**

Lee un pago entrante de la organización, con su billetera, sus cargos, su última devolución y lo que suman sus reembolsos.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `payments.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `paymentId` | ruta | string (uuid), obligatorio | El identificador del pago. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `amount` | integer (int64) | El monto del pago, en la unidad menor de su moneda; null solo para un pago rechazado cuyo monto no se pudo leer. |
| `availableAt` | string (date-time) | Cuándo el neto del pago quedó o queda disponible en la billetera, una vez que su plazo de liberación lo suelta; null cuando nada llegó a una billetera. |
| `charges` | object | Lo que se le cobró al pago cuando se acreditó en una billetera; null cuando su dinero no llegó a ninguna billetera, y para los pagos acreditados antes de que existieran los cargos. |
| `charges.amount` | integer (int64) | El monto del pago, en la unidad menor de su moneda; es igual a `net` más `charged`. |
| `charges.charged` | integer (int64) | Lo que cobró la organización, en la unidad menor de su moneda: la suma de los cargos. |
| `charges.creditedAt` | string (date-time) | Cuándo se acreditó el pago en la billetera; las tarifas vigentes en ese momento son las que se aplicaron. |
| `charges.currency` | string | La moneda, por su código ISO 4217. |
| `charges.items` | object[] | Los cargos: primero la comisión, luego su IVA, luego las retenciones; un cargo de 0 también aparece. Vacío en la billetera de un cliente, y cuando no había ninguna comisión vigente ni ninguna regla de retención activa. |
| `charges.items[].amount` | integer (int64) | Lo que se cobró, en la unidad menor de su moneda: `calculatedAmount`, o menos cuando los cargos no cupieron en el pago (las retenciones se toman primero, y luego la comisión se reduce con su IVA). Un cargo de 0 no deja ninguna línea en el asiento del pago. |
| `charges.items[].base` | integer (int64) | A qué se aplicó el porcentaje, en la unidad menor de su moneda: el monto del pago, para la comisión y las retenciones; la comisión cobrada, para el IVA. |
| `charges.items[].calculatedAmount` | integer (int64) | Lo que dio el porcentaje, redondeado con la mitad hacia arriba, en la unidad menor de su moneda; para la comisión, más su parte fija y dentro de su mínimo y su máximo. |
| `charges.items[].concept` | string | Qué es el cargo. `fee`: la comisión, acreditada en ingresos por comisiones (4100); `vat`: el IVA sobre la comisión, acreditado en IVA por pagar (2400); `withholding`: una retención, acreditada en retenciones por pagar (2500). |
| `charges.items[].fixedAmount` | integer (int64) | La parte fija de la comisión, sumada a lo que dio su porcentaje, en la unidad menor de su moneda; null para el IVA y las retenciones. |
| `charges.items[].maximumAmount` | integer (int64) | El máximo de la comisión, en la unidad menor de su moneda; null cuando la comisión no tiene, y para el IVA y las retenciones. |
| `charges.items[].minimumAmount` | integer (int64) | El mínimo de la comisión, en la unidad menor de su moneda; null cuando la comisión no tiene, y para el IVA y las retenciones. |
| `charges.items[].name` | string | El nombre de la regla de retención, tal como era cuando se aplicó; null para la comisión y su IVA. |
| `charges.items[].number` | integer (int32) | La posición del cargo entre los cargos del pago, desde 1: la comisión, luego su IVA, luego las retenciones. |
| `charges.items[].rate` | integer (int32) | El porcentaje que se aplicó a `base`, en milésimas de punto porcentual (1200 es 1,2 %). |
| `charges.items[].ruleId` | string (uuid) | La regla de retención de la que viene el cargo; null para la comisión y su IVA. |
| `charges.items[].tax` | string | El impuesto a título del cual se practica una retención, tal como lo etiqueta su regla; null para la comisión y su IVA. `income`: renta; `vat`: IVA; `ica`: ICA. |
| `charges.items[].versionId` | string (uuid) | La versión de la tarifa de la que viene el cargo: una versión de la comisión, del porcentaje de IVA o de la regla de retención. |
| `charges.net` | integer (int64) | Lo que conservó la billetera después de los cargos, en la unidad menor de su moneda. |
| `charges.releaseDelaySeconds` | integer (int64) | Cuánto tiempo mantiene aparte el neto el plazo de liberación después de que se acredita el pago, en segundos: 0 (disponible de inmediato) o de 60 a 2.592.000. Siempre 0 en la billetera de un cliente. |
| `charges.undoneAt` | string (date-time) | Cuándo una devolución completada deshizo los cargos; null hasta entonces. |
| `charges.undoneBy` | string (uuid) | El identificador de la devolución que deshizo los cargos; null hasta entonces. |
| `currency` | string | La moneda, por su código ISO 4217: COP para cada pago que aceptó el libro mayor; uno rechazado conserva lo que decía la transferencia, que puede estar vacío. |
| `decidedAt` | string (date-time) | Cuándo el libro mayor aceptó o rechazó el pago. |
| `endToEndId` | string | El identificador de extremo a extremo que llevaba la transferencia; vacío cuando no llevaba ninguno. |
| `entryId` | string (uuid) | El asiento que registró lo que liquidó el riel simulado, acreditando la billetera o, para un pago sin aplicar, la cuenta 2600; null salvo que el pago esté completado, sin aplicar o devuelto. |
| `failedAt` | string (date-time) | Cuándo falló el pago; null salvo que esté fallido. |
| `id` | string (uuid) | El identificador del pago. |
| `key` | object | La llave a la que pagó el pagador, tal como la nombró la transferencia. |
| `key.type` | string | El tipo de la llave a la que pagó el pagador, tal como lo nombró la transferencia, como `mobile`; vacío cuando no nombró ninguno. |
| `key.value` | string | El valor de la llave, tal como lo nombró la transferencia; el valor de una llave `document` va enmascarado: cuatro asteriscos y sus últimos caracteres. Vacío cuando no nombró ninguno. |
| `latestReturn` | object | La devolución del pago: la pendiente o la completada o, si no, la última rechazada; null cuando no tiene ninguna. |
| `latestReturn.amount` | integer (int64) | El monto entero del pago, que vuelve al pagador, en la unidad menor de su moneda. |
| `latestReturn.chargesAmount` | integer (int64) | Lo que la organización devuelve de lo que le cobró al pago, en la unidad menor de su moneda; 0 para un pago sin aplicar y cuando no se cobró nada. |
| `latestReturn.chargesEntryId` | string (uuid) | El asiento que devolvió lo que cobró la organización, desde las cuentas a las que fueron los cargos (4100, 2400, 2500) hacia la 1100; null hasta que la devolución se completa, y cuando `chargesAmount` es 0. |
| `latestReturn.currency` | string | La moneda, por su código ISO 4217. |
| `latestReturn.entryId` | string (uuid) | El asiento que retiró el dinero de donde esperaba: la captura de la reserva hacia la cuenta de compensación del riel (1100) o, para un pago sin aplicar, el asiento desde la 2600. Null hasta que la devolución se completa, y cuando el neto era cero. |
| `latestReturn.holdId` | string (uuid) | La reserva que mantiene aparte el neto de la billetera hasta que el riel simulado responde; null para un pago sin aplicar, cuyo dinero espera en la cuenta 2600, y cuando el neto era cero. |
| `latestReturn.id` | string (uuid) | El identificador de la devolución. |
| `latestReturn.reason` | string | Por qué el pago vuelve a su pagador; viaja al riel simulado con la devolución. `requested_by_holder`: el titular de la billetera lo pidió; `not_recognized`: el titular no reconoce el pago; `duplicate_payment`: el pagador pagó lo mismo dos veces; `suspected_fraud`: el pago parece fraudulento; `wallet_closed`: la billetera estaba cerrada cuando llegó el dinero (un pago sin aplicar); `other`: otro motivo. |
| `latestReturn.rejectionReason` | string | Por qué el riel simulado rechazó la devolución; null salvo que esté rechazada. `AC03` y `AC04`: no se usan para las devoluciones; `AM02`: el monto falta, no es positivo o es más de lo que al riel le queda por devolver del pago; `AM03`: la moneda no es COP; `AM05`: el identificador del mensaje de la devolución ya se usó con otro contenido; `AB05` y `AB06`: no se usan para las devoluciones; `MS03`: cualquier otro motivo. |
| `latestReturn.requestedAt` | string (date-time) | Cuándo se pidió la devolución. |
| `latestReturn.requestedBy` | string (uuid) | Quién pidió la devolución: el identificador de un miembro o de un token de API. |
| `latestReturn.requestedByKind` | string | El tipo de actor que es `requestedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `latestReturn.resolvedAt` | string (date-time) | Cuándo la respuesta del riel simulado resolvió la devolución; null mientras está pendiente. |
| `latestReturn.status` | string | En qué estado está la devolución. `pending`: en espera de la respuesta del riel simulado, con su dinero apartado; `completed`: el riel la liquidó y el dinero volvió al pagador; `rejected`: el riel la rechazó, su reserva, si tenía una, se liberó, y el pago se puede devolver otra vez. |
| `orderedAt` | string (date-time) | Cuándo el riel simulado aceptó la orden del pagador; null cuando la transferencia no traía ese momento, o traía uno que no se pudo leer. |
| `payer` | object | Quién pagó, tal como lo entregó el riel simulado. |
| `payer.account` | string | La cuenta del pagador, enmascarada: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad); null cuando la transferencia no llevaba ninguna. |
| `payer.name` | string | El nombre del pagador, tal como lo entregó el riel simulado; vacío cuando la transferencia no llevaba ninguno. |
| `payer.participant` | string | El participante del pagador en el riel simulado, tal como lo nombró la transferencia; vacío cuando no nombró ninguno. |
| `railTransactionId` | string | El identificador de la transacción en el riel simulado, único entre los pagos de la organización. |
| `reason` | string | Por qué se rechazó o falló el pago; null para cualquier otro estado. `AC03`: la llave o la cuenta no nombra una billetera del participante receptor; `AC04`: la billetera está cerrada; `AM02`: el monto falta, no es positivo o supera el límite de un pago inmediato; `AM03`: la moneda no es COP; `AM05`: un identificador ya usado con otro contenido; `AB05`: el participante receptor no respondió a tiempo; `AB06`: el riel no terminó a tiempo; `MS03`: cualquier otro motivo. |
| `receivedAt` | string (date-time) | Cuándo llegó la transferencia al libro mayor. |
| `reference` | string | La referencia que llevaba la transferencia, como la de un código QR dinámico; null cuando no llevaba ninguna. |
| `refundPendingAmount` | integer (int64) | Lo que mantienen aparte los reembolsos del pago que esperan al riel simulado, en la unidad menor de su moneda. Junto con `refundedAmount`, nunca supera `amount`. |
| `refundedAmount` | integer (int64) | Lo que devolvieron los reembolsos completados del pago, en la unidad menor de su moneda. |
| `releaseHoldId` | string (uuid) | La reserva del plazo de liberación que mantiene aparte el neto hasta `availableAt`; null cuando no se apartó nada. |
| `returnedAt` | string (date-time) | Cuándo una devolución completada devolvió el dinero; null salvo que el pago esté devuelto. |
| `settledAt` | string (date-time) | Cuándo el libro mayor registró lo que liquidó el riel simulado; null salvo que el pago esté completado, sin aplicar o devuelto. |
| `status` | string | En qué estado está el pago. `received`: nunca se ve, porque el libro mayor decide un pago en la transacción que lo registra; `accepted`: en espera de que el riel simulado lo liquide; `rejected`: el libro mayor lo rechazó, `reason` dice por qué, y no se movió dinero; `completed`: liquidado y acreditado en la billetera; `unapplied`: liquidado, pero la billetera estaba cerrada, así que el dinero espera en la cuenta 2600 para volver; `failed`: el riel no lo liquidó, `reason` dice por qué; `returned`: una devolución completada le devolvió el dinero al pagador. |
| `wallet` | object | La billetera que nombraba la llave; null cuando la llave no era una llave activa de una de las billeteras de la organización. |
| `wallet.accountCode` | string | El código de la cuenta de la billetera en el plan de cuentas. |
| `wallet.accountId` | string (uuid) | El identificador de la cuenta de la billetera en el libro mayor. |
| `wallet.holderName` | string | El nombre del titular de la billetera. |
| `wallet.id` | string (uuid) | El identificador de la billetera. |

**Errores**

Propios: [`payment-not-found`](../problems.md#payment-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payments/019ae000-0000-7000-8000-000000000035"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000035",
  "status": "completed",
  "reason": null,
  "amount": 4380000,
  "currency": "COP",
  "payer": {
    "name": "Natalia Bedoya (synthetic payer)",
    "account": "****0001",
    "participant": "900001"
  },
  "key": {
    "type": "mobile",
    "value": "3995550201"
  },
  "reference": null,
  "wallet": {
    "id": "019ae000-0000-7000-8000-000000000052",
    "holderName": "Flores Demo Santa Elena",
    "accountId": "019ae000-0000-7000-8000-000000000039",
    "accountCode": "2200.0000001"
  },
  "entryId": "019ae000-0000-7000-8000-000000000036",
  "railTransactionId": "019ae000-0000-7000-8000-000000000037",
  "endToEndId": "DEMOMKT0011",
  "orderedAt": "2026-12-02T15:05:00Z",
  "receivedAt": "2026-12-02T15:05:00Z",
  "decidedAt": "2026-12-02T15:05:00Z",
  "settledAt": "2026-12-02T15:05:00Z",
  "failedAt": null,
  "returnedAt": null,
  "charges": {
    "amount": 4380000,
    "charged": 163946,
    "net": 4216054,
    "currency": "COP",
    "creditedAt": "2026-12-02T15:05:00Z",
    "releaseDelaySeconds": 86400,
    "items": [
      {
        "number": 1,
        "concept": "fee",
        "tax": null,
        "name": null,
        "base": 4380000,
        "rate": 1200,
        "fixedAmount": 30000,
        "minimumAmount": null,
        "maximumAmount": null,
        "calculatedAmount": 82560,
        "amount": 82560,
        "versionId": "019ae000-0000-7000-8000-000000000061",
        "ruleId": null
      },
      {
        "number": 2,
        "concept": "vat",
        "tax": null,
        "name": null,
        "base": 82560,
        "rate": 19000,
        "fixedAmount": null,
        "minimumAmount": null,
        "maximumAmount": null,
        "calculatedAmount": 15686,
        "amount": 15686,
        "versionId": "019ae000-0000-7000-8000-000000000058",
        "ruleId": null
      },
      {
        "number": 3,
        "concept": "withholding",
        "tax": "income",
        "name": "Income tax withholding (example rate)",
        "base": 4380000,
        "rate": 1500,
        "fixedAmount": null,
        "minimumAmount": null,
        "maximumAmount": null,
        "calculatedAmount": 65700,
        "amount": 65700,
        "versionId": "019ae000-0000-7000-8000-000000000059",
        "ruleId": "019ae000-0000-7000-8000-000000000060"
      }
    ],
    "undoneAt": null,
    "undoneBy": null
  },
  "availableAt": "2026-12-03T15:00:02Z",
  "releaseHoldId": "019ae000-0000-7000-8000-000000000062",
  "latestReturn": null,
  "refundedAmount": 0,
  "refundPendingAmount": 0
}
```

## `GET /api/v1/payments/{paymentId}/refunds`

**Lista los reembolsos de un pago**

Lee cada reembolso de uno de los pagos entrantes de la organización, sea cual sea su estado.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `payments.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `paymentId` | ruta | string (uuid), obligatorio | El identificador del pago. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Los reembolsos del pago, primero el más antiguo. |
| `items[].amount` | integer (int64) | El monto que vuelve al pagador, en la unidad menor de su moneda. |
| `items[].currency` | string | La moneda, por su código ISO 4217. |
| `items[].entryId` | string (uuid) | El asiento que capturó la reserva hacia la cuenta de compensación del riel (1100); null salvo que el reembolso esté completado. |
| `items[].holdId` | string (uuid) | La reserva que mantiene aparte el monto del reembolso en la billetera hasta que el riel simulado responde. |
| `items[].id` | string (uuid) | El identificador del reembolso. |
| `items[].paymentId` | string (uuid) | El identificador del pago que reembolsa. |
| `items[].reason` | string | Por qué la organización reembolsa el pago; viaja al riel simulado con el reembolso. `requested_by_payer`: el pagador lo pidió; `goods_returned`: la mercancía se devolvió; `order_cancelled`: el pedido se canceló; `overpayment`: el pagador pagó de más; `other`: otro motivo. |
| `items[].rejectionReason` | string | Por qué el riel simulado rechazó el reembolso; null salvo que esté rechazado. `AC03` y `AC04`: no se usan para los reembolsos; `AM02`: el monto falta, no es positivo o es más de lo que al riel le queda por devolver del pago; `AM03`: la moneda no es COP; `AM05`: el identificador del mensaje del reembolso ya se usó con otro contenido; `AB05` y `AB06`: no se usan para los reembolsos; `MS03`: cualquier otro motivo. |
| `items[].requestedAt` | string (date-time) | Cuándo se pidió el reembolso. |
| `items[].requestedBy` | string (uuid) | Quién pidió el reembolso: el identificador de un miembro o de un token de API. |
| `items[].requestedByKind` | string | El tipo de actor que es `requestedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `items[].resolvedAt` | string (date-time) | Cuándo la respuesta del riel simulado resolvió el reembolso; null mientras está pendiente. |
| `items[].status` | string | En qué estado está el reembolso. `pending`: en espera de la respuesta del riel simulado, con su monto apartado en la billetera; `completed`: el riel lo liquidó y el dinero volvió al pagador; `rejected`: el riel lo rechazó y su reserva se liberó. |

**Errores**

Propios: [`payment-not-found`](../problems.md#payment-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payments/019ae000-0000-7000-8000-000000000035/refunds"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000063",
      "paymentId": "019ae000-0000-7000-8000-000000000035",
      "status": "completed",
      "reason": "goods_returned",
      "amount": 1500000,
      "currency": "COP",
      "requestedAt": "2026-12-02T15:14:30Z",
      "requestedBy": "019ae000-0000-7000-8000-000000000003",
      "requestedByKind": "token",
      "resolvedAt": "2026-12-02T15:14:30Z",
      "rejectionReason": null,
      "holdId": "019ae000-0000-7000-8000-000000000064",
      "entryId": "019ae000-0000-7000-8000-000000000065"
    }
  ]
}
```

## `POST /api/v1/payments/{paymentId}/refunds`

**Reembolsa una parte o todo un pago a su pagador**

Envía de vuelta a su pagador una parte o la totalidad de un pago completado, por el riel simulado de pagos inmediatos; un pago puede tener varios reembolsos, y sus cargos quedan como estaban. Primero, el monto se aparta en la billetera con una reserva, de lo disponible: el dinero que el plazo de liberación mantiene aparte no cuenta, y no se envía nada si el monto no está. Un pago devuelto entero, o con una devolución en espera del riel, no se reembolsa, y sus reembolsos pendientes y completados nunca suman más que su monto. Cuando el riel liquida el reembolso, la reserva se captura hacia la cuenta de compensación del riel (1100); cuando lo rechaza, la reserva se libera; sin respuesta, el reembolso sigue pendiente hasta que el libro mayor le pregunta otra vez al riel. Responde 201 con el reembolso tal como lo dejó el riel.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `payments.refund`; una sesión o un token de API | obligatorio | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `paymentId` | ruta | string (uuid), obligatorio | El identificador del pago. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string, obligatorio | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. Obligatoria: una solicitud sin ella se responde con 400 idempotency-key-required. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `amount` | integer (int64), obligatorio | El monto que vuelve al pagador, en la unidad menor de su moneda: de 1 a lo que queda por reembolsar, el monto del pago menos sus reembolsos pendientes y completados. |
| `reason` | string, obligatorio | Por qué la organización reembolsa el pago; viaja al riel simulado con el reembolso. `requested_by_payer`: el pagador lo pidió; `goods_returned`: la mercancía se devolvió; `order_cancelled`: el pedido se canceló; `overpayment`: el pagador pagó de más; `other`: otro motivo. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `amount` | integer (int64) | El monto que vuelve al pagador, en la unidad menor de su moneda. |
| `currency` | string | La moneda, por su código ISO 4217. |
| `entryId` | string (uuid) | El asiento que capturó la reserva hacia la cuenta de compensación del riel (1100); null salvo que el reembolso esté completado. |
| `holdId` | string (uuid) | La reserva que mantiene aparte el monto del reembolso en la billetera hasta que el riel simulado responde. |
| `id` | string (uuid) | El identificador del reembolso. |
| `paymentId` | string (uuid) | El identificador del pago que reembolsa. |
| `reason` | string | Por qué la organización reembolsa el pago; viaja al riel simulado con el reembolso. `requested_by_payer`: el pagador lo pidió; `goods_returned`: la mercancía se devolvió; `order_cancelled`: el pedido se canceló; `overpayment`: el pagador pagó de más; `other`: otro motivo. |
| `rejectionReason` | string | Por qué el riel simulado rechazó el reembolso; null salvo que esté rechazado. `AC03` y `AC04`: no se usan para los reembolsos; `AM02`: el monto falta, no es positivo o es más de lo que al riel le queda por devolver del pago; `AM03`: la moneda no es COP; `AM05`: el identificador del mensaje del reembolso ya se usó con otro contenido; `AB05` y `AB06`: no se usan para los reembolsos; `MS03`: cualquier otro motivo. |
| `requestedAt` | string (date-time) | Cuándo se pidió el reembolso. |
| `requestedBy` | string (uuid) | Quién pidió el reembolso: el identificador de un miembro o de un token de API. |
| `requestedByKind` | string | El tipo de actor que es `requestedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `resolvedAt` | string (date-time) | Cuándo la respuesta del riel simulado resolvió el reembolso; null mientras está pendiente. |
| `status` | string | En qué estado está el reembolso. `pending`: en espera de la respuesta del riel simulado, con su monto apartado en la billetera; `completed`: el riel lo liquidó y el dinero volvió al pagador; `rejected`: el riel lo rechazó y su reserva se liberó. |

**Errores**

Propios: [`payment-not-found`](../problems.md#payment-not-found) (404), [`payment-not-refundable`](../problems.md#payment-not-refundable) (409), [`refund-exceeds-payment`](../problems.md#refund-exceeds-payment) (409), [`account-takes-no-holds`](../problems.md#account-takes-no-holds) (422), [`insufficient-available-funds`](../problems.md#insufficient-available-funds) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave obligatoria.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-refund-0001' -H 'Content-Type: application/json' "$API/payments/019ae000-0000-7000-8000-000000000035/refunds" \
  -d '{"amount":1500000,"reason":"goods_returned"}'
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000063",
  "paymentId": "019ae000-0000-7000-8000-000000000035",
  "status": "completed",
  "reason": "goods_returned",
  "amount": 1500000,
  "currency": "COP",
  "requestedAt": "2026-12-02T15:14:30Z",
  "requestedBy": "019ae000-0000-7000-8000-000000000003",
  "requestedByKind": "token",
  "resolvedAt": "2026-12-02T15:14:30Z",
  "rejectionReason": null,
  "holdId": "019ae000-0000-7000-8000-000000000064",
  "entryId": "019ae000-0000-7000-8000-000000000065"
}
```

## `GET /api/v1/payments/{paymentId}/refunds/{refundId}`

**Obtiene un reembolso de un pago**

Lee un reembolso de uno de los pagos entrantes de la organización.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `payments.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `paymentId` | ruta | string (uuid), obligatorio | El identificador del pago. |
| `refundId` | ruta | string (uuid), obligatorio | El identificador del reembolso. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `amount` | integer (int64) | El monto que vuelve al pagador, en la unidad menor de su moneda. |
| `currency` | string | La moneda, por su código ISO 4217. |
| `entryId` | string (uuid) | El asiento que capturó la reserva hacia la cuenta de compensación del riel (1100); null salvo que el reembolso esté completado. |
| `holdId` | string (uuid) | La reserva que mantiene aparte el monto del reembolso en la billetera hasta que el riel simulado responde. |
| `id` | string (uuid) | El identificador del reembolso. |
| `paymentId` | string (uuid) | El identificador del pago que reembolsa. |
| `reason` | string | Por qué la organización reembolsa el pago; viaja al riel simulado con el reembolso. `requested_by_payer`: el pagador lo pidió; `goods_returned`: la mercancía se devolvió; `order_cancelled`: el pedido se canceló; `overpayment`: el pagador pagó de más; `other`: otro motivo. |
| `rejectionReason` | string | Por qué el riel simulado rechazó el reembolso; null salvo que esté rechazado. `AC03` y `AC04`: no se usan para los reembolsos; `AM02`: el monto falta, no es positivo o es más de lo que al riel le queda por devolver del pago; `AM03`: la moneda no es COP; `AM05`: el identificador del mensaje del reembolso ya se usó con otro contenido; `AB05` y `AB06`: no se usan para los reembolsos; `MS03`: cualquier otro motivo. |
| `requestedAt` | string (date-time) | Cuándo se pidió el reembolso. |
| `requestedBy` | string (uuid) | Quién pidió el reembolso: el identificador de un miembro o de un token de API. |
| `requestedByKind` | string | El tipo de actor que es `requestedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `resolvedAt` | string (date-time) | Cuándo la respuesta del riel simulado resolvió el reembolso; null mientras está pendiente. |
| `status` | string | En qué estado está el reembolso. `pending`: en espera de la respuesta del riel simulado, con su monto apartado en la billetera; `completed`: el riel lo liquidó y el dinero volvió al pagador; `rejected`: el riel lo rechazó y su reserva se liberó. |

**Errores**

Propios: [`payment-not-found`](../problems.md#payment-not-found) (404), [`refund-not-found`](../problems.md#refund-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/payments/019ae000-0000-7000-8000-000000000035/refunds/019ae000-0000-7000-8000-000000000063"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000063",
  "paymentId": "019ae000-0000-7000-8000-000000000035",
  "status": "completed",
  "reason": "goods_returned",
  "amount": 1500000,
  "currency": "COP",
  "requestedAt": "2026-12-02T15:14:30Z",
  "requestedBy": "019ae000-0000-7000-8000-000000000003",
  "requestedByKind": "token",
  "resolvedAt": "2026-12-02T15:14:30Z",
  "rejectionReason": null,
  "holdId": "019ae000-0000-7000-8000-000000000064",
  "entryId": "019ae000-0000-7000-8000-000000000065"
}
```

## `POST /api/v1/payments/{paymentId}/return`

**Devuelve entero un pago entrante a su pagador**

Envía de vuelta a su pagador el pago entero, por el riel simulado de pagos inmediatos, una sola vez: solo se devuelve un pago completado o sin aplicar que no tenga reembolsos pendientes ni completados. Primero, el neto de un pago completado se aparta en la billetera con una reserva, en lugar de la reserva del plazo de liberación si alguna todavía lo mantiene aparte, y no se envía nada si el neto no está disponible. Cuando el riel liquida la devolución, la reserva se captura hacia la cuenta de compensación del riel (1100), o el dinero de un pago sin aplicar va allí desde la 2600, los cargos se deshacen y se devuelven desde la 4100, la 2400 y la 2500, y el pago queda devuelto. Cuando el riel la rechaza, la reserva se libera, los cargos se quedan y el pago se puede devolver otra vez; sin respuesta, la devolución sigue pendiente, con su dinero aparte, hasta que el libro mayor le pregunta otra vez al riel. Responde con el pago y su última devolución, los dos tal como los dejó el riel.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `payments.return`; una sesión o un token de API | obligatorio | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `paymentId` | ruta | string (uuid), obligatorio | El identificador del pago. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string, obligatorio | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. Obligatoria: una solicitud sin ella se responde con 400 idempotency-key-required. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `reason` | string, obligatorio | Por qué el pago vuelve a su pagador; viaja al riel simulado con la devolución. `requested_by_holder`: el titular de la billetera lo pidió; `not_recognized`: el titular no reconoce el pago; `duplicate_payment`: el pagador pagó lo mismo dos veces; `suspected_fraud`: el pago parece fraudulento; `wallet_closed`: la billetera estaba cerrada cuando llegó el dinero (un pago sin aplicar); `other`: otro motivo. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `amount` | integer (int64) | El monto del pago, en la unidad menor de su moneda; null solo para un pago rechazado cuyo monto no se pudo leer. |
| `availableAt` | string (date-time) | Cuándo el neto del pago quedó o queda disponible en la billetera, una vez que su plazo de liberación lo suelta; null cuando nada llegó a una billetera. |
| `charges` | object | Lo que se le cobró al pago cuando se acreditó en una billetera; null cuando su dinero no llegó a ninguna billetera, y para los pagos acreditados antes de que existieran los cargos. |
| `charges.amount` | integer (int64) | El monto del pago, en la unidad menor de su moneda; es igual a `net` más `charged`. |
| `charges.charged` | integer (int64) | Lo que cobró la organización, en la unidad menor de su moneda: la suma de los cargos. |
| `charges.creditedAt` | string (date-time) | Cuándo se acreditó el pago en la billetera; las tarifas vigentes en ese momento son las que se aplicaron. |
| `charges.currency` | string | La moneda, por su código ISO 4217. |
| `charges.items` | object[] | Los cargos: primero la comisión, luego su IVA, luego las retenciones; un cargo de 0 también aparece. Vacío en la billetera de un cliente, y cuando no había ninguna comisión vigente ni ninguna regla de retención activa. |
| `charges.items[].amount` | integer (int64) | Lo que se cobró, en la unidad menor de su moneda: `calculatedAmount`, o menos cuando los cargos no cupieron en el pago (las retenciones se toman primero, y luego la comisión se reduce con su IVA). Un cargo de 0 no deja ninguna línea en el asiento del pago. |
| `charges.items[].base` | integer (int64) | A qué se aplicó el porcentaje, en la unidad menor de su moneda: el monto del pago, para la comisión y las retenciones; la comisión cobrada, para el IVA. |
| `charges.items[].calculatedAmount` | integer (int64) | Lo que dio el porcentaje, redondeado con la mitad hacia arriba, en la unidad menor de su moneda; para la comisión, más su parte fija y dentro de su mínimo y su máximo. |
| `charges.items[].concept` | string | Qué es el cargo. `fee`: la comisión, acreditada en ingresos por comisiones (4100); `vat`: el IVA sobre la comisión, acreditado en IVA por pagar (2400); `withholding`: una retención, acreditada en retenciones por pagar (2500). |
| `charges.items[].fixedAmount` | integer (int64) | La parte fija de la comisión, sumada a lo que dio su porcentaje, en la unidad menor de su moneda; null para el IVA y las retenciones. |
| `charges.items[].maximumAmount` | integer (int64) | El máximo de la comisión, en la unidad menor de su moneda; null cuando la comisión no tiene, y para el IVA y las retenciones. |
| `charges.items[].minimumAmount` | integer (int64) | El mínimo de la comisión, en la unidad menor de su moneda; null cuando la comisión no tiene, y para el IVA y las retenciones. |
| `charges.items[].name` | string | El nombre de la regla de retención, tal como era cuando se aplicó; null para la comisión y su IVA. |
| `charges.items[].number` | integer (int32) | La posición del cargo entre los cargos del pago, desde 1: la comisión, luego su IVA, luego las retenciones. |
| `charges.items[].rate` | integer (int32) | El porcentaje que se aplicó a `base`, en milésimas de punto porcentual (1200 es 1,2 %). |
| `charges.items[].ruleId` | string (uuid) | La regla de retención de la que viene el cargo; null para la comisión y su IVA. |
| `charges.items[].tax` | string | El impuesto a título del cual se practica una retención, tal como lo etiqueta su regla; null para la comisión y su IVA. `income`: renta; `vat`: IVA; `ica`: ICA. |
| `charges.items[].versionId` | string (uuid) | La versión de la tarifa de la que viene el cargo: una versión de la comisión, del porcentaje de IVA o de la regla de retención. |
| `charges.net` | integer (int64) | Lo que conservó la billetera después de los cargos, en la unidad menor de su moneda. |
| `charges.releaseDelaySeconds` | integer (int64) | Cuánto tiempo mantiene aparte el neto el plazo de liberación después de que se acredita el pago, en segundos: 0 (disponible de inmediato) o de 60 a 2.592.000. Siempre 0 en la billetera de un cliente. |
| `charges.undoneAt` | string (date-time) | Cuándo una devolución completada deshizo los cargos; null hasta entonces. |
| `charges.undoneBy` | string (uuid) | El identificador de la devolución que deshizo los cargos; null hasta entonces. |
| `currency` | string | La moneda, por su código ISO 4217: COP para cada pago que aceptó el libro mayor; uno rechazado conserva lo que decía la transferencia, que puede estar vacío. |
| `decidedAt` | string (date-time) | Cuándo el libro mayor aceptó o rechazó el pago. |
| `endToEndId` | string | El identificador de extremo a extremo que llevaba la transferencia; vacío cuando no llevaba ninguno. |
| `entryId` | string (uuid) | El asiento que registró lo que liquidó el riel simulado, acreditando la billetera o, para un pago sin aplicar, la cuenta 2600; null salvo que el pago esté completado, sin aplicar o devuelto. |
| `failedAt` | string (date-time) | Cuándo falló el pago; null salvo que esté fallido. |
| `id` | string (uuid) | El identificador del pago. |
| `key` | object | La llave a la que pagó el pagador, tal como la nombró la transferencia. |
| `key.type` | string | El tipo de la llave a la que pagó el pagador, tal como lo nombró la transferencia, como `mobile`; vacío cuando no nombró ninguno. |
| `key.value` | string | El valor de la llave, tal como lo nombró la transferencia; el valor de una llave `document` va enmascarado: cuatro asteriscos y sus últimos caracteres. Vacío cuando no nombró ninguno. |
| `latestReturn` | object | La devolución del pago: la pendiente o la completada o, si no, la última rechazada; null cuando no tiene ninguna. |
| `latestReturn.amount` | integer (int64) | El monto entero del pago, que vuelve al pagador, en la unidad menor de su moneda. |
| `latestReturn.chargesAmount` | integer (int64) | Lo que la organización devuelve de lo que le cobró al pago, en la unidad menor de su moneda; 0 para un pago sin aplicar y cuando no se cobró nada. |
| `latestReturn.chargesEntryId` | string (uuid) | El asiento que devolvió lo que cobró la organización, desde las cuentas a las que fueron los cargos (4100, 2400, 2500) hacia la 1100; null hasta que la devolución se completa, y cuando `chargesAmount` es 0. |
| `latestReturn.currency` | string | La moneda, por su código ISO 4217. |
| `latestReturn.entryId` | string (uuid) | El asiento que retiró el dinero de donde esperaba: la captura de la reserva hacia la cuenta de compensación del riel (1100) o, para un pago sin aplicar, el asiento desde la 2600. Null hasta que la devolución se completa, y cuando el neto era cero. |
| `latestReturn.holdId` | string (uuid) | La reserva que mantiene aparte el neto de la billetera hasta que el riel simulado responde; null para un pago sin aplicar, cuyo dinero espera en la cuenta 2600, y cuando el neto era cero. |
| `latestReturn.id` | string (uuid) | El identificador de la devolución. |
| `latestReturn.reason` | string | Por qué el pago vuelve a su pagador; viaja al riel simulado con la devolución. `requested_by_holder`: el titular de la billetera lo pidió; `not_recognized`: el titular no reconoce el pago; `duplicate_payment`: el pagador pagó lo mismo dos veces; `suspected_fraud`: el pago parece fraudulento; `wallet_closed`: la billetera estaba cerrada cuando llegó el dinero (un pago sin aplicar); `other`: otro motivo. |
| `latestReturn.rejectionReason` | string | Por qué el riel simulado rechazó la devolución; null salvo que esté rechazada. `AC03` y `AC04`: no se usan para las devoluciones; `AM02`: el monto falta, no es positivo o es más de lo que al riel le queda por devolver del pago; `AM03`: la moneda no es COP; `AM05`: el identificador del mensaje de la devolución ya se usó con otro contenido; `AB05` y `AB06`: no se usan para las devoluciones; `MS03`: cualquier otro motivo. |
| `latestReturn.requestedAt` | string (date-time) | Cuándo se pidió la devolución. |
| `latestReturn.requestedBy` | string (uuid) | Quién pidió la devolución: el identificador de un miembro o de un token de API. |
| `latestReturn.requestedByKind` | string | El tipo de actor que es `requestedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `latestReturn.resolvedAt` | string (date-time) | Cuándo la respuesta del riel simulado resolvió la devolución; null mientras está pendiente. |
| `latestReturn.status` | string | En qué estado está la devolución. `pending`: en espera de la respuesta del riel simulado, con su dinero apartado; `completed`: el riel la liquidó y el dinero volvió al pagador; `rejected`: el riel la rechazó, su reserva, si tenía una, se liberó, y el pago se puede devolver otra vez. |
| `orderedAt` | string (date-time) | Cuándo el riel simulado aceptó la orden del pagador; null cuando la transferencia no traía ese momento, o traía uno que no se pudo leer. |
| `payer` | object | Quién pagó, tal como lo entregó el riel simulado. |
| `payer.account` | string | La cuenta del pagador, enmascarada: cuatro asteriscos y sus últimos caracteres (como mucho cuatro, y nunca más de la mitad); null cuando la transferencia no llevaba ninguna. |
| `payer.name` | string | El nombre del pagador, tal como lo entregó el riel simulado; vacío cuando la transferencia no llevaba ninguno. |
| `payer.participant` | string | El participante del pagador en el riel simulado, tal como lo nombró la transferencia; vacío cuando no nombró ninguno. |
| `railTransactionId` | string | El identificador de la transacción en el riel simulado, único entre los pagos de la organización. |
| `reason` | string | Por qué se rechazó o falló el pago; null para cualquier otro estado. `AC03`: la llave o la cuenta no nombra una billetera del participante receptor; `AC04`: la billetera está cerrada; `AM02`: el monto falta, no es positivo o supera el límite de un pago inmediato; `AM03`: la moneda no es COP; `AM05`: un identificador ya usado con otro contenido; `AB05`: el participante receptor no respondió a tiempo; `AB06`: el riel no terminó a tiempo; `MS03`: cualquier otro motivo. |
| `receivedAt` | string (date-time) | Cuándo llegó la transferencia al libro mayor. |
| `reference` | string | La referencia que llevaba la transferencia, como la de un código QR dinámico; null cuando no llevaba ninguna. |
| `refundPendingAmount` | integer (int64) | Lo que mantienen aparte los reembolsos del pago que esperan al riel simulado, en la unidad menor de su moneda. Junto con `refundedAmount`, nunca supera `amount`. |
| `refundedAmount` | integer (int64) | Lo que devolvieron los reembolsos completados del pago, en la unidad menor de su moneda. |
| `releaseHoldId` | string (uuid) | La reserva del plazo de liberación que mantiene aparte el neto hasta `availableAt`; null cuando no se apartó nada. |
| `returnedAt` | string (date-time) | Cuándo una devolución completada devolvió el dinero; null salvo que el pago esté devuelto. |
| `settledAt` | string (date-time) | Cuándo el libro mayor registró lo que liquidó el riel simulado; null salvo que el pago esté completado, sin aplicar o devuelto. |
| `status` | string | En qué estado está el pago. `received`: nunca se ve, porque el libro mayor decide un pago en la transacción que lo registra; `accepted`: en espera de que el riel simulado lo liquide; `rejected`: el libro mayor lo rechazó, `reason` dice por qué, y no se movió dinero; `completed`: liquidado y acreditado en la billetera; `unapplied`: liquidado, pero la billetera estaba cerrada, así que el dinero espera en la cuenta 2600 para volver; `failed`: el riel no lo liquidó, `reason` dice por qué; `returned`: una devolución completada le devolvió el dinero al pagador. |
| `wallet` | object | La billetera que nombraba la llave; null cuando la llave no era una llave activa de una de las billeteras de la organización. |
| `wallet.accountCode` | string | El código de la cuenta de la billetera en el plan de cuentas. |
| `wallet.accountId` | string (uuid) | El identificador de la cuenta de la billetera en el libro mayor. |
| `wallet.holderName` | string | El nombre del titular de la billetera. |
| `wallet.id` | string (uuid) | El identificador de la billetera. |

**Errores**

Propios: [`payment-not-found`](../problems.md#payment-not-found) (404), [`payment-already-returned`](../problems.md#payment-already-returned) (409), [`payment-return-in-progress`](../problems.md#payment-return-in-progress) (409), [`payment-not-returnable`](../problems.md#payment-not-returnable) (409), [`payment-has-refunds`](../problems.md#payment-has-refunds) (409), [`account-takes-no-holds`](../problems.md#account-takes-no-holds) (422), [`insufficient-available-funds`](../problems.md#insufficient-available-funds) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave obligatoria.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-return-0001' -H 'Content-Type: application/json' "$API/payments/019ae000-0000-7000-8000-000000000066/return" \
  -d '{"reason":"requested_by_holder"}'
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000066",
  "status": "returned",
  "reason": null,
  "amount": 12000000,
  "currency": "COP",
  "payer": {
    "name": "Carolina Agudelo (synthetic payer)",
    "account": "****0001",
    "participant": "900001"
  },
  "key": {
    "type": "mobile",
    "value": "3995550201"
  },
  "reference": null,
  "wallet": {
    "id": "019ae000-0000-7000-8000-000000000052",
    "holderName": "Flores Demo Santa Elena",
    "accountId": "019ae000-0000-7000-8000-000000000039",
    "accountCode": "2200.0000001"
  },
  "entryId": "019ae000-0000-7000-8000-000000000067",
  "railTransactionId": "019ae000-0000-7000-8000-000000000032",
  "endToEndId": "DEMOMKT0009",
  "orderedAt": "2026-12-02T15:05:00Z",
  "receivedAt": "2026-12-02T15:05:00Z",
  "decidedAt": "2026-12-02T15:05:00Z",
  "settledAt": "2026-12-02T15:05:00Z",
  "failedAt": null,
  "returnedAt": "2026-12-02T15:14:45Z",
  "charges": {
    "amount": 12000000,
    "charged": 387060,
    "net": 11612940,
    "currency": "COP",
    "creditedAt": "2026-12-02T15:05:00Z",
    "releaseDelaySeconds": 86400,
    "items": [
      {
        "number": 1,
        "concept": "fee",
        "tax": null,
        "name": null,
        "base": 12000000,
        "rate": 1200,
        "fixedAmount": 30000,
        "minimumAmount": null,
        "maximumAmount": null,
        "calculatedAmount": 174000,
        "amount": 174000,
        "versionId": "019ae000-0000-7000-8000-000000000061",
        "ruleId": null
      },
      {
        "number": 2,
        "concept": "vat",
        "tax": null,
        "name": null,
        "base": 174000,
        "rate": 19000,
        "fixedAmount": null,
        "minimumAmount": null,
        "maximumAmount": null,
        "calculatedAmount": 33060,
        "amount": 33060,
        "versionId": "019ae000-0000-7000-8000-000000000058",
        "ruleId": null
      },
      {
        "number": 3,
        "concept": "withholding",
        "tax": "income",
        "name": "Income tax withholding (example rate)",
        "base": 12000000,
        "rate": 1500,
        "fixedAmount": null,
        "minimumAmount": null,
        "maximumAmount": null,
        "calculatedAmount": 180000,
        "amount": 180000,
        "versionId": "019ae000-0000-7000-8000-000000000059",
        "ruleId": "019ae000-0000-7000-8000-000000000060"
      }
    ],
    "undoneAt": "2026-12-02T15:14:45Z",
    "undoneBy": "019ae000-0000-7000-8000-000000000068"
  },
  "availableAt": "2026-12-03T15:00:01Z",
  "releaseHoldId": "019ae000-0000-7000-8000-000000000069",
  "latestReturn": {
    "id": "019ae000-0000-7000-8000-000000000068",
    "status": "completed",
    "reason": "requested_by_holder",
    "amount": 12000000,
    "currency": "COP",
    "requestedAt": "2026-12-02T15:14:45Z",
    "requestedBy": "019ae000-0000-7000-8000-000000000003",
    "requestedByKind": "token",
    "resolvedAt": "2026-12-02T15:14:45Z",
    "rejectionReason": null,
    "holdId": "019ae000-0000-7000-8000-000000000070",
    "entryId": "019ae000-0000-7000-8000-000000000071",
    "chargesAmount": 387060,
    "chargesEntryId": "019ae000-0000-7000-8000-000000000072"
  },
  "refundedAmount": 0,
  "refundPendingAmount": 0
}
```
