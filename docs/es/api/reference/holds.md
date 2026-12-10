# Reservas

[English](../../../api/reference/holds.md) <!-- source: sha256 be3c848da7456f55 -->

Reservas que apartan dinero: creadas, capturadas, liberadas o vencidas.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/holds`](#get-apiv1holds) | Lista las reservas de la organización |
| [`POST /api/v1/holds`](#post-apiv1holds) | Crea una reserva en una cuenta |
| [`GET /api/v1/holds/{holdId}`](#get-apiv1holdsholdid) | Lee una reserva |
| [`POST /api/v1/holds/{holdId}/capture`](#post-apiv1holdsholdidcapture) | Captura una reserva |
| [`POST /api/v1/holds/{holdId}/release`](#post-apiv1holdsholdidrelease) | Libera una reserva |

## `GET /api/v1/holds`

**Lista las reservas de la organización**

Lee las reservas de la organización, sea cual sea su estado, cada una con la cuenta en la que está, tal como está esa cuenta ahora.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `holds.view`; una sesión o un token de API | no se lee | por cursor |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `accountId` | consulta | string (uuid) | Solo las reservas en esta cuenta; las reservas de todas las cuentas si se omite. |
| `status` | consulta | string | Solo las reservas con este estado; todos los estados si se omite. `active`: todavía aparta su monto; `captured`: un asiento tomó una parte o todo, y el resto vuelve a estar disponible; `released`: todo su monto vuelve a estar disponible; `expired`: su vencimiento llegó primero, y todo su monto vuelve a estar disponible. |
| `cursor` | consulta | string | El `nextCursor` de la página anterior; se omite para la primera página. |
| `limit` | consulta | integer (int32) | El tamaño de la página, de 1 a 200; 50 si se omite. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Las reservas de la página, primero las más recientes. |
| `items[].account` | object | La cuenta en la que está la reserva, tal como está ahora. |
| `items[].account.code` | string | El código de la cuenta en el plan de cuentas. |
| `items[].account.id` | string (uuid) | El identificador de la cuenta. |
| `items[].account.name` | string | El nombre de la cuenta en el plan de cuentas. |
| `items[].account.origin` | string | Quién gestiona la cuenta. `system`: el catálogo de cuentas del sistema; `custom`: la organización, que la creó; `wallet`: una billetera, que la abrió. |
| `items[].account.purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `items[].account.walletId` | string (uuid) | El identificador de la billetera cuando la cuenta es de una billetera; null en otro caso. |
| `items[].amount` | integer (int64) | Lo que aparta la reserva, en la unidad menor de su moneda. |
| `items[].captureEntryId` | string (uuid) | El identificador del asiento de la captura, de tipo `hold_capture`; null salvo que la reserva esté capturada. |
| `items[].capturedAmount` | integer (int64) | Lo que la captura sacó de la cuenta, en la unidad menor de su moneda; 0 salvo que la reserva esté capturada. |
| `items[].createdAt` | string (date-time) | Cuándo se creó la reserva. |
| `items[].createdBy` | string (uuid) | Quién creó la reserva: el identificador de un miembro, el de un token de API, o el UUID nulo para el sistema. |
| `items[].createdByKind` | string | El tipo de actor que creó la reserva. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio sistema, como un trabajo programado o una respuesta del riel de pagos inmediatos simulado. |
| `items[].currency` | string | La moneda, por su código ISO 4217. |
| `items[].description` | string | Para qué es la reserva. |
| `items[].expiresAt` | string (date-time) | Cuándo vence la reserva, de 1 minuto a 30 días después de que se creó; desde entonces ya no se puede capturar. |
| `items[].id` | string (uuid) | El identificador de la reserva. |
| `items[].origin` | object | La operación que creó la reserva: tipo `incoming_payment` para el plazo de liberación de un pago, `payment_return` para una devolución, o `payment_refund` para un reembolso. Null para una reserva creada por los endpoints de las reservas. |
| `items[].origin.id` | string (uuid) | El identificador de la operación: el de la reserva, el del pago, el de la devolución, el del reembolso, el de la dispersión o el del ajuste. |
| `items[].origin.type` | string | El tipo de operación, en palabras en minúsculas unidas por guiones bajos. La API escribe estos: `hold`: la reserva cuya captura registra el asiento; `incoming_payment`: un pago entrante; `payment_return`: la devolución de un pago entrante; `payment_refund`: el reembolso de una parte o de todo un pago entrante, del que solo vienen reservas; `payout`: una dispersión por lote bancario; `reconciliation_resolution`: el ajuste aprobado de una diferencia de la conciliación. |
| `items[].releasedAmount` | integer (int64) | Lo que volvió a estar disponible, en la unidad menor de su moneda: 0 mientras la reserva está activa, el monto menos el monto capturado después de una captura, y todo el monto una vez liberada o vencida. |
| `items[].resolvedAt` | string (date-time) | Cuándo se capturó, se liberó o venció la reserva; null mientras está activa. |
| `items[].resolvedBy` | string (uuid) | Quién capturó o liberó la reserva, en la forma de `createdBy`; null mientras la reserva está activa, y para una reserva que venció. |
| `items[].resolvedByKind` | string | El tipo de actor que capturó o liberó la reserva, con los valores de `createdByKind`; null cuando `resolvedBy` lo es. |
| `items[].status` | string | En qué punto está la reserva. `active`: todavía aparta su monto; `captured`: un asiento tomó una parte o todo, y el resto vuelve a estar disponible; `released`: todo su monto vuelve a estar disponible; `expired`: su vencimiento llegó primero, y todo su monto vuelve a estar disponible. |
| `nextCursor` | string | El cursor de la página siguiente, que se envía de vuelta como `cursor`; null en la última página. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/holds?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000042",
      "status": "active",
      "account": {
        "id": "019ae000-0000-7000-8000-000000000034",
        "code": "2200.0000002",
        "name": "Café Demo Manila",
        "origin": "wallet",
        "purpose": null,
        "walletId": "019ae000-0000-7000-8000-000000000043"
      },
      "currency": "COP",
      "amount": 6500000,
      "capturedAmount": 0,
      "releasedAmount": 0,
      "description": "Flowers for the café, ordered from Flores Demo Santa Elena",
      "createdAt": "2026-12-02T15:13:35Z",
      "createdBy": "019ae000-0000-7000-8000-000000000003",
      "createdByKind": "token",
      "expiresAt": "2026-12-04T15:13:35Z",
      "resolvedAt": null,
      "resolvedBy": null,
      "resolvedByKind": null,
      "captureEntryId": null,
      "origin": null
    },
    {
      "id": "019ae000-0000-7000-8000-000000000044",
      "status": "active",
      "account": {
        "id": "019ae000-0000-7000-8000-000000000034",
        "code": "2200.0000002",
        "name": "Café Demo Manila",
        "origin": "wallet",
        "purpose": null,
        "walletId": "019ae000-0000-7000-8000-000000000043"
      },
      "currency": "COP",
      "amount": 964547,
      "capturedAmount": 0,
      "releasedAmount": 0,
      "description": "Release schedule of the incoming payment 019ae000-0000-7000-8000-000000000045",
      "createdAt": "2026-12-02T15:05:00Z",
      "createdBy": "019ae000-0000-7000-8000-000000000038",
      "createdByKind": "system",
      "expiresAt": "2026-12-09T15:05:00Z",
      "resolvedAt": null,
      "resolvedBy": null,
      "resolvedByKind": null,
      "captureEntryId": null,
      "origin": {
        "type": "incoming_payment",
        "id": "019ae000-0000-7000-8000-000000000046"
      }
    }
  ],
  "nextCursor": "EXAMPLE-cursor-2"
}
```

## `POST /api/v1/holds`

**Crea una reserva en una cuenta**

Aparta un monto en una cuenta auxiliar activa que no puede quedar en negativo, en la moneda de la cuenta. El saldo de la cuenta sigue igual y su saldo disponible baja en ese monto, hasta que la reserva se captura, se libera o vence. No se registra ningún asiento. Responde 201 con la reserva creada.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `holds.manage`; una sesión o un token de API | obligatorio | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string, obligatorio | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. Obligatoria: una solicitud sin ella se responde con 400 idempotency-key-required. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `accountId` | string (uuid), obligatorio | La cuenta en la que se aparta el monto: una cuenta auxiliar activa de la organización que no puede quedar en negativo. |
| `amount` | integer (int64), obligatorio | El monto que se aparta, en la unidad menor de su moneda: de 1 a 999.999.999.999.999, y como mucho el saldo disponible de la cuenta. |
| `currency` | string, obligatorio | La moneda, por su código ISO 4217. Debe ser la de la cuenta; las minúsculas se toman como mayúsculas. |
| `description` | string, obligatorio | Para qué es la reserva, de 1 a 200 caracteres; se quitan los espacios de los dos extremos. |
| `expiresIn` | integer (int64) | Cuánto dura la reserva antes de vencer, en segundos: de 60 (1 minuto) a 2.592.000 (30 días); 604.800 (7 días) si se omite. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `account` | object | La cuenta en la que está la reserva, tal como está ahora. |
| `account.code` | string | El código de la cuenta en el plan de cuentas. |
| `account.id` | string (uuid) | El identificador de la cuenta. |
| `account.name` | string | El nombre de la cuenta en el plan de cuentas. |
| `account.origin` | string | Quién gestiona la cuenta. `system`: el catálogo de cuentas del sistema; `custom`: la organización, que la creó; `wallet`: una billetera, que la abrió. |
| `account.purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `account.walletId` | string (uuid) | El identificador de la billetera cuando la cuenta es de una billetera; null en otro caso. |
| `amount` | integer (int64) | Lo que aparta la reserva, en la unidad menor de su moneda. |
| `captureEntryId` | string (uuid) | El identificador del asiento de la captura, de tipo `hold_capture`; null salvo que la reserva esté capturada. |
| `capturedAmount` | integer (int64) | Lo que la captura sacó de la cuenta, en la unidad menor de su moneda; 0 salvo que la reserva esté capturada. |
| `createdAt` | string (date-time) | Cuándo se creó la reserva. |
| `createdBy` | string (uuid) | Quién creó la reserva: el identificador de un miembro, el de un token de API, o el UUID nulo para el sistema. |
| `createdByKind` | string | El tipo de actor que creó la reserva. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio sistema, como un trabajo programado o una respuesta del riel de pagos inmediatos simulado. |
| `currency` | string | La moneda, por su código ISO 4217. |
| `description` | string | Para qué es la reserva. |
| `expiresAt` | string (date-time) | Cuándo vence la reserva, de 1 minuto a 30 días después de que se creó; desde entonces ya no se puede capturar. |
| `id` | string (uuid) | El identificador de la reserva. |
| `origin` | object | La operación que creó la reserva: tipo `incoming_payment` para el plazo de liberación de un pago, `payment_return` para una devolución, o `payment_refund` para un reembolso. Null para una reserva creada por los endpoints de las reservas. |
| `origin.id` | string (uuid) | El identificador de la operación: el de la reserva, el del pago, el de la devolución, el del reembolso, el de la dispersión o el del ajuste. |
| `origin.type` | string | El tipo de operación, en palabras en minúsculas unidas por guiones bajos. La API escribe estos: `hold`: la reserva cuya captura registra el asiento; `incoming_payment`: un pago entrante; `payment_return`: la devolución de un pago entrante; `payment_refund`: el reembolso de una parte o de todo un pago entrante, del que solo vienen reservas; `payout`: una dispersión por lote bancario; `reconciliation_resolution`: el ajuste aprobado de una diferencia de la conciliación. |
| `releasedAmount` | integer (int64) | Lo que volvió a estar disponible, en la unidad menor de su moneda: 0 mientras la reserva está activa, el monto menos el monto capturado después de una captura, y todo el monto una vez liberada o vencida. |
| `resolvedAt` | string (date-time) | Cuándo se capturó, se liberó o venció la reserva; null mientras está activa. |
| `resolvedBy` | string (uuid) | Quién capturó o liberó la reserva, en la forma de `createdBy`; null mientras la reserva está activa, y para una reserva que venció. |
| `resolvedByKind` | string | El tipo de actor que capturó o liberó la reserva, con los valores de `createdByKind`; null cuando `resolvedBy` lo es. |
| `status` | string | En qué punto está la reserva. `active`: todavía aparta su monto; `captured`: un asiento tomó una parte o todo, y el resto vuelve a estar disponible; `released`: todo su monto vuelve a estar disponible; `expired`: su vencimiento llegó primero, y todo su monto vuelve a estar disponible. |

**Errores**

Propios: [`unknown-account`](../problems.md#unknown-account) (422), [`account-takes-no-holds`](../problems.md#account-takes-no-holds) (422), [`amount-out-of-range`](../problems.md#amount-out-of-range) (422), [`currency-mismatch`](../problems.md#currency-mismatch) (422), [`hold-expiry-out-of-range`](../problems.md#hold-expiry-out-of-range) (422), [`insufficient-available-funds`](../problems.md#insufficient-available-funds) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave obligatoria.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-hold-0001' -H 'Content-Type: application/json' "$API/holds" \
  --data-binary @- <<'JSON'
{
  "accountId": "019ae000-0000-7000-8000-000000000034",
  "amount": 6500000,
  "currency": "COP",
  "description": "Flowers for the café, ordered from Flores Demo Santa Elena",
  "expiresIn": 172800
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000042",
  "status": "active",
  "account": {
    "id": "019ae000-0000-7000-8000-000000000034",
    "code": "2200.0000002",
    "name": "Café Demo Manila",
    "origin": "wallet",
    "purpose": null,
    "walletId": "019ae000-0000-7000-8000-000000000043"
  },
  "currency": "COP",
  "amount": 6500000,
  "capturedAmount": 0,
  "releasedAmount": 0,
  "description": "Flowers for the café, ordered from Flores Demo Santa Elena",
  "createdAt": "2026-12-02T15:13:35Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "expiresAt": "2026-12-04T15:13:35Z",
  "resolvedAt": null,
  "resolvedBy": null,
  "resolvedByKind": null,
  "captureEntryId": null,
  "origin": null
}
```

## `GET /api/v1/holds/{holdId}`

**Lee una reserva**

Lee una reserva de la organización, con la cuenta en la que está, tal como está esa cuenta ahora, y, una vez resuelta la reserva, cuándo y por quién.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `holds.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `holdId` | ruta | string (uuid), obligatorio | El identificador de la reserva. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `account` | object | La cuenta en la que está la reserva, tal como está ahora. |
| `account.code` | string | El código de la cuenta en el plan de cuentas. |
| `account.id` | string (uuid) | El identificador de la cuenta. |
| `account.name` | string | El nombre de la cuenta en el plan de cuentas. |
| `account.origin` | string | Quién gestiona la cuenta. `system`: el catálogo de cuentas del sistema; `custom`: la organización, que la creó; `wallet`: una billetera, que la abrió. |
| `account.purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `account.walletId` | string (uuid) | El identificador de la billetera cuando la cuenta es de una billetera; null en otro caso. |
| `amount` | integer (int64) | Lo que aparta la reserva, en la unidad menor de su moneda. |
| `captureEntryId` | string (uuid) | El identificador del asiento de la captura, de tipo `hold_capture`; null salvo que la reserva esté capturada. |
| `capturedAmount` | integer (int64) | Lo que la captura sacó de la cuenta, en la unidad menor de su moneda; 0 salvo que la reserva esté capturada. |
| `createdAt` | string (date-time) | Cuándo se creó la reserva. |
| `createdBy` | string (uuid) | Quién creó la reserva: el identificador de un miembro, el de un token de API, o el UUID nulo para el sistema. |
| `createdByKind` | string | El tipo de actor que creó la reserva. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio sistema, como un trabajo programado o una respuesta del riel de pagos inmediatos simulado. |
| `currency` | string | La moneda, por su código ISO 4217. |
| `description` | string | Para qué es la reserva. |
| `expiresAt` | string (date-time) | Cuándo vence la reserva, de 1 minuto a 30 días después de que se creó; desde entonces ya no se puede capturar. |
| `id` | string (uuid) | El identificador de la reserva. |
| `origin` | object | La operación que creó la reserva: tipo `incoming_payment` para el plazo de liberación de un pago, `payment_return` para una devolución, o `payment_refund` para un reembolso. Null para una reserva creada por los endpoints de las reservas. |
| `origin.id` | string (uuid) | El identificador de la operación: el de la reserva, el del pago, el de la devolución, el del reembolso, el de la dispersión o el del ajuste. |
| `origin.type` | string | El tipo de operación, en palabras en minúsculas unidas por guiones bajos. La API escribe estos: `hold`: la reserva cuya captura registra el asiento; `incoming_payment`: un pago entrante; `payment_return`: la devolución de un pago entrante; `payment_refund`: el reembolso de una parte o de todo un pago entrante, del que solo vienen reservas; `payout`: una dispersión por lote bancario; `reconciliation_resolution`: el ajuste aprobado de una diferencia de la conciliación. |
| `releasedAmount` | integer (int64) | Lo que volvió a estar disponible, en la unidad menor de su moneda: 0 mientras la reserva está activa, el monto menos el monto capturado después de una captura, y todo el monto una vez liberada o vencida. |
| `resolvedAt` | string (date-time) | Cuándo se capturó, se liberó o venció la reserva; null mientras está activa. |
| `resolvedBy` | string (uuid) | Quién capturó o liberó la reserva, en la forma de `createdBy`; null mientras la reserva está activa, y para una reserva que venció. |
| `resolvedByKind` | string | El tipo de actor que capturó o liberó la reserva, con los valores de `createdByKind`; null cuando `resolvedBy` lo es. |
| `status` | string | En qué punto está la reserva. `active`: todavía aparta su monto; `captured`: un asiento tomó una parte o todo, y el resto vuelve a estar disponible; `released`: todo su monto vuelve a estar disponible; `expired`: su vencimiento llegó primero, y todo su monto vuelve a estar disponible. |

**Errores**

Propios: [`hold-not-found`](../problems.md#hold-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/holds/019ae000-0000-7000-8000-000000000042"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000042",
  "status": "active",
  "account": {
    "id": "019ae000-0000-7000-8000-000000000034",
    "code": "2200.0000002",
    "name": "Café Demo Manila",
    "origin": "wallet",
    "purpose": null,
    "walletId": "019ae000-0000-7000-8000-000000000043"
  },
  "currency": "COP",
  "amount": 6500000,
  "capturedAmount": 0,
  "releasedAmount": 0,
  "description": "Flowers for the café, ordered from Flores Demo Santa Elena",
  "createdAt": "2026-12-02T15:13:35Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "expiresAt": "2026-12-04T15:13:35Z",
  "resolvedAt": null,
  "resolvedBy": null,
  "resolvedByKind": null,
  "captureEntryId": null,
  "origin": null
}
```

## `POST /api/v1/holds/{holdId}/capture`

**Captura una reserva**

Captura una reserva activa antes de su vencimiento, una sola vez. Un asiento de tipo `hold_capture` saca el monto capturado de la cuenta de la reserva y lo pone en los destinos, y el resto de la reserva vuelve a estar disponible. Sin `amount`, se captura toda la reserva. Una reserva que viene de una operación, como una devolución o el plazo de liberación de un pago, solo la captura esa operación. La respuesta es la reserva capturada, con el identificador del asiento.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `holds.manage`; una sesión o un token de API | obligatorio | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `holdId` | ruta | string (uuid), obligatorio | El identificador de la reserva. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string, obligatorio | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. Obligatoria: una solicitud sin ella se responde con 400 idempotency-key-required. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `amount` | integer (int64) | Cuánto de la reserva se captura, en la unidad menor de su moneda: de 1 al monto de la reserva. Si se omite, se captura toda la reserva. |
| `description` | string | La descripción del asiento de la captura, de 200 caracteres como mucho; la descripción de la reserva si se omite o está en blanco. |
| `destinations` | object[], obligatorio | Adónde va el monto capturado: de 1 a 99 partes cuyos montos suman el monto capturado. |
| `destinations[].accountId` | string (uuid), obligatorio | La cuenta que recibe esta parte: una cuenta auxiliar activa de la organización, en la moneda de la reserva, distinta de la cuenta de la reserva. Cada destino nombra una cuenta distinta. |
| `destinations[].amount` | integer (int64), obligatorio | Esta parte de la captura, en la unidad menor de su moneda, de 1 a 999.999.999.999.999. Las partes suman el monto capturado. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `account` | object | La cuenta en la que está la reserva, tal como está ahora. |
| `account.code` | string | El código de la cuenta en el plan de cuentas. |
| `account.id` | string (uuid) | El identificador de la cuenta. |
| `account.name` | string | El nombre de la cuenta en el plan de cuentas. |
| `account.origin` | string | Quién gestiona la cuenta. `system`: el catálogo de cuentas del sistema; `custom`: la organización, que la creó; `wallet`: una billetera, que la abrió. |
| `account.purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `account.walletId` | string (uuid) | El identificador de la billetera cuando la cuenta es de una billetera; null en otro caso. |
| `amount` | integer (int64) | Lo que aparta la reserva, en la unidad menor de su moneda. |
| `captureEntryId` | string (uuid) | El identificador del asiento de la captura, de tipo `hold_capture`; null salvo que la reserva esté capturada. |
| `capturedAmount` | integer (int64) | Lo que la captura sacó de la cuenta, en la unidad menor de su moneda; 0 salvo que la reserva esté capturada. |
| `createdAt` | string (date-time) | Cuándo se creó la reserva. |
| `createdBy` | string (uuid) | Quién creó la reserva: el identificador de un miembro, el de un token de API, o el UUID nulo para el sistema. |
| `createdByKind` | string | El tipo de actor que creó la reserva. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio sistema, como un trabajo programado o una respuesta del riel de pagos inmediatos simulado. |
| `currency` | string | La moneda, por su código ISO 4217. |
| `description` | string | Para qué es la reserva. |
| `expiresAt` | string (date-time) | Cuándo vence la reserva, de 1 minuto a 30 días después de que se creó; desde entonces ya no se puede capturar. |
| `id` | string (uuid) | El identificador de la reserva. |
| `origin` | object | La operación que creó la reserva: tipo `incoming_payment` para el plazo de liberación de un pago, `payment_return` para una devolución, o `payment_refund` para un reembolso. Null para una reserva creada por los endpoints de las reservas. |
| `origin.id` | string (uuid) | El identificador de la operación: el de la reserva, el del pago, el de la devolución, el del reembolso, el de la dispersión o el del ajuste. |
| `origin.type` | string | El tipo de operación, en palabras en minúsculas unidas por guiones bajos. La API escribe estos: `hold`: la reserva cuya captura registra el asiento; `incoming_payment`: un pago entrante; `payment_return`: la devolución de un pago entrante; `payment_refund`: el reembolso de una parte o de todo un pago entrante, del que solo vienen reservas; `payout`: una dispersión por lote bancario; `reconciliation_resolution`: el ajuste aprobado de una diferencia de la conciliación. |
| `releasedAmount` | integer (int64) | Lo que volvió a estar disponible, en la unidad menor de su moneda: 0 mientras la reserva está activa, el monto menos el monto capturado después de una captura, y todo el monto una vez liberada o vencida. |
| `resolvedAt` | string (date-time) | Cuándo se capturó, se liberó o venció la reserva; null mientras está activa. |
| `resolvedBy` | string (uuid) | Quién capturó o liberó la reserva, en la forma de `createdBy`; null mientras la reserva está activa, y para una reserva que venció. |
| `resolvedByKind` | string | El tipo de actor que capturó o liberó la reserva, con los valores de `createdByKind`; null cuando `resolvedBy` lo es. |
| `status` | string | En qué punto está la reserva. `active`: todavía aparta su monto; `captured`: un asiento tomó una parte o todo, y el resto vuelve a estar disponible; `released`: todo su monto vuelve a estar disponible; `expired`: su vencimiento llegó primero, y todo su monto vuelve a estar disponible. |

**Errores**

Propios: [`hold-not-found`](../problems.md#hold-not-found) (404), [`hold-from-operation`](../problems.md#hold-from-operation) (409), [`hold-expired`](../problems.md#hold-expired) (409), [`hold-not-active`](../problems.md#hold-not-active) (409), [`amount-out-of-range`](../problems.md#amount-out-of-range) (422), [`capture-exceeds-hold`](../problems.md#capture-exceeds-hold) (422), [`capture-destinations-mismatch`](../problems.md#capture-destinations-mismatch) (422), [`unknown-account`](../problems.md#unknown-account) (422), [`not-a-posting-account`](../problems.md#not-a-posting-account) (422), [`account-closed`](../problems.md#account-closed) (422), [`currency-mismatch`](../problems.md#currency-mismatch) (422), [`insufficient-funds`](../problems.md#insufficient-funds) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave obligatoria.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-capture-0001' -H 'Content-Type: application/json' "$API/holds/019ae000-0000-7000-8000-000000000042/capture" \
  --data-binary @- <<'JSON'
{
  "amount": 5800000,
  "description": "Flowers delivered: the final price",
  "destinations": [
    {
      "accountId": "019ae000-0000-7000-8000-000000000039",
      "amount": 5800000
    }
  ]
}
JSON
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000042",
  "status": "captured",
  "account": {
    "id": "019ae000-0000-7000-8000-000000000034",
    "code": "2200.0000002",
    "name": "Café Demo Manila",
    "origin": "wallet",
    "purpose": null,
    "walletId": "019ae000-0000-7000-8000-000000000043"
  },
  "currency": "COP",
  "amount": 6500000,
  "capturedAmount": 5800000,
  "releasedAmount": 700000,
  "description": "Flowers for the café, ordered from Flores Demo Santa Elena",
  "createdAt": "2026-12-02T15:13:35Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "expiresAt": "2026-12-04T15:13:35Z",
  "resolvedAt": "2026-12-02T15:13:50Z",
  "resolvedBy": "019ae000-0000-7000-8000-000000000003",
  "resolvedByKind": "token",
  "captureEntryId": "019ae000-0000-7000-8000-000000000047",
  "origin": null
}
```

## `POST /api/v1/holds/{holdId}/release`

**Libera una reserva**

Libera una reserva activa: todo su monto vuelve a estar disponible en la cuenta de la reserva, y no se registra ningún asiento. Una reserva que ya está liberada se responde tal como está. Una reserva que viene de una operación solo la libera esa operación, o vence.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `holds.manage`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `holdId` | ruta | string (uuid), obligatorio | El identificador de la reserva. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `account` | object | La cuenta en la que está la reserva, tal como está ahora. |
| `account.code` | string | El código de la cuenta en el plan de cuentas. |
| `account.id` | string (uuid) | El identificador de la cuenta. |
| `account.name` | string | El nombre de la cuenta en el plan de cuentas. |
| `account.origin` | string | Quién gestiona la cuenta. `system`: el catálogo de cuentas del sistema; `custom`: la organización, que la creó; `wallet`: una billetera, que la abrió. |
| `account.purpose` | string | La función de una cuenta de sistema; null para cualquier otra cuenta. `assets`: la cuenta agrupadora de los activos; `rail_clearing`: el dinero en tránsito por el riel de pagos inmediatos simulado hasta que se liquida; `payout_bank`: la cuenta en el banco simulado desde la que se pagan las dispersiones, una por moneda; `liabilities`: la cuenta agrupadora de los pasivos; `customer_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los clientes; `merchant_wallets`: la cuenta agrupadora de las cuentas de las billeteras de los comercios; `payouts_in_transit`: las dispersiones que salieron de su billetera y que el banco todavía no ha pagado ni rechazado; `vat_payable`: el IVA cobrado sobre las comisiones, que todavía se debe; `withholdings_payable`: los impuestos retenidos, que todavía se deben; `incoming_payments_to_return`: los pagos entrantes que el riel liquidó para una billetera que ya no los recibía, que se le deben devolver al pagador; `payouts_to_return`: las dispersiones que volvieron cuando su billetera ya no recibía asientos, que se le deben a su titular; `unidentified_rail_funds`: el dinero que muestra el archivo de liquidación del riel y que el libro mayor no ha identificado, que se debe hasta que se identifique; `equity`: la cuenta agrupadora del patrimonio; `capital`: el capital que aportaron los socios; `income`: la cuenta agrupadora de los ingresos; `fee_income`: las comisiones que se les cobran a los comercios sobre los pagos entrantes; `expenses`: la cuenta agrupadora de los gastos; `rail_costs`: lo que cobra el riel, cuenta en la que no registra ninguna operación; `bank_costs`: lo que cobra el banco por los lotes, cuenta en la que no registra ninguna operación; `reconciliation_adjustments`: los asientos de ajuste que cierran las diferencias de la conciliación. |
| `account.walletId` | string (uuid) | El identificador de la billetera cuando la cuenta es de una billetera; null en otro caso. |
| `amount` | integer (int64) | Lo que aparta la reserva, en la unidad menor de su moneda. |
| `captureEntryId` | string (uuid) | El identificador del asiento de la captura, de tipo `hold_capture`; null salvo que la reserva esté capturada. |
| `capturedAmount` | integer (int64) | Lo que la captura sacó de la cuenta, en la unidad menor de su moneda; 0 salvo que la reserva esté capturada. |
| `createdAt` | string (date-time) | Cuándo se creó la reserva. |
| `createdBy` | string (uuid) | Quién creó la reserva: el identificador de un miembro, el de un token de API, o el UUID nulo para el sistema. |
| `createdByKind` | string | El tipo de actor que creó la reserva. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio sistema, como un trabajo programado o una respuesta del riel de pagos inmediatos simulado. |
| `currency` | string | La moneda, por su código ISO 4217. |
| `description` | string | Para qué es la reserva. |
| `expiresAt` | string (date-time) | Cuándo vence la reserva, de 1 minuto a 30 días después de que se creó; desde entonces ya no se puede capturar. |
| `id` | string (uuid) | El identificador de la reserva. |
| `origin` | object | La operación que creó la reserva: tipo `incoming_payment` para el plazo de liberación de un pago, `payment_return` para una devolución, o `payment_refund` para un reembolso. Null para una reserva creada por los endpoints de las reservas. |
| `origin.id` | string (uuid) | El identificador de la operación: el de la reserva, el del pago, el de la devolución, el del reembolso, el de la dispersión o el del ajuste. |
| `origin.type` | string | El tipo de operación, en palabras en minúsculas unidas por guiones bajos. La API escribe estos: `hold`: la reserva cuya captura registra el asiento; `incoming_payment`: un pago entrante; `payment_return`: la devolución de un pago entrante; `payment_refund`: el reembolso de una parte o de todo un pago entrante, del que solo vienen reservas; `payout`: una dispersión por lote bancario; `reconciliation_resolution`: el ajuste aprobado de una diferencia de la conciliación. |
| `releasedAmount` | integer (int64) | Lo que volvió a estar disponible, en la unidad menor de su moneda: 0 mientras la reserva está activa, el monto menos el monto capturado después de una captura, y todo el monto una vez liberada o vencida. |
| `resolvedAt` | string (date-time) | Cuándo se capturó, se liberó o venció la reserva; null mientras está activa. |
| `resolvedBy` | string (uuid) | Quién capturó o liberó la reserva, en la forma de `createdBy`; null mientras la reserva está activa, y para una reserva que venció. |
| `resolvedByKind` | string | El tipo de actor que capturó o liberó la reserva, con los valores de `createdByKind`; null cuando `resolvedBy` lo es. |
| `status` | string | En qué punto está la reserva. `active`: todavía aparta su monto; `captured`: un asiento tomó una parte o todo, y el resto vuelve a estar disponible; `released`: todo su monto vuelve a estar disponible; `expired`: su vencimiento llegó primero, y todo su monto vuelve a estar disponible. |

**Errores**

Propios: [`hold-not-found`](../problems.md#hold-not-found) (404), [`hold-from-operation`](../problems.md#hold-from-operation) (409), [`hold-not-active`](../problems.md#hold-not-active) (409); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/holds/019ae000-0000-7000-8000-000000000048/release"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000048",
  "status": "released",
  "account": {
    "id": "019ae000-0000-7000-8000-000000000034",
    "code": "2200.0000002",
    "name": "Café Demo Manila",
    "origin": "wallet",
    "purpose": null,
    "walletId": "019ae000-0000-7000-8000-000000000043"
  },
  "currency": "COP",
  "amount": 2000000,
  "capturedAmount": 0,
  "releasedAmount": 2000000,
  "description": "A table kept for a private event",
  "createdAt": "2026-12-02T15:13:50Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "expiresAt": "2026-12-09T15:13:50Z",
  "resolvedAt": "2026-12-02T15:13:55Z",
  "resolvedBy": "019ae000-0000-7000-8000-000000000003",
  "resolvedByKind": "token",
  "captureEntryId": null,
  "origin": null
}
```
