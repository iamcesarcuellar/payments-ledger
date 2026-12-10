# Movimientos

[English](../../../api/reference/movements.md) <!-- source: sha256 dd05062395b7e50d -->

Cada línea que movió una cuenta, leída de la proyección de movimientos.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/accounts/{accountId}/movements`](#get-apiv1accountsaccountidmovements) | Lista los movimientos de una cuenta desde la proyección de movimientos |
| [`GET /api/v1/accounts/{accountId}/movements/summary`](#get-apiv1accountsaccountidmovementssummary) | Resume los movimientos de una cuenta en un periodo |

## `GET /api/v1/accounts/{accountId}/movements`

**Lista los movimientos de una cuenta desde la proyección de movimientos**

Lista los movimientos de una cuenta auxiliar de la organización, primero los más recientes: cada uno es una línea de un asiento en la cuenta, con el saldo de la cuenta del lado de su naturaleza después de ella. Vienen de la proyección de movimientos, que sigue los eventos del libro mayor; `projection` dice qué tan al día está para la cuenta. GET /entries lee los propios asientos contables.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `entries.view`; una sesión o un token de API | no se lee | por cursor |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `accountId` | ruta | string (uuid), obligatorio | El identificador de la cuenta; la cuenta debe ser una cuenta auxiliar. |
| `from` | consulta | string (date-time) | El comienzo del periodo, incluido; debe ser anterior a `to`. |
| `to` | consulta | string (date-time) | El final del periodo, excluido. |
| `cursor` | consulta | string | El `nextCursor` de la página anterior; se omite para la primera página. |
| `limit` | consulta | integer (int32) | El tamaño de la página, de 1 a 200; 50 si se omite. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `accountId` | string (uuid) | El identificador de la cuenta. |
| `currency` | string | La moneda, por su código ISO 4217. |
| `items` | object[] | Los movimientos de la página, primero los más recientes, y las líneas de un mismo asiento de la última a la primera. |
| `items[].amount` | integer (int64) | El monto de la línea, en la unidad menor de su moneda. |
| `items[].balanceAfter` | integer (int64) | El saldo de la cuenta del lado de su naturaleza justo después de este movimiento, en la unidad menor de su moneda, calculado con los movimientos que tiene la proyección. |
| `items[].currency` | string | La moneda, por su código ISO 4217. |
| `items[].entryId` | string (uuid) | El identificador del asiento del que el movimiento es una línea. |
| `items[].entryKind` | string | Por qué existe el asiento. `manual`: registrado a mano por la API; `reversal`: deshace otro asiento; `hold_capture`: mueve el dinero que apartó una reserva; `incoming_payment`: acredita un pago entrante que liquidó el riel de pagos inmediatos simulado; `payment_return`: devuelve, por el riel, un pago que no se pudo aplicar, o lo que se le cobró a un pago devuelto; `payout_request`: saca el dinero de una dispersión de su billetera y lo lleva a las dispersiones en tránsito; `payout_cancellation`: devuelve el dinero de una dispersión cancelada antes de cualquier lote; `payout_settlement`: registra que el banco simulado pagó una dispersión, desde la cuenta del banco de dispersiones; `payout_rejection`: devuelve el dinero de una dispersión que el banco rechazó; `payout_return`: devuelve, desde la cuenta del banco de dispersiones, el dinero de una dispersión que el banco devolvió después de pagarla; `reconciliation_adjustment`: cierra una diferencia que la conciliación encontró entre la cuenta de compensación del riel y su archivo de liquidación. |
| `items[].lineNumber` | integer (int32) | El número de la línea en su asiento. |
| `items[].origin` | object | La operación de la que viene el asiento; null para los asientos manuales y las reversiones. |
| `items[].origin.id` | string (uuid) | El identificador de la operación: el de la reserva, el del pago, el de la devolución, el de la dispersión o el del ajuste. |
| `items[].origin.type` | string | El tipo de operación, en palabras en minúsculas unidas por guiones bajos. La API escribe estos: `hold`: la reserva cuya captura registra el asiento; `incoming_payment`: un pago entrante; `payment_return`: la devolución de un pago entrante; `payout`: una dispersión por lote bancario; `reconciliation_resolution`: el ajuste aprobado de una diferencia de la conciliación. |
| `items[].recordedAt` | string (date-time) | Cuándo se registró el asiento. |
| `items[].reverses` | string (uuid) | El identificador del asiento que deshace el asiento del movimiento; null salvo que ese asiento sea una reversión. |
| `items[].side` | string | El lado de la línea. `debit`: sube una cuenta de activo o de gastos y baja las demás; `credit`: sube una cuenta de pasivo, de patrimonio o de ingresos y baja las demás. |
| `nextCursor` | string | El cursor de la página siguiente, que se envía de vuelta como `cursor`; null en la última página. |
| `normalSide` | string | El lado por el que crece el saldo, según el tipo. `debit`: los débitos suben el saldo, en los activos y los gastos; `credit`: lo suben los créditos, en los demás tipos. |
| `projection` | object | Qué tan al día está la proyección de movimientos para la cuenta. |
| `projection.checkedAt` | string (date-time) | Cuándo se comparó la proyección con el libro mayor. |
| `projection.complete` | boolean | Si la proyección muestra cada movimiento que el libro mayor tenía para la cuenta en `checkedAt`: true cuando sus débitos y créditos para la cuenta son iguales a los del libro mayor. |
| `projection.status` | string | El estado de la proyección de movimientos. `ready`: sigue los eventos del libro mayor a medida que llegan; `rebuilding`: se vació y se está llenando otra vez desde el primer evento. |
| `projection.upToDate` | string (date-time) | La proyección muestra cada movimiento de la cuenta registrado antes de este instante: el instante de la línea más antigua que le falta, o `checkedAt` cuando no le falta ninguna. |

**Errores**

Propios: [`account-not-found`](../problems.md#account-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/accounts/019ae000-0000-7000-8000-000000000039/movements?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "accountId": "019ae000-0000-7000-8000-000000000039",
  "currency": "COP",
  "normalSide": "credit",
  "items": [
    {
      "entryId": "019ae000-0000-7000-8000-000000000036",
      "lineNumber": 7,
      "entryKind": "incoming_payment",
      "origin": {
        "type": "incoming_payment",
        "id": "019ae000-0000-7000-8000-000000000035"
      },
      "reverses": null,
      "side": "debit",
      "amount": 65700,
      "currency": "COP",
      "recordedAt": "2026-12-02T15:05:00Z",
      "balanceAfter": 215018382
    },
    {
      "entryId": "019ae000-0000-7000-8000-000000000036",
      "lineNumber": 5,
      "entryKind": "incoming_payment",
      "origin": {
        "type": "incoming_payment",
        "id": "019ae000-0000-7000-8000-000000000035"
      },
      "reverses": null,
      "side": "debit",
      "amount": 15686,
      "currency": "COP",
      "recordedAt": "2026-12-02T15:05:00Z",
      "balanceAfter": 215084082
    }
  ],
  "nextCursor": "EXAMPLE-cursor-3",
  "projection": {
    "status": "ready",
    "complete": true,
    "upToDate": "2026-12-02T15:13:25Z",
    "checkedAt": "2026-12-02T15:13:25Z"
  }
}
```

## `GET /api/v1/accounts/{accountId}/movements/summary`

**Resume los movimientos de una cuenta en un periodo**

Resume los movimientos de una cuenta auxiliar de la organización en un periodo: su saldo del lado de su naturaleza antes del periodo, sus débitos y créditos dentro de él, su saldo al final y cuántos movimientos tiene el periodo. Las cifras vienen de la proyección de movimientos; `projection` dice qué tan al día está para la cuenta.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `entries.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `accountId` | ruta | string (uuid), obligatorio | El identificador de la cuenta; la cuenta debe ser una cuenta auxiliar. |
| `from` | consulta | string (date-time) | El comienzo del periodo, incluido; si se omite, el periodo empieza en el primer movimiento de la cuenta. Debe ser anterior a `to`, o al momento de la solicitud cuando se omite `to`. |
| `to` | consulta | string (date-time) | El final del periodo, excluido; si se omite, el periodo termina en el momento de la solicitud. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `accountId` | string (uuid) | El identificador de la cuenta. |
| `closingBalance` | integer (int64) | El saldo de la cuenta del lado de su naturaleza al final del periodo, en la unidad menor de su moneda: el saldo inicial movido por los débitos y los créditos del periodo. |
| `credits` | integer (int64) | La suma de los movimientos crédito de la cuenta en el periodo, en la unidad menor de su moneda. |
| `currency` | string | La moneda, por su código ISO 4217. |
| `debits` | integer (int64) | La suma de los movimientos débito de la cuenta en el periodo, en la unidad menor de su moneda. |
| `from` | string (date-time) | El comienzo del periodo, incluido; null cuando la solicitud lo omitió, y el periodo empieza en el primer movimiento de la cuenta. |
| `movements` | integer (int64) | Cuántos movimientos tiene el periodo. |
| `normalSide` | string | El lado por el que crece el saldo, según el tipo. `debit`: los débitos suben el saldo, en los activos y los gastos; `credit`: lo suben los créditos, en los demás tipos. |
| `openingBalance` | integer (int64) | El saldo de la cuenta del lado de su naturaleza antes del periodo, en la unidad menor de su moneda; 0 cuando `from` es null. |
| `projection` | object | Qué tan al día está la proyección de movimientos para la cuenta. |
| `projection.checkedAt` | string (date-time) | Cuándo se comparó la proyección con el libro mayor. |
| `projection.complete` | boolean | Si la proyección muestra cada movimiento que el libro mayor tenía para la cuenta en `checkedAt`: true cuando sus débitos y créditos para la cuenta son iguales a los del libro mayor. |
| `projection.status` | string | El estado de la proyección de movimientos. `ready`: sigue los eventos del libro mayor a medida que llegan; `rebuilding`: se vació y se está llenando otra vez desde el primer evento. |
| `projection.upToDate` | string (date-time) | La proyección muestra cada movimiento de la cuenta registrado antes de este instante: el instante de la línea más antigua que le falta, o `checkedAt` cuando no le falta ninguna. |
| `to` | string (date-time) | El final del periodo, excluido: el `to` de la solicitud, o el momento de la solicitud cuando omitió `to`. |

**Errores**

Propios: [`account-not-found`](../problems.md#account-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/accounts/019ae000-0000-7000-8000-000000000039/movements/summary"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "accountId": "019ae000-0000-7000-8000-000000000039",
  "currency": "COP",
  "normalSide": "credit",
  "from": null,
  "to": "2026-12-02T15:13:30Z",
  "openingBalance": 0,
  "debits": 319201618,
  "credits": 534220000,
  "closingBalance": 215018382,
  "movements": 33,
  "projection": {
    "status": "ready",
    "complete": true,
    "upToDate": "2026-12-02T15:13:30Z",
    "checkedAt": "2026-12-02T15:13:30Z"
  }
}
```
