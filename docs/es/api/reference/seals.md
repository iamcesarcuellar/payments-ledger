# Sellos

[English](../../../api/reference/seals.md) <!-- source: sha256 f5f31cf1a92408da -->

El libro mayor sellado: lo que espera un sello, la cadena y su verificación.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/seals`](#get-apiv1seals) | Lista los sellos de la organización |
| [`POST /api/v1/seals`](#post-apiv1seals) | Sella los asientos que esperan ahora |
| [`GET /api/v1/seals/status`](#get-apiv1sealsstatus) | Lee lo que espera un sello y la cabeza de la cadena |
| [`GET /api/v1/seals/verification`](#get-apiv1sealsverification) | Verifica la cadena de sellos de la organización |
| [`GET /api/v1/seals/{number}`](#get-apiv1sealsnumber) | Lee un sello con sus asientos |

## `GET /api/v1/seals`

**Lista los sellos de la organización**

Lee los sellos de la organización, cada uno con sus totales por moneda y sus huellas, sin los identificadores de sus asientos.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `seals.view`; una sesión o un token de API | no se lee | por número |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `before` | consulta | integer (int64) | Solo los sellos con un número menor que este: el `nextBefore` de la página anterior; se omite para la primera página. |
| `limit` | consulta | integer (int32) | El tamaño de la página, de 1 a 200; 50 si se omite. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Los sellos de la página, primero el más reciente, sin los identificadores de sus asientos. |
| `items[].entriesSha256` | string | El SHA-256 de los digests de los asientos del sello, tomados en el orden de sus identificadores, en hexadecimal. Cada digest es el SHA-256 de la forma de texto fija del asiento: cada campo y cada línea. |
| `items[].entryCount` | integer (int32) | Cuántos asientos contiene el sello, de 1 a 5.000. |
| `items[].entryIds` | string (uuid)[] | Los identificadores de los asientos del sello, en el orden de los identificadores. Solo cuando se lee un sello por su número; null en una lista de sellos y en la respuesta de sellar ahora. |
| `items[].firstEntryId` | string (uuid) | El identificador del primer asiento del sello, en el orden de los identificadores. |
| `items[].formatVersion` | integer (int32) | La versión de la forma de texto fija de los asientos y los sellos sobre la que se calculan las huellas; 1 es la única versión. |
| `items[].lastEntryId` | string (uuid) | El identificador del último asiento del sello, en el orden de los identificadores. |
| `items[].lineCount` | integer (int32) | Cuántas líneas tienen esos asientos, al menos dos por asiento. |
| `items[].number` | integer (int64) | El número del sello en la organización: consecutivo, desde 1. |
| `items[].previousSha256` | string | El `sha256` del sello anterior, en hexadecimal; null para el sello 1. |
| `items[].sealedAt` | string (date-time) | Cuándo se hizo el sello; nunca antes que el sello anterior. |
| `items[].sealedBy` | string (uuid) | Quién hizo el sello: el identificador de un miembro, el de un token de API, o el UUID nulo para el sellado programado del sistema. |
| `items[].sealedByKind` | string | El tipo de actor que hizo el sello. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el sellado programado del sistema. |
| `items[].sha256` | string | La huella encadenada del sello, en hexadecimal: el SHA-256 de la forma de texto fija del sello, que contiene sus campos, sus totales, `entriesSha256` y `previousSha256`. |
| `items[].totals` | object[] | Los totales del sello, uno por cada moneda que mueven sus asientos, por código de moneda. |
| `items[].totals[].credits` | integer (int64) | Lo que suman en esta moneda las líneas crédito de los asientos del sello, en la unidad menor de su moneda; siempre igual a `debits`. |
| `items[].totals[].currency` | string | La moneda, por su código ISO 4217. |
| `items[].totals[].debits` | integer (int64) | Lo que suman en esta moneda las líneas débito de los asientos del sello, en la unidad menor de su moneda. |
| `nextBefore` | integer (int64) | El `number` del último sello de la página, que se envía de vuelta como `before` para la página siguiente; null en la última página. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/seals?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "number": 2,
      "formatVersion": 1,
      "sealedAt": "2026-12-02T15:18:40Z",
      "sealedBy": "019ae000-0000-7000-8000-000000000003",
      "sealedByKind": "token",
      "entryCount": 12,
      "lineCount": 26,
      "firstEntryId": "019ae000-0000-7000-8000-000000000030",
      "lastEntryId": "019ae000-0000-7000-8000-000000000105",
      "totals": [
        {
          "currency": "COP",
          "debits": 126930000,
          "credits": 126930000
        }
      ],
      "entriesSha256": "0006eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "previousSha256": "0007eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "sha256": "0008eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "entryIds": null
    },
    {
      "number": 1,
      "formatVersion": 1,
      "sealedAt": "2026-12-02T15:05:00Z",
      "sealedBy": "019ac7a0-0000-7000-8000-000000000101",
      "sealedByKind": "person",
      "entryCount": 31,
      "lineCount": 136,
      "firstEntryId": "019ae000-0000-7000-8000-000000000158",
      "lastEntryId": "019ae000-0000-7000-8000-000000000031",
      "totals": [
        {
          "currency": "COP",
          "debits": 3826381595,
          "credits": 3826381595
        }
      ],
      "entriesSha256": "0009eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "previousSha256": null,
      "sha256": "0007eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "entryIds": null
    }
  ],
  "nextBefore": null
}
```

## `POST /api/v1/seals`

**Sella los asientos que esperan ahora**

Sella los asientos de la organización que todavía no están en ningún sello, primero el identificador más antiguo, sin esperar el sellado programado. Cada sello se hace en una transacción propia y contiene como mucho el número de asientos configurado (1.000, salvo que se configure otra cosa); una llamada hace como mucho 50 sellos. Cuando nada espera, no hace ninguno. No toma ningún bloqueo por el que espere un pago, una dispersión o un asiento.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `seals.manage`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `created` | object[] | Los sellos que hizo esta llamada, primero el más antiguo, sin los identificadores de sus asientos; una lista vacía cuando nada esperaba. |
| `created[].entriesSha256` | string | El SHA-256 de los digests de los asientos del sello, tomados en el orden de sus identificadores, en hexadecimal. Cada digest es el SHA-256 de la forma de texto fija del asiento: cada campo y cada línea. |
| `created[].entryCount` | integer (int32) | Cuántos asientos contiene el sello, de 1 a 5.000. |
| `created[].entryIds` | string (uuid)[] | Los identificadores de los asientos del sello, en el orden de los identificadores. Solo cuando se lee un sello por su número; null en una lista de sellos y en la respuesta de sellar ahora. |
| `created[].firstEntryId` | string (uuid) | El identificador del primer asiento del sello, en el orden de los identificadores. |
| `created[].formatVersion` | integer (int32) | La versión de la forma de texto fija de los asientos y los sellos sobre la que se calculan las huellas; 1 es la única versión. |
| `created[].lastEntryId` | string (uuid) | El identificador del último asiento del sello, en el orden de los identificadores. |
| `created[].lineCount` | integer (int32) | Cuántas líneas tienen esos asientos, al menos dos por asiento. |
| `created[].number` | integer (int64) | El número del sello en la organización: consecutivo, desde 1. |
| `created[].previousSha256` | string | El `sha256` del sello anterior, en hexadecimal; null para el sello 1. |
| `created[].sealedAt` | string (date-time) | Cuándo se hizo el sello; nunca antes que el sello anterior. |
| `created[].sealedBy` | string (uuid) | Quién hizo el sello: el identificador de un miembro, el de un token de API, o el UUID nulo para el sellado programado del sistema. |
| `created[].sealedByKind` | string | El tipo de actor que hizo el sello. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el sellado programado del sistema. |
| `created[].sha256` | string | La huella encadenada del sello, en hexadecimal: el SHA-256 de la forma de texto fija del sello, que contiene sus campos, sus totales, `entriesSha256` y `previousSha256`. |
| `created[].totals` | object[] | Los totales del sello, uno por cada moneda que mueven sus asientos, por código de moneda. |
| `created[].totals[].credits` | integer (int64) | Lo que suman en esta moneda las líneas crédito de los asientos del sello, en la unidad menor de su moneda; siempre igual a `debits`. |
| `created[].totals[].currency` | string | La moneda, por su código ISO 4217. |
| `created[].totals[].debits` | integer (int64) | Lo que suman en esta moneda las líneas débito de los asientos del sello, en la unidad menor de su moneda. |
| `waitingEntries` | integer (int64) | Cuántos asientos de la organización siguen esperando un sello después de esta llamada. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/seals"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "created": [
    {
      "number": 2,
      "formatVersion": 1,
      "sealedAt": "2026-12-02T15:18:40Z",
      "sealedBy": "019ae000-0000-7000-8000-000000000003",
      "sealedByKind": "token",
      "entryCount": 12,
      "lineCount": 26,
      "firstEntryId": "019ae000-0000-7000-8000-000000000030",
      "lastEntryId": "019ae000-0000-7000-8000-000000000105",
      "totals": [
        {
          "currency": "COP",
          "debits": 126930000,
          "credits": 126930000
        }
      ],
      "entriesSha256": "0006eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "previousSha256": "0007eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "sha256": "0008eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "entryIds": null
    }
  ],
  "waitingEntries": 0
}
```

## `GET /api/v1/seals/status`

**Lee lo que espera un sello y la cabeza de la cadena**

Lee cuántos asientos de la organización todavía no están en ningún sello y cuánto ha esperado el más antiguo de ellos, con el número, el instante y la huella del último sello. No sella nada.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `seals.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `checkedAt` | string (date-time) | Cuándo se leyeron estas cifras. |
| `lastNumber` | integer (int64) | El número del último sello de la organización; 0 antes del primer sello. |
| `lastSealedAt` | string (date-time) | Cuándo se hizo el último sello; null antes del primer sello. |
| `lastSha256` | string | La huella encadenada del último sello, en hexadecimal; null antes del primer sello. |
| `oldestWaitingAt` | string (date-time) | Cuándo se registró el más antiguo de esos asientos; null cuando ningún asiento espera. |
| `oldestWaitingSeconds` | integer (int64) | Cuánto ha esperado el más antiguo de esos asientos, en segundos enteros, nunca menos de 0; null cuando ningún asiento espera. |
| `waitingEntries` | integer (int64) | Cuántos asientos de la organización todavía no están en ningún sello. |
| `waitingLines` | integer (int64) | Cuántas líneas tienen esos asientos. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/seals/status"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "waitingEntries": 12,
  "waitingLines": 26,
  "oldestWaitingAt": "2026-12-02T15:12:55Z",
  "oldestWaitingSeconds": 340,
  "lastNumber": 1,
  "lastSealedAt": "2026-12-02T15:05:00Z",
  "lastSha256": "0007eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
  "checkedAt": "2026-12-02T15:18:35Z"
}
```

## `GET /api/v1/seals/verification`

**Verifica la cadena de sellos de la organización**

Vuelve a calcular cada sello de la organización, en una sola instantánea, a partir de sus asientos tal como están ahora: el digest de cada asiento, las huellas de cada sello, los números y los enlaces de la cadena, los totales, y qué asientos pone el libro mayor en cada sello. La respuesta dice si la cadena está intacta, qué no coincide, los asientos sellados tarde y lo que espera un sello. No cambia nada. Encuentra un asiento sellado que ya no coincide con su sello; no impide el cambio, no es una firma digital y no detecta una reescritura de toda la cadena.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `seals.manage`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `entries` | integer (int64) | Cuántos de los asientos que listan los sellos siguen en el libro mayor. |
| `firstMismatch` | object | El primer hallazgo de `mismatches`; null cuando la cadena está intacta. |
| `firstMismatch.detail` | string | El hallazgo, en una oración en inglés. |
| `firstMismatch.entryId` | string (uuid) | El asiento del que trata el hallazgo; null cuando trata del propio sello. |
| `firstMismatch.problem` | string | Qué no coincide. `seal_altered`: los campos propios del sello, o los digests que guarda de sus asientos, ya no dan sus huellas, o nombra una versión de la forma de texto que esta versión no conoce; `chain_broken`: el sello no nombra la huella del sello anterior, o faltan sellos antes de él; `entry_changed`: un asiento no está como se selló; `entry_missing`: un asiento del sello ya no está en el libro mayor; `entry_extra`: el libro mayor pone en el sello un asiento que el sello no lista; `entry_unplaced`: el sello lista un asiento que el libro mayor ya no pone en él; `totals_changed`: lo que mueven los asientos del sello no es lo que guardó el sello; `head_mismatch`: la cadena de la organización nombra un último sello o una huella distintos de los del último sello guardado. |
| `firstMismatch.sealNumber` | integer (int64) | El número del sello del que trata el hallazgo; para `head_mismatch`, el número del último sello guardado, 0 cuando no hay ninguno. |
| `intact` | boolean | Si cada sello coincide con sus asientos y con la cadena: true cuando `mismatches` está vacío. Las advertencias no lo vuelven false. |
| `lastNumber` | integer (int64) | El número del último sello guardado; null cuando la organización no tiene ningún sello. |
| `lastSha256` | string | La huella encadenada del último sello guardado, en hexadecimal; null cuando la organización no tiene ningún sello. |
| `lines` | integer (int64) | Cuántas líneas tienen ahora esos asientos. |
| `mismatches` | object[] | Los hallazgos, en el orden de los sellos, como mucho 100; una lista vacía cuando la cadena está intacta. |
| `mismatches[].detail` | string | El hallazgo, en una oración en inglés. |
| `mismatches[].entryId` | string (uuid) | El asiento del que trata el hallazgo; null cuando trata del propio sello. |
| `mismatches[].problem` | string | Qué no coincide. `seal_altered`: los campos propios del sello, o los digests que guarda de sus asientos, ya no dan sus huellas, o nombra una versión de la forma de texto que esta versión no conoce; `chain_broken`: el sello no nombra la huella del sello anterior, o faltan sellos antes de él; `entry_changed`: un asiento no está como se selló; `entry_missing`: un asiento del sello ya no está en el libro mayor; `entry_extra`: el libro mayor pone en el sello un asiento que el sello no lista; `entry_unplaced`: el sello lista un asiento que el libro mayor ya no pone en él; `totals_changed`: lo que mueven los asientos del sello no es lo que guardó el sello; `head_mismatch`: la cadena de la organización nombra un último sello o una huella distintos de los del último sello guardado. |
| `mismatches[].sealNumber` | integer (int64) | El número del sello del que trata el hallazgo; para `head_mismatch`, el número del último sello guardado, 0 cuando no hay ninguno. |
| `organizationId` | string (uuid) | El identificador de la organización. |
| `seals` | integer (int64) | Cuántos sellos tiene la organización. |
| `verifiedAt` | string (date-time) | Cuándo terminó la verificación. |
| `waiting` | object | Lo que espera un sello, leído en la misma instantánea. |
| `waiting.entries` | integer (int64) | Cuántos asientos de la organización todavía no están en ningún sello. |
| `waiting.lines` | integer (int64) | Cuántas líneas tienen esos asientos. |
| `waiting.oldestRecordedAt` | string (date-time) | Cuándo se registró el más antiguo de esos asientos; null cuando ningún asiento espera. |
| `warnings` | object[] | Los asientos sellados tarde, en el orden de los sellos, como mucho 100. No rompen la cadena. |
| `warnings[].entryId` | string (uuid) | El identificador del asiento sellado tarde. |
| `warnings[].previousSealedAt` | string (date-time) | Cuándo se hizo el sello anterior. |
| `warnings[].problem` | string | Siempre `late_entry`: el asiento se registró más de un margen (1 minuto, salvo que se configure otra cosa) antes de que se hiciera el sello anterior, que no lo tomó. |
| `warnings[].recordedAt` | string (date-time) | Cuándo se registró el asiento. |
| `warnings[].sealNumber` | integer (int64) | El número del sello que contiene el asiento. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/seals/verification"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "organizationId": "019ae000-0000-7000-8000-000000000029",
  "verifiedAt": "2026-12-02T15:18:55Z",
  "intact": true,
  "seals": 2,
  "entries": 43,
  "lines": 162,
  "lastNumber": 2,
  "lastSha256": "0008eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
  "firstMismatch": null,
  "mismatches": [],
  "warnings": [],
  "waiting": {
    "entries": 0,
    "lines": 0,
    "oldestRecordedAt": null
  }
}
```

## `GET /api/v1/seals/{number}`

**Lee un sello con sus asientos**

Lee un sello de la organización por su número, con sus totales, sus huellas y los identificadores de sus asientos.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `seals.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `number` | ruta | integer (int64), obligatorio | El número del sello en la organización, desde 1. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `entriesSha256` | string | El SHA-256 de los digests de los asientos del sello, tomados en el orden de sus identificadores, en hexadecimal. Cada digest es el SHA-256 de la forma de texto fija del asiento: cada campo y cada línea. |
| `entryCount` | integer (int32) | Cuántos asientos contiene el sello, de 1 a 5.000. |
| `entryIds` | string (uuid)[] | Los identificadores de los asientos del sello, en el orden de los identificadores. Solo cuando se lee un sello por su número; null en una lista de sellos y en la respuesta de sellar ahora. |
| `firstEntryId` | string (uuid) | El identificador del primer asiento del sello, en el orden de los identificadores. |
| `formatVersion` | integer (int32) | La versión de la forma de texto fija de los asientos y los sellos sobre la que se calculan las huellas; 1 es la única versión. |
| `lastEntryId` | string (uuid) | El identificador del último asiento del sello, en el orden de los identificadores. |
| `lineCount` | integer (int32) | Cuántas líneas tienen esos asientos, al menos dos por asiento. |
| `number` | integer (int64) | El número del sello en la organización: consecutivo, desde 1. |
| `previousSha256` | string | El `sha256` del sello anterior, en hexadecimal; null para el sello 1. |
| `sealedAt` | string (date-time) | Cuándo se hizo el sello; nunca antes que el sello anterior. |
| `sealedBy` | string (uuid) | Quién hizo el sello: el identificador de un miembro, el de un token de API, o el UUID nulo para el sellado programado del sistema. |
| `sealedByKind` | string | El tipo de actor que hizo el sello. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el sellado programado del sistema. |
| `sha256` | string | La huella encadenada del sello, en hexadecimal: el SHA-256 de la forma de texto fija del sello, que contiene sus campos, sus totales, `entriesSha256` y `previousSha256`. |
| `totals` | object[] | Los totales del sello, uno por cada moneda que mueven sus asientos, por código de moneda. |
| `totals[].credits` | integer (int64) | Lo que suman en esta moneda las líneas crédito de los asientos del sello, en la unidad menor de su moneda; siempre igual a `debits`. |
| `totals[].currency` | string | La moneda, por su código ISO 4217. |
| `totals[].debits` | integer (int64) | Lo que suman en esta moneda las líneas débito de los asientos del sello, en la unidad menor de su moneda. |

**Errores**

Propios: [`seal-not-found`](../problems.md#seal-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/seals/2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "number": 2,
  "formatVersion": 1,
  "sealedAt": "2026-12-02T15:18:40Z",
  "sealedBy": "019ae000-0000-7000-8000-000000000003",
  "sealedByKind": "token",
  "entryCount": 12,
  "lineCount": 26,
  "firstEntryId": "019ae000-0000-7000-8000-000000000030",
  "lastEntryId": "019ae000-0000-7000-8000-000000000105",
  "totals": [
    {
      "currency": "COP",
      "debits": 126930000,
      "credits": 126930000
    }
  ],
  "entriesSha256": "0006eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
  "previousSha256": "0007eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
  "sha256": "0008eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
  "entryIds": [
    "019ae000-0000-7000-8000-000000000030",
    "019ae000-0000-7000-8000-000000000040",
    "019ae000-0000-7000-8000-000000000047"
  ]
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/seals.json) las trae enteras.
