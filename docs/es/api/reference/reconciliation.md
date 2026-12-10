# Conciliación

[English](../../../api/reference/reconciliation.md) <!-- source: sha256 ea2071482df2c78a -->

Archivos de liquidación, sus diferencias y ajustes, y el cuadre de la conciliación.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/reconciliation/adjustments/{adjustmentId}`](#get-apiv1reconciliationadjustmentsadjustmentid) | Obtiene un ajuste propuesto |
| [`POST /api/v1/reconciliation/adjustments/{adjustmentId}/approve`](#post-apiv1reconciliationadjustmentsadjustmentidapprove) | Aprueba un ajuste propuesto y registra su asiento |
| [`POST /api/v1/reconciliation/adjustments/{adjustmentId}/reject`](#post-apiv1reconciliationadjustmentsadjustmentidreject) | Rechaza un ajuste propuesto |
| [`POST /api/v1/reconciliation/adjustments/{adjustmentId}/withdraw`](#post-apiv1reconciliationadjustmentsadjustmentidwithdraw) | Retira un ajuste propuesto |
| [`GET /api/v1/reconciliation/differences`](#get-apiv1reconciliationdifferences) | Lista las diferencias que encontró la conciliación |
| [`GET /api/v1/reconciliation/differences/{differenceId}`](#get-apiv1reconciliationdifferencesdifferenceid) | Obtiene una diferencia con los dos lados, su asiento y su historial |
| [`POST /api/v1/reconciliation/differences/{differenceId}/adjustments`](#post-apiv1reconciliationdifferencesdifferenceidadjustments) | Propone el asiento de ajuste de una diferencia |
| [`POST /api/v1/reconciliation/mailbox/read`](#post-apiv1reconciliationmailboxread) | Lee ahora el buzón de la organización en el riel |
| [`GET /api/v1/reconciliation/proof`](#get-apiv1reconciliationproof) | Lee el cuadre de la conciliación de la cuenta de compensación del riel |
| [`GET /api/v1/reconciliation/settlement-files`](#get-apiv1reconciliationsettlement-files) | Lista los archivos de liquidación de la organización |
| [`GET /api/v1/reconciliation/settlement-files/{fileId}`](#get-apiv1reconciliationsettlement-filesfileid) | Obtiene un archivo de liquidación con sus líneas, sus diferencias y sus entradas del buzón |
| [`GET /api/v1/reconciliation/settlement-files/{fileId}/content`](#get-apiv1reconciliationsettlement-filesfileidcontent) | Descarga los bytes de un archivo de liquidación |

## `GET /api/v1/reconciliation/adjustments/{adjustmentId}`

**Obtiene un ajuste propuesto**

Lee un ajuste de la conciliación de la organización, sea cual sea su estado: la diferencia que resuelve, sus cuentas y su monto, su propuesta y su decisión. Una vez aprobado, nombra el asiento contable que registró, cuyo origen es el ajuste.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `reconciliation.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `adjustmentId` | ruta | string (uuid), obligatorio | El identificador del ajuste. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `amount` | integer (int64) | El monto del asiento, el monto de la diferencia sin su signo, en la unidad menor de su moneda. |
| `cancelReason` | string | Por qué el sistema canceló el ajuste; null salvo que esté cancelado. `late`: llegó algo que le faltaba a la diferencia; `reversed`: llegó la reversión de su línea del libro mayor. |
| `creditAccountId` | string (uuid) | El identificador de la cuenta que acredita el asiento, fijada por la diferencia. |
| `debitAccountId` | string (uuid) | El identificador de la cuenta que debita el asiento, fijada por la diferencia. |
| `decidedAt` | string (date-time) | Cuándo se decidió el ajuste; null mientras está pendiente. |
| `decidedBy` | string (uuid) | Quién decidió el ajuste: el miembro que lo aprobó o lo rechazó, quien lo retiró, o el identificador nulo cuando lo canceló el sistema. Null mientras está pendiente. |
| `decidedByKind` | string | El tipo de actor que es `decidedBy`; null mientras el ajuste está pendiente. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `decisionNote` | string | La nota de la decisión: el motivo de un rechazo, o la nota de una aprobación cuando la tiene; null en otro caso. |
| `differenceId` | string (uuid) | El identificador de la diferencia que resuelve el ajuste. |
| `effect` | integer (int64) | El monto de la diferencia, con su signo, en la unidad menor de su moneda: positivo cuando el riel dice que hay más. |
| `entryId` | string (uuid) | El asiento contable que registró la aprobación, cuyo origen es el ajuste; null salvo que esté aprobado. |
| `id` | string (uuid) | El identificador del ajuste. |
| `proposalNote` | string | Por qué se propuso el ajuste, como lo escribió quien lo propuso. |
| `proposedAt` | string (date-time) | Cuándo se propuso el ajuste. |
| `proposedBy` | string (uuid) | Quién propuso el ajuste: el identificador de un miembro o de un token de API. |
| `proposedByKind` | string | El tipo de actor que es `proposedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `status` | string | En qué estado está el ajuste. `pending`: a la espera de una decisión; `approved`: se registró su asiento y se cerró la diferencia; `rejected`: rechazado, con una nota; `withdrawn`: retirado por quien lo propuso; `cancelled`: cancelado por el sistema cuando la diferencia se cerró sola. |

**Errores**

Propios: [`adjustment-not-found`](../problems.md#adjustment-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reconciliation/adjustments/019ae000-0000-7000-8000-000000000103"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000103",
  "differenceId": "019ae000-0000-7000-8000-000000000104",
  "status": "approved",
  "amount": 2730000,
  "effect": 2730000,
  "debitAccountId": "019ae000-0000-7000-8000-000000000006",
  "creditAccountId": "019ae000-0000-7000-8000-000000000018",
  "proposedBy": "019ac7a0-0000-7000-8000-000000000103",
  "proposedByKind": "person",
  "proposedAt": "2026-12-02T15:05:00Z",
  "proposalNote": "The settlement file carries this payment twice: hold the extra amount as unidentified funds.",
  "decidedBy": "019ac7a0-0000-7000-8000-000000000101",
  "decidedByKind": "person",
  "decidedAt": "2026-12-02T15:17:10Z",
  "decisionNote": "Checked against the settlement file of the day: the rail carries this payment twice.",
  "cancelReason": null,
  "entryId": "019ae000-0000-7000-8000-000000000105"
}
```

## `POST /api/v1/reconciliation/adjustments/{adjustmentId}/approve`

**Aprueba un ajuste propuesto y registra su asiento**

Aprueba un ajuste pendiente: su asiento de ajuste se registra en el libro mayor en la misma transacción, y la diferencia se cierra como `adjusted`. Quien lo propuso, o quien creó el token de API que lo propuso, no puede aprobarlo. Si el libro mayor rechaza el asiento, no se aprueba nada.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `reconciliation.approve`; solo una sesión | obligatorio | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `adjustmentId` | ruta | string (uuid), obligatorio | El identificador del ajuste. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string, obligatorio | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. Obligatoria: una solicitud sin ella se responde con 400 idempotency-key-required. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `note` | string | Una nota sobre la aprobación, de hasta 500 caracteres, contados tal como se envían. Se puede omitir, y una nota en blanco se guarda como ninguna; se quitan los espacios a su alrededor. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `amount` | integer (int64) | El monto del asiento, el monto de la diferencia sin su signo, en la unidad menor de su moneda. |
| `cancelReason` | string | Por qué el sistema canceló el ajuste; null salvo que esté cancelado. `late`: llegó algo que le faltaba a la diferencia; `reversed`: llegó la reversión de su línea del libro mayor. |
| `creditAccountId` | string (uuid) | El identificador de la cuenta que acredita el asiento, fijada por la diferencia. |
| `debitAccountId` | string (uuid) | El identificador de la cuenta que debita el asiento, fijada por la diferencia. |
| `decidedAt` | string (date-time) | Cuándo se decidió el ajuste; null mientras está pendiente. |
| `decidedBy` | string (uuid) | Quién decidió el ajuste: el miembro que lo aprobó o lo rechazó, quien lo retiró, o el identificador nulo cuando lo canceló el sistema. Null mientras está pendiente. |
| `decidedByKind` | string | El tipo de actor que es `decidedBy`; null mientras el ajuste está pendiente. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `decisionNote` | string | La nota de la decisión: el motivo de un rechazo, o la nota de una aprobación cuando la tiene; null en otro caso. |
| `differenceId` | string (uuid) | El identificador de la diferencia que resuelve el ajuste. |
| `effect` | integer (int64) | El monto de la diferencia, con su signo, en la unidad menor de su moneda: positivo cuando el riel dice que hay más. |
| `entryId` | string (uuid) | El asiento contable que registró la aprobación, cuyo origen es el ajuste; null salvo que esté aprobado. |
| `id` | string (uuid) | El identificador del ajuste. |
| `proposalNote` | string | Por qué se propuso el ajuste, como lo escribió quien lo propuso. |
| `proposedAt` | string (date-time) | Cuándo se propuso el ajuste. |
| `proposedBy` | string (uuid) | Quién propuso el ajuste: el identificador de un miembro o de un token de API. |
| `proposedByKind` | string | El tipo de actor que es `proposedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `status` | string | En qué estado está el ajuste. `pending`: a la espera de una decisión; `approved`: se registró su asiento y se cerró la diferencia; `rejected`: rechazado, con una nota; `withdrawn`: retirado por quien lo propuso; `cancelled`: cancelado por el sistema cuando la diferencia se cerró sola. |

**Errores**

Propios: [`adjustment-not-found`](../problems.md#adjustment-not-found) (404), [`adjustment-not-pending`](../problems.md#adjustment-not-pending) (409), [`own-proposal`](../problems.md#own-proposal) (403), [`amount-out-of-range`](../problems.md#amount-out-of-range) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave obligatoria.

**Ejemplo**

```sh
curl -s -X POST -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H "Organization-Id: $ORG" -H 'Idempotency-Key: example-approve-0001' -H 'Content-Type: application/json' "$API/reconciliation/adjustments/019ae000-0000-7000-8000-000000000103/approve" \
  --data-binary @- <<'JSON'
{
  "note": "Checked against the settlement file of the day: the rail carries this payment twice."
}
JSON
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000103",
  "differenceId": "019ae000-0000-7000-8000-000000000104",
  "status": "approved",
  "amount": 2730000,
  "effect": 2730000,
  "debitAccountId": "019ae000-0000-7000-8000-000000000006",
  "creditAccountId": "019ae000-0000-7000-8000-000000000018",
  "proposedBy": "019ac7a0-0000-7000-8000-000000000103",
  "proposedByKind": "person",
  "proposedAt": "2026-12-02T15:05:00Z",
  "proposalNote": "The settlement file carries this payment twice: hold the extra amount as unidentified funds.",
  "decidedBy": "019ac7a0-0000-7000-8000-000000000101",
  "decidedByKind": "person",
  "decidedAt": "2026-12-02T15:17:10Z",
  "decisionNote": "Checked against the settlement file of the day: the rail carries this payment twice.",
  "cancelReason": null,
  "entryId": "019ae000-0000-7000-8000-000000000105"
}
```

## `POST /api/v1/reconciliation/adjustments/{adjustmentId}/reject`

**Rechaza un ajuste propuesto**

Rechaza un ajuste pendiente, con una nota: no se registra nada en el libro mayor, y la diferencia sigue abierta y admite otra propuesta. Quien lo propuso, o quien creó el token de API que lo propuso, no puede rechazarlo.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `reconciliation.approve`; solo una sesión | obligatorio | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `adjustmentId` | ruta | string (uuid), obligatorio | El identificador del ajuste. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string, obligatorio | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. Obligatoria: una solicitud sin ella se responde con 400 idempotency-key-required. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `note` | string, obligatorio | Por qué se rechaza el ajuste, de hasta 500 caracteres, contados tal como se envían, no en blanco. Se quitan los espacios a su alrededor. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `amount` | integer (int64) | El monto del asiento, el monto de la diferencia sin su signo, en la unidad menor de su moneda. |
| `cancelReason` | string | Por qué el sistema canceló el ajuste; null salvo que esté cancelado. `late`: llegó algo que le faltaba a la diferencia; `reversed`: llegó la reversión de su línea del libro mayor. |
| `creditAccountId` | string (uuid) | El identificador de la cuenta que acredita el asiento, fijada por la diferencia. |
| `debitAccountId` | string (uuid) | El identificador de la cuenta que debita el asiento, fijada por la diferencia. |
| `decidedAt` | string (date-time) | Cuándo se decidió el ajuste; null mientras está pendiente. |
| `decidedBy` | string (uuid) | Quién decidió el ajuste: el miembro que lo aprobó o lo rechazó, quien lo retiró, o el identificador nulo cuando lo canceló el sistema. Null mientras está pendiente. |
| `decidedByKind` | string | El tipo de actor que es `decidedBy`; null mientras el ajuste está pendiente. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `decisionNote` | string | La nota de la decisión: el motivo de un rechazo, o la nota de una aprobación cuando la tiene; null en otro caso. |
| `differenceId` | string (uuid) | El identificador de la diferencia que resuelve el ajuste. |
| `effect` | integer (int64) | El monto de la diferencia, con su signo, en la unidad menor de su moneda: positivo cuando el riel dice que hay más. |
| `entryId` | string (uuid) | El asiento contable que registró la aprobación, cuyo origen es el ajuste; null salvo que esté aprobado. |
| `id` | string (uuid) | El identificador del ajuste. |
| `proposalNote` | string | Por qué se propuso el ajuste, como lo escribió quien lo propuso. |
| `proposedAt` | string (date-time) | Cuándo se propuso el ajuste. |
| `proposedBy` | string (uuid) | Quién propuso el ajuste: el identificador de un miembro o de un token de API. |
| `proposedByKind` | string | El tipo de actor que es `proposedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `status` | string | En qué estado está el ajuste. `pending`: a la espera de una decisión; `approved`: se registró su asiento y se cerró la diferencia; `rejected`: rechazado, con una nota; `withdrawn`: retirado por quien lo propuso; `cancelled`: cancelado por el sistema cuando la diferencia se cerró sola. |

**Errores**

Propios: [`adjustment-not-found`](../problems.md#adjustment-not-found) (404), [`adjustment-not-pending`](../problems.md#adjustment-not-pending) (409), [`own-proposal`](../problems.md#own-proposal) (403); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave obligatoria.

**Ejemplo**

```sh
curl -s -X POST -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H "Organization-Id: $ORG" -H 'Idempotency-Key: example-reject-0001' -H 'Content-Type: application/json' "$API/reconciliation/adjustments/019ae000-0000-7000-8000-000000000106/reject" \
  --data-binary @- <<'JSON'
{
  "note": "The bank statement does not show this payment: ask the rail first."
}
JSON
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000106",
  "differenceId": "019ae000-0000-7000-8000-000000000107",
  "status": "rejected",
  "amount": 1000000,
  "effect": 1000000,
  "debitAccountId": "019ae000-0000-7000-8000-000000000006",
  "creditAccountId": "019ae000-0000-7000-8000-000000000018",
  "proposedBy": "019ac7a0-0000-7000-8000-000000000103",
  "proposedByKind": "person",
  "proposedAt": "2026-12-02T15:17:25Z",
  "proposalNote": "Record what the settlement file carries.",
  "decidedBy": "019ac7a0-0000-7000-8000-000000000101",
  "decidedByKind": "person",
  "decidedAt": "2026-12-02T15:17:30Z",
  "decisionNote": "The bank statement does not show this payment: ask the rail first.",
  "cancelReason": null,
  "entryId": null
}
```

## `POST /api/v1/reconciliation/adjustments/{adjustmentId}/withdraw`

**Retira un ajuste propuesto**

Retira un ajuste pendiente; solo puede hacerlo el miembro o el token de API que lo propuso. No se registra nada en el libro mayor, y la diferencia sigue abierta y admite otra propuesta. El cuerpo se puede omitir.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `reconciliation.resolve`; una sesión o un token de API | obligatorio | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `adjustmentId` | ruta | string (uuid), obligatorio | El identificador del ajuste. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string, obligatorio | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. Obligatoria: una solicitud sin ella se responde con 400 idempotency-key-required. |

**Cuerpo de la solicitud** (`application/json`)

Sin cuerpo.

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `amount` | integer (int64) | El monto del asiento, el monto de la diferencia sin su signo, en la unidad menor de su moneda. |
| `cancelReason` | string | Por qué el sistema canceló el ajuste; null salvo que esté cancelado. `late`: llegó algo que le faltaba a la diferencia; `reversed`: llegó la reversión de su línea del libro mayor. |
| `creditAccountId` | string (uuid) | El identificador de la cuenta que acredita el asiento, fijada por la diferencia. |
| `debitAccountId` | string (uuid) | El identificador de la cuenta que debita el asiento, fijada por la diferencia. |
| `decidedAt` | string (date-time) | Cuándo se decidió el ajuste; null mientras está pendiente. |
| `decidedBy` | string (uuid) | Quién decidió el ajuste: el miembro que lo aprobó o lo rechazó, quien lo retiró, o el identificador nulo cuando lo canceló el sistema. Null mientras está pendiente. |
| `decidedByKind` | string | El tipo de actor que es `decidedBy`; null mientras el ajuste está pendiente. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `decisionNote` | string | La nota de la decisión: el motivo de un rechazo, o la nota de una aprobación cuando la tiene; null en otro caso. |
| `differenceId` | string (uuid) | El identificador de la diferencia que resuelve el ajuste. |
| `effect` | integer (int64) | El monto de la diferencia, con su signo, en la unidad menor de su moneda: positivo cuando el riel dice que hay más. |
| `entryId` | string (uuid) | El asiento contable que registró la aprobación, cuyo origen es el ajuste; null salvo que esté aprobado. |
| `id` | string (uuid) | El identificador del ajuste. |
| `proposalNote` | string | Por qué se propuso el ajuste, como lo escribió quien lo propuso. |
| `proposedAt` | string (date-time) | Cuándo se propuso el ajuste. |
| `proposedBy` | string (uuid) | Quién propuso el ajuste: el identificador de un miembro o de un token de API. |
| `proposedByKind` | string | El tipo de actor que es `proposedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `status` | string | En qué estado está el ajuste. `pending`: a la espera de una decisión; `approved`: se registró su asiento y se cerró la diferencia; `rejected`: rechazado, con una nota; `withdrawn`: retirado por quien lo propuso; `cancelled`: cancelado por el sistema cuando la diferencia se cerró sola. |

**Errores**

Propios: [`adjustment-not-found`](../problems.md#adjustment-not-found) (404), [`adjustment-not-pending`](../problems.md#adjustment-not-pending) (409), [`not-the-proposer`](../problems.md#not-the-proposer) (403); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave obligatoria.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-withdraw-0001' -H 'Content-Type: application/json' "$API/reconciliation/adjustments/019ae000-0000-7000-8000-000000000108/withdraw" \
  -d '{}'
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000108",
  "differenceId": "019ae000-0000-7000-8000-000000000109",
  "status": "withdrawn",
  "amount": 6400000,
  "effect": -6400000,
  "debitAccountId": "019ae000-0000-7000-8000-000000000027",
  "creditAccountId": "019ae000-0000-7000-8000-000000000006",
  "proposedBy": "019ae000-0000-7000-8000-000000000003",
  "proposedByKind": "token",
  "proposedAt": "2026-12-02T15:17:20Z",
  "proposalNote": "The ledger and the rail disagree on this payment: record what the settlement file says.",
  "decidedBy": "019ae000-0000-7000-8000-000000000003",
  "decidedByKind": "token",
  "decidedAt": "2026-12-02T15:17:25Z",
  "decisionNote": null,
  "cancelReason": null,
  "entryId": null
}
```

## `GET /api/v1/reconciliation/differences`

**Lista las diferencias que encontró la conciliación**

Lee las diferencias que encontró la conciliación entre la cuenta de compensación del riel de la organización (1100) y sus archivos de liquidación, abiertas y cerradas, primero la más reciente. Los filtros se combinan: una diferencia debe cumplir cada filtro que se envíe.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `reconciliation.view`; una sesión o un token de API | no se lee | por cursor |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `type` | consulta | string | Solo las diferencias de este tipo. `missing_in_ledger`: una línea de un archivo a la que no responde ninguna línea del libro mayor; `missing_in_rail`: una línea del libro mayor, registrada antes del corte de un archivo, que ningún archivo trae y que ninguna reversión explica; `amount_mismatch`: la misma referencia y el mismo sentido en los dos lados, con otro monto; `duplicate`: una línea de un archivo cuya referencia y cuyo sentido trae una línea anterior de un archivo conciliado; `late`: lo que faltaba llegó después de que se aprobó su ajuste, y su asiento deshace ese ajuste. |
| `status` | consulta | string | Solo las diferencias en este estado. `open`: a la espera de resolverse; `closed`: resuelta, como dice su `closedHow`. |
| `fileId` | consulta | string (uuid) | Solo las diferencias encontradas con este archivo de liquidación; un archivo que la organización no tiene no coincide con ninguna. |
| `cursor` | consulta | string | El `nextCursor` de la página anterior; se omite para la primera página. |
| `limit` | consulta | integer (int32) | El tamaño de la página, de 1 a 200; 50 si se omite. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Las diferencias de la página, primero la más reciente. |
| `items[].amount` | integer (int64) | Lo que le falta a la diferencia, en la unidad menor de su moneda, como efecto en la posición de la organización en el riel: lo que dice el archivo menos lo que dice el libro mayor, menos lo que sumaron los ajustes aprobados. Positivo cuando el riel dice que hay más; nunca cero. |
| `items[].cause` | string | Lo que llegó y abrió una diferencia `late`; null para cualquier otro tipo. `rail`: una línea de un archivo; `ledger`: una línea que registró el libro mayor; `reversal`: una reversión que registró el libro mayor. |
| `items[].closedAt` | string (date-time) | Cuándo se cerró la diferencia; null mientras está abierta. |
| `items[].closedHow` | string | Cómo se cerró la diferencia; null mientras está abierta. `adjusted`: un ajuste aprobado registró su asiento; `late`: algo que le faltaba llegó después, en un archivo o en el libro mayor, y se cerró sola, con el resto, si lo hay, en una diferencia nueva; `reversed`: llegó la reversión de su línea del libro mayor, y se cerró sola. |
| `items[].currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `items[].dueAt` | string (date-time) | Cuándo se esperaba lo que le falta a la diferencia: el corte de un archivo, o cuándo registró el libro mayor la línea que la trajo después de un corte. `lateByMs` cuenta desde ese momento. |
| `items[].fileId` | string (uuid) | El archivo de liquidación con el que se encontró la diferencia: el archivo que se estaba conciliando, o el último conciliado cuando lo que la formó llegó después del corte de ese archivo. |
| `items[].id` | string (uuid) | El identificador de la diferencia. |
| `items[].lateByMs` | integer (int64) | Cuánto tardó lo que llegó, en milisegundos desde `dueAt`; null salvo que la diferencia se haya cerrado como `late` o `reversed`. |
| `items[].openedAt` | string (date-time) | Cuándo se abrió la diferencia. |
| `items[].reference` | string | La referencia del riel de la operación: el identificador de transacción de una transferencia en el riel simulado, o el identificador que la organización le dio a una devolución; null para una línea del libro mayor que no tiene ninguna. |
| `items[].status` | string | En qué estado está la diferencia. `open`: a la espera de resolverse; `closed`: resuelta, como dice `closedHow`. |
| `items[].type` | string | El tipo de la diferencia. `missing_in_ledger`: una línea de un archivo a la que no responde ninguna línea del libro mayor; `missing_in_rail`: una línea del libro mayor, registrada antes del corte de un archivo, que ningún archivo trae y que ninguna reversión explica; `amount_mismatch`: la misma referencia y el mismo sentido en los dos lados, con otro monto; `duplicate`: una línea de un archivo cuya referencia y cuyo sentido trae una línea anterior de un archivo conciliado; `late`: lo que faltaba llegó después de que se aprobó su ajuste, y su asiento deshace ese ajuste. |
| `items[].undoesDifferenceId` | string (uuid) | La diferencia cuyo ajuste aprobado deshace el asiento de una diferencia `late`; null para cualquier otro tipo. |
| `nextCursor` | string | El cursor de la página siguiente, que se envía de vuelta como `cursor`; null en la última página. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reconciliation/differences?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000110",
      "type": "missing_in_rail",
      "amount": -1550000,
      "currency": "COP",
      "reference": "019ae000-0000-7000-8000-000000000111",
      "fileId": "019ae000-0000-7000-8000-000000000112",
      "status": "closed",
      "closedHow": "late",
      "lateByMs": 2000,
      "cause": null,
      "undoesDifferenceId": null,
      "dueAt": "2026-12-02T15:05:00Z",
      "openedAt": "2026-12-02T15:05:00Z",
      "closedAt": "2026-12-02T15:05:00Z"
    },
    {
      "id": "019ae000-0000-7000-8000-000000000109",
      "type": "missing_in_rail",
      "amount": -6400000,
      "currency": "COP",
      "reference": "019ae000-0000-7000-8000-000000000113",
      "fileId": "019ae000-0000-7000-8000-000000000112",
      "status": "open",
      "closedHow": null,
      "lateByMs": null,
      "cause": null,
      "undoesDifferenceId": null,
      "dueAt": "2026-12-02T15:05:00Z",
      "openedAt": "2026-12-02T15:05:00Z",
      "closedAt": null
    }
  ],
  "nextCursor": "EXAMPLE-cursor-6"
}
```

## `GET /api/v1/reconciliation/differences/{differenceId}`

**Obtiene una diferencia con los dos lados, su asiento y su historial**

Lee una diferencia con la línea de un archivo y las líneas del libro mayor que la formaron, el asiento de ajuste que registra su ajuste, el archivo con el que se encontró, los ajustes propuestos para ella y su historial; para una diferencia tardía, también la diferencia que deshace.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `reconciliation.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `differenceId` | ruta | string (uuid), obligatorio | El identificador de la diferencia. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `adjustments` | object[] | Los ajustes propuestos para la diferencia, primero el más antiguo, sea cual sea su estado. |
| `adjustments[].amount` | integer (int64) | El monto del asiento, el monto de la diferencia sin su signo, en la unidad menor de su moneda. |
| `adjustments[].cancelReason` | string | Por qué el sistema canceló el ajuste; null salvo que esté cancelado. `late`: llegó algo que le faltaba a la diferencia; `reversed`: llegó la reversión de su línea del libro mayor. |
| `adjustments[].creditAccountId` | string (uuid) | El identificador de la cuenta que acredita el asiento, fijada por la diferencia. |
| `adjustments[].debitAccountId` | string (uuid) | El identificador de la cuenta que debita el asiento, fijada por la diferencia. |
| `adjustments[].decidedAt` | string (date-time) | Cuándo se decidió el ajuste; null mientras está pendiente. |
| `adjustments[].decidedBy` | string (uuid) | Quién decidió el ajuste: el miembro que lo aprobó o lo rechazó, quien lo retiró, o el identificador nulo cuando lo canceló el sistema. Null mientras está pendiente. |
| `adjustments[].decidedByKind` | string | El tipo de actor que es `decidedBy`; null mientras el ajuste está pendiente. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `adjustments[].decisionNote` | string | La nota de la decisión: el motivo de un rechazo, o la nota de una aprobación cuando la tiene; null en otro caso. |
| `adjustments[].differenceId` | string (uuid) | El identificador de la diferencia que resuelve el ajuste. |
| `adjustments[].effect` | integer (int64) | El monto de la diferencia, con su signo, en la unidad menor de su moneda: positivo cuando el riel dice que hay más. |
| `adjustments[].entryId` | string (uuid) | El asiento contable que registró la aprobación, cuyo origen es el ajuste; null salvo que esté aprobado. |
| `adjustments[].id` | string (uuid) | El identificador del ajuste. |
| `adjustments[].proposalNote` | string | Por qué se propuso el ajuste, como lo escribió quien lo propuso. |
| `adjustments[].proposedAt` | string (date-time) | Cuándo se propuso el ajuste. |
| `adjustments[].proposedBy` | string (uuid) | Quién propuso el ajuste: el identificador de un miembro o de un token de API. |
| `adjustments[].proposedByKind` | string | El tipo de actor que es `proposedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `adjustments[].status` | string | En qué estado está el ajuste. `pending`: a la espera de una decisión; `approved`: se registró su asiento y se cerró la diferencia; `rejected`: rechazado, con una nota; `withdrawn`: retirado por quien lo propuso; `cancelled`: cancelado por el sistema cuando la diferencia se cerró sola. |
| `difference` | object | La diferencia. |
| `difference.amount` | integer (int64) | Lo que le falta a la diferencia, en la unidad menor de su moneda, como efecto en la posición de la organización en el riel: lo que dice el archivo menos lo que dice el libro mayor, menos lo que sumaron los ajustes aprobados. Positivo cuando el riel dice que hay más; nunca cero. |
| `difference.cause` | string | Lo que llegó y abrió una diferencia `late`; null para cualquier otro tipo. `rail`: una línea de un archivo; `ledger`: una línea que registró el libro mayor; `reversal`: una reversión que registró el libro mayor. |
| `difference.closedAt` | string (date-time) | Cuándo se cerró la diferencia; null mientras está abierta. |
| `difference.closedHow` | string | Cómo se cerró la diferencia; null mientras está abierta. `adjusted`: un ajuste aprobado registró su asiento; `late`: algo que le faltaba llegó después, en un archivo o en el libro mayor, y se cerró sola, con el resto, si lo hay, en una diferencia nueva; `reversed`: llegó la reversión de su línea del libro mayor, y se cerró sola. |
| `difference.currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `difference.dueAt` | string (date-time) | Cuándo se esperaba lo que le falta a la diferencia: el corte de un archivo, o cuándo registró el libro mayor la línea que la trajo después de un corte. `lateByMs` cuenta desde ese momento. |
| `difference.fileId` | string (uuid) | El archivo de liquidación con el que se encontró la diferencia: el archivo que se estaba conciliando, o el último conciliado cuando lo que la formó llegó después del corte de ese archivo. |
| `difference.id` | string (uuid) | El identificador de la diferencia. |
| `difference.lateByMs` | integer (int64) | Cuánto tardó lo que llegó, en milisegundos desde `dueAt`; null salvo que la diferencia se haya cerrado como `late` o `reversed`. |
| `difference.openedAt` | string (date-time) | Cuándo se abrió la diferencia. |
| `difference.reference` | string | La referencia del riel de la operación: el identificador de transacción de una transferencia en el riel simulado, o el identificador que la organización le dio a una devolución; null para una línea del libro mayor que no tiene ninguna. |
| `difference.status` | string | En qué estado está la diferencia. `open`: a la espera de resolverse; `closed`: resuelta, como dice `closedHow`. |
| `difference.type` | string | El tipo de la diferencia. `missing_in_ledger`: una línea de un archivo a la que no responde ninguna línea del libro mayor; `missing_in_rail`: una línea del libro mayor, registrada antes del corte de un archivo, que ningún archivo trae y que ninguna reversión explica; `amount_mismatch`: la misma referencia y el mismo sentido en los dos lados, con otro monto; `duplicate`: una línea de un archivo cuya referencia y cuyo sentido trae una línea anterior de un archivo conciliado; `late`: lo que faltaba llegó después de que se aprobó su ajuste, y su asiento deshace ese ajuste. |
| `difference.undoesDifferenceId` | string (uuid) | La diferencia cuyo ajuste aprobado deshace el asiento de una diferencia `late`; null para cualquier otro tipo. |
| `entry` | object | El asiento de ajuste que registra para la diferencia un ajuste aprobado, fijado por ella, sea cual sea el estado de la diferencia. |
| `entry.amount` | integer (int64) | El monto del asiento, el monto de la diferencia sin su signo, en la unidad menor de su moneda. |
| `entry.credit` | object | La cuenta que acredita el asiento: 2800 para una diferencia positiva, 1100 para una negativa y, para una diferencia tardía, la cuenta que debitó el ajuste deshecho. |
| `entry.credit.code` | string | El código de la cuenta en el plan de cuentas. |
| `entry.credit.id` | string (uuid) | El identificador de la cuenta. |
| `entry.credit.name` | string | El nombre de la cuenta, tal como está ahora. |
| `entry.currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `entry.debit` | object | La cuenta que debita el asiento: 1100 para una diferencia positiva, 5300 para una negativa y, para una diferencia tardía, la cuenta que acreditó el ajuste deshecho. |
| `entry.debit.code` | string | El código de la cuenta en el plan de cuentas. |
| `entry.debit.id` | string (uuid) | El identificador de la cuenta. |
| `entry.debit.name` | string | El nombre de la cuenta, tal como está ahora. |
| `file` | object | El archivo de liquidación con el que se encontró la diferencia. |
| `file.closingBalance` | integer (int64) | El saldo final que dice el archivo, en la unidad menor de su moneda, negativo para un saldo débito; null cuando el archivo no se pudo leer. |
| `file.creditCount` | integer (int32) | Cuántas de sus líneas son créditos, contadas a partir de sus líneas; null cuando el archivo no se pudo leer. |
| `file.creditSum` | integer (int64) | Lo que suman sus líneas crédito, en la unidad menor de su moneda, contado a partir de sus líneas; null cuando el archivo no se pudo leer. |
| `file.currency` | string | La moneda, por su código ISO 4217, como la dice el archivo: COP salvo que el archivo se haya rechazado; null cuando no se pudo leer. |
| `file.debitCount` | integer (int32) | Cuántas de sus líneas son débitos, contadas a partir de sus líneas; null cuando el archivo no se pudo leer. |
| `file.debitSum` | integer (int64) | Lo que suman sus líneas débito, en la unidad menor de su moneda, contado a partir de sus líneas; null cuando el archivo no se pudo leer. |
| `file.id` | string (uuid) | El identificador del archivo de liquidación. |
| `file.lineCount` | integer (int32) | Cuántas líneas tiene el archivo, contadas, no tomadas de los totales que dice; null cuando el archivo no se pudo leer. |
| `file.messageId` | string | El identificador de mensaje que trae el archivo; para un archivo que no se pudo leer, el que dio su entrada del buzón. |
| `file.openingBalance` | integer (int64) | El saldo inicial que dice el archivo, en la unidad menor de su moneda, negativo para un saldo débito; null cuando el archivo no se pudo leer. |
| `file.periodFrom` | string (date-time) | El inicio del periodo del archivo, como lo dice; null cuando el archivo no se pudo leer. |
| `file.periodTo` | string (date-time) | El fin del periodo del archivo, su corte: el libro mayor compara el archivo con las líneas de 1100 registradas antes de él. Null cuando el archivo no se pudo leer. |
| `file.photo` | object | Lo que la conciliación del archivo dejó en él; null hasta que se concilie el archivo. |
| `file.photo.differencesOpened` | object | Cuántas diferencias abrió la conciliación del archivo, con el tipo como clave (por ejemplo, `missing_in_ledger`); un tipo sin ninguna se omite, y el mapa queda vacío cuando no se abrió ninguna. |
| `file.photo.inTransit` | integer (int64) | Lo que estaba en tránsito cuando se concilió el archivo: lo que el libro mayor había registrado en 1100 desde el corte del archivo y que la conciliación todavía no había emparejado ni puesto en una diferencia, sin contar los ajustes, en la unidad menor de su moneda. |
| `file.photo.ledgerBalance` | integer (int64) | El saldo de la cuenta de compensación del riel (1100) en el libro mayor cuando se concilió el archivo, débitos menos créditos, en la unidad menor de su moneda. |
| `file.photo.matchedLines` | integer (int32) | Cuántas de las líneas del archivo se emparejaron con el libro mayor cuando se concilió: líneas que eran las primeras de su operación en cualquier archivo, cuya operación tenía líneas en el libro mayor y ninguna diferencia abierta. |
| `file.photo.openAmount` | integer (int64) | Lo que sumaban las diferencias abiertas de la organización cuando se concilió el archivo, cada una con su signo, en la unidad menor de su moneda. |
| `file.photo.unexplained` | integer (int64) | Lo que sobró del cuadre de la conciliación cuando se concilió el archivo, en la unidad menor de su moneda: cero cuando la igualdad se cumplía. |
| `file.receivedAt` | string (date-time) | Cuándo tomó el libro mayor el archivo del buzón. |
| `file.reconciledAt` | string (date-time) | Cuándo se concilió el archivo; null hasta entonces. |
| `file.rejectionReason` | string | Por qué se rechazó el archivo, en inglés; null salvo que esté rechazado. |
| `file.sequence` | integer (int32) | El número del archivo, como lo dice; el primer archivo es el 1. Null cuando el archivo no se pudo leer. |
| `file.settlementDate` | string (date) | La fecha de liquidación del riel simulado de pagos inmediatos que cierra el archivo, la fecha de su saldo final; null cuando el archivo no se pudo leer. |
| `file.sha256` | string | El SHA-256 de los bytes del archivo, en hexadecimal en minúsculas: el digest de lo que responde la descarga del contenido. |
| `file.size` | integer (int32) | Cuántos bytes tiene el archivo. |
| `file.status` | string | En qué estado está el archivo. `waiting_previous`: espera un archivo con el número anterior al suyo que no esté rechazado ni en espera; `validated`: pasó sus comprobaciones, abre donde cerró ese archivo, o en cero si es el primero, y espera a que se concilie; `rejected`: no se pudo leer o no pasó una comprobación, como dice `rejectionReason`, nunca se aplica y deja su número a otro archivo; `reconciled`: comparado con el libro mayor, como muestra `photo`. |
| `file.validatedAt` | string (date-time) | Cuándo se validó el archivo; null mientras espera el archivo anterior, y para un archivo rechazado. |
| `fileLine` | object | La línea de un archivo de la operación de la diferencia cuando se abrió, sin lo que la conciliación hizo con ella: su `role` y su `openDifferenceId` son null. Null cuando ningún archivo trajo una, como en `missing_in_rail`. |
| `fileLine.amount` | integer (int64) | El monto de la línea, en la unidad menor de su moneda; `direction` dice en qué sentido va. |
| `fileLine.bookedAt` | string (date-time) | Cuándo registró la línea el riel simulado, como lo dice el archivo. |
| `fileLine.direction` | string | En qué sentido mueve la línea la posición de la organización en el riel simulado. `credit`: le suma; `debit`: le resta. |
| `fileLine.endToEndId` | string | El identificador de extremo a extremo de una transferencia, como lo trae el archivo; null para una devolución, y cuando el archivo no trae ninguno. |
| `fileLine.kind` | string | Qué es la línea. `transfer`: una transferencia que liquidó el riel simulado; `return`: una devolución que envió la organización, entera o un reembolso. |
| `fileLine.lineNo` | integer (int32) | El número de la línea en el archivo, desde 1, en el orden del archivo. |
| `fileLine.openDifferenceId` | string (uuid) | La diferencia abierta a la que pertenece la línea, si la hay, entre las 10.000 diferencias abiertas más recientes de la organización: la de su operación para una línea `primary`, la suya propia para una `duplicate`. Null en otro caso, hasta que se concilie el archivo, y siempre en el `fileLine` de una diferencia. |
| `fileLine.originalTransactionId` | string | El identificador de transacción del riel de la transferencia que devuelve una devolución; null para una transferencia, y cuando el archivo no trae ninguno. |
| `fileLine.reference` | string | Aquello por lo que los dos lados conocen la operación: el identificador de transacción del riel de una transferencia, o el identificador que la organización le dio a una devolución. |
| `fileLine.role` | string | Lo que la conciliación hizo con la línea; null hasta que se concilie el archivo, y siempre null en el `fileLine` de una diferencia. `primary`: la primera línea de los archivos conciliados con su referencia y su sentido; `duplicate`: una posterior. |
| `fileLine.settlementDate` | string (date) | La fecha de liquidación del riel simulado en la que se liquidó la línea. |
| `history` | object[] | Cada cambio de la diferencia, primero el más antiguo. |
| `history[].actor` | string (uuid) | Quién lo hizo: el identificador de un miembro o de un token de API, o el identificador nulo para lo que hizo el sistema: abrir la diferencia, cancelar un ajuste, cerrarla por sí sola. |
| `history[].actorKind` | string | El tipo de actor que es `actor`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `history[].adjustmentId` | string (uuid) | El ajuste del que trata; null para `opened`, y para `closed` cuando la diferencia se cerró sola. |
| `history[].at` | string (date-time) | Cuándo pasó. |
| `history[].detail` | string | Más sobre lo que pasó: para `opened`, el tipo de la diferencia; para `cancelled` y `closed`, cómo se cerró la diferencia (`adjusted`, `late` o `reversed`); null en otro caso. |
| `history[].what` | string | Qué pasó. `opened`: la conciliación abrió la diferencia; `proposed`: se propuso un ajuste; `approved`: se aprobó un ajuste y se registró su asiento; `rejected`: se rechazó un ajuste; `withdrawn`: se retiró un ajuste; `cancelled`: el sistema canceló un ajuste pendiente; `closed`: se cerró la diferencia. |
| `ledgerLines` | object[] | Las líneas de la cuenta de compensación del riel que formaron la diferencia cuando se abrió, en el orden en que se registraron; una lista vacía cuando ninguna la formó, como en `missing_in_ledger`. |
| `ledgerLines[].amount` | integer (int64) | El monto de la línea, en la unidad menor de su moneda; `side` dice en qué sentido va. |
| `ledgerLines[].entryId` | string (uuid) | El identificador del asiento contable al que pertenece la línea. |
| `ledgerLines[].entryKind` | string | El tipo del asiento de la línea, como `incoming_payment`, `hold_capture`, `payment_return`, `manual` o `reversal`; nunca `reconciliation_adjustment`, cuyas líneas pertenecen a su diferencia. |
| `ledgerLines[].lineNo` | integer (int32) | El número de la línea en su asiento. |
| `ledgerLines[].recordedAt` | string (date-time) | Cuándo registró el libro mayor el asiento de la línea. |
| `ledgerLines[].reference` | string | La referencia del riel de la operación de la que viene el asiento de la línea: de un pago entrante, el identificador de transacción del riel; de una devolución o de un reembolso, el identificador que le dio la organización. Null cuando el asiento no viene de ninguna, como un asiento manual o una reversión. |
| `ledgerLines[].side` | string | El lado de la línea en la cuenta de compensación del riel. `debit`: le suma a la cuenta; `credit`: le resta. |
| `undoes` | object | La diferencia cuyo ajuste deshace una diferencia `late`; null para cualquier otro tipo. |
| `undoes.amount` | integer (int64) | Lo que le falta a la diferencia, en la unidad menor de su moneda, como efecto en la posición de la organización en el riel: lo que dice el archivo menos lo que dice el libro mayor, menos lo que sumaron los ajustes aprobados. Positivo cuando el riel dice que hay más; nunca cero. |
| `undoes.cause` | string | Lo que llegó y abrió una diferencia `late`; null para cualquier otro tipo. `rail`: una línea de un archivo; `ledger`: una línea que registró el libro mayor; `reversal`: una reversión que registró el libro mayor. |
| `undoes.closedAt` | string (date-time) | Cuándo se cerró la diferencia; null mientras está abierta. |
| `undoes.closedHow` | string | Cómo se cerró la diferencia; null mientras está abierta. `adjusted`: un ajuste aprobado registró su asiento; `late`: algo que le faltaba llegó después, en un archivo o en el libro mayor, y se cerró sola, con el resto, si lo hay, en una diferencia nueva; `reversed`: llegó la reversión de su línea del libro mayor, y se cerró sola. |
| `undoes.currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `undoes.dueAt` | string (date-time) | Cuándo se esperaba lo que le falta a la diferencia: el corte de un archivo, o cuándo registró el libro mayor la línea que la trajo después de un corte. `lateByMs` cuenta desde ese momento. |
| `undoes.fileId` | string (uuid) | El archivo de liquidación con el que se encontró la diferencia: el archivo que se estaba conciliando, o el último conciliado cuando lo que la formó llegó después del corte de ese archivo. |
| `undoes.id` | string (uuid) | El identificador de la diferencia. |
| `undoes.lateByMs` | integer (int64) | Cuánto tardó lo que llegó, en milisegundos desde `dueAt`; null salvo que la diferencia se haya cerrado como `late` o `reversed`. |
| `undoes.openedAt` | string (date-time) | Cuándo se abrió la diferencia. |
| `undoes.reference` | string | La referencia del riel de la operación: el identificador de transacción de una transferencia en el riel simulado, o el identificador que la organización le dio a una devolución; null para una línea del libro mayor que no tiene ninguna. |
| `undoes.status` | string | En qué estado está la diferencia. `open`: a la espera de resolverse; `closed`: resuelta, como dice `closedHow`. |
| `undoes.type` | string | El tipo de la diferencia. `missing_in_ledger`: una línea de un archivo a la que no responde ninguna línea del libro mayor; `missing_in_rail`: una línea del libro mayor, registrada antes del corte de un archivo, que ningún archivo trae y que ninguna reversión explica; `amount_mismatch`: la misma referencia y el mismo sentido en los dos lados, con otro monto; `duplicate`: una línea de un archivo cuya referencia y cuyo sentido trae una línea anterior de un archivo conciliado; `late`: lo que faltaba llegó después de que se aprobó su ajuste, y su asiento deshace ese ajuste. |
| `undoes.undoesDifferenceId` | string (uuid) | La diferencia cuyo ajuste aprobado deshace el asiento de una diferencia `late`; null para cualquier otro tipo. |

**Errores**

Propios: [`difference-not-found`](../problems.md#difference-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reconciliation/differences/019ae000-0000-7000-8000-000000000104"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "difference": {
    "id": "019ae000-0000-7000-8000-000000000104",
    "type": "duplicate",
    "amount": 2730000,
    "currency": "COP",
    "reference": "019ae000-0000-7000-8000-000000000114",
    "fileId": "019ae000-0000-7000-8000-000000000112",
    "status": "open",
    "closedHow": null,
    "lateByMs": null,
    "cause": null,
    "undoesDifferenceId": null,
    "dueAt": "2026-12-02T15:05:00Z",
    "openedAt": "2026-12-02T15:05:00Z",
    "closedAt": null
  },
  "fileLine": {
    "lineNo": 3,
    "direction": "credit",
    "kind": "transfer",
    "amount": 2730000,
    "reference": "019ae000-0000-7000-8000-000000000114",
    "endToEndId": "DEMOMKT0010",
    "originalTransactionId": null,
    "settlementDate": "2026-12-03",
    "bookedAt": "2026-12-02T15:05:00Z",
    "role": null,
    "openDifferenceId": null
  },
  "ledgerLines": [],
  "entry": {
    "debit": {
      "id": "019ae000-0000-7000-8000-000000000006",
      "code": "1100",
      "name": "Instant-payment rail clearing"
    },
    "credit": {
      "id": "019ae000-0000-7000-8000-000000000018",
      "code": "2800",
      "name": "Unidentified rail funds"
    },
    "amount": 2730000,
    "currency": "COP"
  },
  "file": {
    "id": "019ae000-0000-7000-8000-000000000112",
    "messageId": "0006dddddddddddddddddddddddddddd",
    "sequence": 2,
    "settlementDate": "2026-12-03",
    "periodFrom": "2026-12-02T15:05:00Z",
    "periodTo": "2026-12-02T15:05:00Z",
    "currency": "COP",
    "openingBalance": 27780000,
    "closingBalance": 52810000,
    "lineCount": 6,
    "creditCount": 6,
    "creditSum": 25030000,
    "debitCount": 0,
    "debitSum": 0,
    "sha256": "0004eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
    "size": 3749,
    "receivedAt": "2026-12-02T15:05:00Z",
    "status": "reconciled",
    "rejectionReason": null,
    "validatedAt": "2026-12-02T15:05:00Z",
    "reconciledAt": "2026-12-02T15:05:00Z",
    "photo": {
      "ledgerBalance": 55830000,
      "inTransit": 0,
      "openAmount": -3020000,
      "unexplained": 0,
      "matchedLines": 3,
      "differencesOpened": {
        "duplicate": 1,
        "amount_mismatch": 1,
        "missing_in_rail": 2,
        "missing_in_ledger": 1
      }
    }
  },
  "adjustments": [
    {
      "id": "019ae000-0000-7000-8000-000000000103",
      "differenceId": "019ae000-0000-7000-8000-000000000104",
      "status": "pending",
      "amount": 2730000,
      "effect": 2730000,
      "debitAccountId": "019ae000-0000-7000-8000-000000000006",
      "creditAccountId": "019ae000-0000-7000-8000-000000000018",
      "proposedBy": "019ac7a0-0000-7000-8000-000000000103",
      "proposedByKind": "person",
      "proposedAt": "2026-12-02T15:05:00Z",
      "proposalNote": "The settlement file carries this payment twice: hold the extra amount as unidentified funds.",
      "decidedBy": null,
      "decidedByKind": null,
      "decidedAt": null,
      "decisionNote": null,
      "cancelReason": null,
      "entryId": null
    }
  ],
  "history": [
    {
      "what": "opened",
      "actor": "019ae000-0000-7000-8000-000000000038",
      "actorKind": "system",
      "adjustmentId": null,
      "detail": "duplicate",
      "at": "2026-12-02T15:05:00Z"
    },
    {
      "what": "proposed",
      "actor": "019ac7a0-0000-7000-8000-000000000103",
      "actorKind": "person",
      "adjustmentId": "019ae000-0000-7000-8000-000000000103",
      "detail": null,
      "at": "2026-12-02T15:05:00Z"
    }
  ],
  "undoes": null
}
```

## `POST /api/v1/reconciliation/differences/{differenceId}/adjustments`

**Propone el asiento de ajuste de una diferencia**

Propone el asiento de ajuste de la diferencia, con una nota, para que otro miembro lo apruebe o lo rechace. Nadie elige sus cuentas ni su monto: los fija la diferencia, como muestra el `entry` de la diferencia. Solo una diferencia abierta sin un ajuste pendiente admite uno, y no se registra nada en el libro mayor hasta que se apruebe el ajuste. Responde 201 con el ajuste pendiente, y su dirección en el encabezado `Location`.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `reconciliation.resolve`; una sesión o un token de API | obligatorio | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `differenceId` | ruta | string (uuid), obligatorio | El identificador de la diferencia. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string, obligatorio | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. Obligatoria: una solicitud sin ella se responde con 400 idempotency-key-required. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `note` | string, obligatorio | Por qué se propone el ajuste, una nota que lee cada miembro de la organización: hasta 500 caracteres, contados tal como se envían, no en blanco. Se quitan los espacios a su alrededor. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `amount` | integer (int64) | El monto del asiento, el monto de la diferencia sin su signo, en la unidad menor de su moneda. |
| `cancelReason` | string | Por qué el sistema canceló el ajuste; null salvo que esté cancelado. `late`: llegó algo que le faltaba a la diferencia; `reversed`: llegó la reversión de su línea del libro mayor. |
| `creditAccountId` | string (uuid) | El identificador de la cuenta que acredita el asiento, fijada por la diferencia. |
| `debitAccountId` | string (uuid) | El identificador de la cuenta que debita el asiento, fijada por la diferencia. |
| `decidedAt` | string (date-time) | Cuándo se decidió el ajuste; null mientras está pendiente. |
| `decidedBy` | string (uuid) | Quién decidió el ajuste: el miembro que lo aprobó o lo rechazó, quien lo retiró, o el identificador nulo cuando lo canceló el sistema. Null mientras está pendiente. |
| `decidedByKind` | string | El tipo de actor que es `decidedBy`; null mientras el ajuste está pendiente. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `decisionNote` | string | La nota de la decisión: el motivo de un rechazo, o la nota de una aprobación cuando la tiene; null en otro caso. |
| `differenceId` | string (uuid) | El identificador de la diferencia que resuelve el ajuste. |
| `effect` | integer (int64) | El monto de la diferencia, con su signo, en la unidad menor de su moneda: positivo cuando el riel dice que hay más. |
| `entryId` | string (uuid) | El asiento contable que registró la aprobación, cuyo origen es el ajuste; null salvo que esté aprobado. |
| `id` | string (uuid) | El identificador del ajuste. |
| `proposalNote` | string | Por qué se propuso el ajuste, como lo escribió quien lo propuso. |
| `proposedAt` | string (date-time) | Cuándo se propuso el ajuste. |
| `proposedBy` | string (uuid) | Quién propuso el ajuste: el identificador de un miembro o de un token de API. |
| `proposedByKind` | string | El tipo de actor que es `proposedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `status` | string | En qué estado está el ajuste. `pending`: a la espera de una decisión; `approved`: se registró su asiento y se cerró la diferencia; `rejected`: rechazado, con una nota; `withdrawn`: retirado por quien lo propuso; `cancelled`: cancelado por el sistema cuando la diferencia se cerró sola. |

**Errores**

Propios: [`difference-not-found`](../problems.md#difference-not-found) (404), [`difference-not-open`](../problems.md#difference-not-open) (409), [`adjustment-pending`](../problems.md#adjustment-pending) (409); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave obligatoria.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-propose-0001' -H 'Content-Type: application/json' "$API/reconciliation/differences/019ae000-0000-7000-8000-000000000109/adjustments" \
  --data-binary @- <<'JSON'
{
  "note": "The ledger and the rail disagree on this payment: record what the settlement file says."
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000108",
  "differenceId": "019ae000-0000-7000-8000-000000000109",
  "status": "pending",
  "amount": 6400000,
  "effect": -6400000,
  "debitAccountId": "019ae000-0000-7000-8000-000000000027",
  "creditAccountId": "019ae000-0000-7000-8000-000000000006",
  "proposedBy": "019ae000-0000-7000-8000-000000000003",
  "proposedByKind": "token",
  "proposedAt": "2026-12-02T15:17:20Z",
  "proposalNote": "The ledger and the rail disagree on this payment: record what the settlement file says.",
  "decidedBy": null,
  "decidedByKind": null,
  "decidedAt": null,
  "decisionNote": null,
  "cancelReason": null,
  "entryId": null
}
```

## `POST /api/v1/reconciliation/mailbox/read`

**Lee ahora el buzón de la organización en el riel**

Le pide al riel simulado de pagos inmediatos las entradas del buzón de la organización posteriores a la última que se tomó, hasta un número que fija el servidor (50, salvo que se configure otra cosa), y guarda cada archivo de liquidación nuevo entero, con sus líneas, una sola vez; ninguna transacción queda abierta mientras el riel responde. Un archivo que no pasa una comprobación se guarda como rechazado, uno que todavía no puede seguir al archivo anterior espera, el mismo mensaje con el mismo contenido no cambia nada, y un mensaje o un número ya guardados con otro contenido se rechazan, salvo el número de un archivo rechazado. `entries` cuenta cada entrada que respondió el riel, también las que tomó primero una lectura que corría al mismo tiempo, y una cuya descarga falló o no coincidió con su SHA-256, con las que vienen después de ella, así que solo `stored`, `repeated`, `conflicts` y `rejected` dicen lo que hizo esta lectura. `rejected` cuenta los archivos que esta lectura guardó como rechazados, no un archivo en espera que se rechaza cuando llega el anterior. El worker concilia los archivos validados en orden, y lee cada buzón, por sí solo.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `reconciliation.resolve`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `answered` | boolean | Si el riel simulado respondió: siempre true, porque una lectura que el riel no responde se responde con 503 `rail-unavailable`. |
| `conflicts` | integer (int32) | Cuántas entradas trajeron, con otro contenido, un mensaje ya guardado o el número de un archivo guardado que no está rechazado: se rechazaron. |
| `entries` | integer (int32) | Cuántas entradas listó el riel después del cursor de la organización, hasta el límite del servidor: también las que tomó primero una lectura que corría al mismo tiempo, y una cuya descarga falló o no coincidió con su SHA-256, con las que vienen después de ella. Solo `stored`, `repeated`, `conflicts` y `rejected` dicen lo que hizo esta lectura. |
| `lastSequence` | integer (int64) | El número de la última entrada del buzón que recorrió esta lectura, incluidas las que otra lectura tomó primero; el número tras el cual empezó, cuando no recorrió ninguna. |
| `rejected` | integer (int32) | Cuántos de los archivos nuevos que guardó esta lectura se guardaron como rechazados, que también se cuentan en `stored`. No se cuenta un archivo que esperaba y que se rechaza cuando llega el anterior. |
| `repeated` | integer (int32) | Cuántas entradas trajeron un mensaje ya guardado, con el mismo contenido: sin efecto. |
| `stored` | integer (int32) | Cuántos archivos de liquidación nuevos guardó esta lectura, incluidos los rechazados. |

**Errores**

Propios: [`not-a-rail-participant`](../problems.md#not-a-rail-participant) (409), [`rail-unavailable`](../problems.md#rail-unavailable) (503); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/reconciliation/mailbox/read"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "answered": true,
  "entries": 0,
  "stored": 0,
  "repeated": 0,
  "conflicts": 0,
  "rejected": 0,
  "lastSequence": 3
}
```

## `GET /api/v1/reconciliation/proof`

**Lee el cuadre de la conciliación de la cuenta de compensación del riel**

Lee, en una sola instantánea, el saldo que tiene ahora en el libro mayor la cuenta de compensación del riel (1100) y lo comprueba contra el último archivo de liquidación conciliado: su saldo final, más lo que está en tránsito, menos lo que suman las diferencias abiertas. Lo que sobra de la igualdad es `unexplained`. Antes de que se concilie algún archivo, todo el saldo cuenta como en tránsito, también antes de que el libro mayor lea por primera vez el buzón de la organización en el riel.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `reconciliation.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `checkedAt` | string (date-time) | Cuándo se leyó el cuadre. |
| `closingBalance` | integer (int64) | El saldo final del último archivo conciliado, en la unidad menor de su moneda; 0 antes del primero. |
| `currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `file` | object | El último archivo de liquidación conciliado, en el que se apoya el cuadre; null antes del primero. |
| `file.cut` | string (date-time) | El fin del periodo del archivo: lo que el libro mayor registró en 1100 desde entonces, sin contar los ajustes, está en tránsito hasta que la conciliación lo empareje o lo ponga en una diferencia. |
| `file.id` | string (uuid) | El identificador del archivo de liquidación. |
| `file.sequence` | integer (int32) | El número del archivo. |
| `file.settlementDate` | string (date) | La fecha de liquidación del riel simulado que cierra el archivo. |
| `holds` | boolean | Si se cumple la igualdad: true cuando `unexplained` es cero. |
| `inTransit` | integer (int64) | Lo que el libro mayor registró en 1100 desde el corte del archivo y que la conciliación todavía no ha emparejado ni puesto en una diferencia, sin contar los ajustes, en la unidad menor de su moneda; antes del primer archivo conciliado, todo el saldo. |
| `ledgerBalance` | integer (int64) | El saldo que tiene ahora en el libro mayor la cuenta de compensación del riel (1100), débitos menos créditos, en la unidad menor de su moneda. |
| `openAmount` | integer (int64) | Lo que suman las diferencias abiertas, cada una con su signo, en la unidad menor de su moneda. |
| `openDifferences` | integer (int64) | Cuántas diferencias de la organización están abiertas. |
| `reconciled` | boolean | Si ya se concilió algún archivo de liquidación de la organización; false antes del primero, cuando todo el saldo cuenta como en tránsito. |
| `unexplained` | integer (int64) | Lo que sobra de la igualdad, en la unidad menor de su moneda: `ledgerBalance` menos `closingBalance` e `inTransit`, más `openAmount`. Cero cuando la igualdad se cumple. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reconciliation/proof"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "reconciled": true,
  "file": {
    "id": "019ae000-0000-7000-8000-000000000115",
    "sequence": 3,
    "settlementDate": "2026-12-04",
    "cut": "2026-12-02T15:05:00Z"
  },
  "ledgerBalance": 46260000,
  "closingBalance": 54360000,
  "inTransit": -13500000,
  "openDifferences": 2,
  "openAmount": -5400000,
  "unexplained": 0,
  "holds": true,
  "currency": "COP",
  "checkedAt": "2026-12-02T15:17:35Z"
}
```

## `GET /api/v1/reconciliation/settlement-files`

**Lista los archivos de liquidación de la organización**

Lee los archivos de liquidación que el libro mayor tomó del buzón de la organización en el riel simulado de pagos inmediatos, primero el más reciente, incluidos los rechazados: lo que dice cada uno, en qué estado está y, una vez conciliado, lo que su conciliación dejó en él.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `reconciliation.view`; una sesión o un token de API | no se lee | por cursor |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `status` | consulta | string | Solo los archivos en este estado. `waiting_previous`: espera un archivo con el número anterior al suyo que no esté rechazado ni en espera; `validated`: pasó sus comprobaciones, abre donde cerró ese archivo o en cero si es el primero, y espera a que se concilie; `rejected`: no se pudo leer o no pasó una comprobación, como dice su `rejectionReason`, nunca se aplica y deja su número a otro archivo; `reconciled`: comparado con el libro mayor. |
| `cursor` | consulta | string | El `nextCursor` de la página anterior; se omite para la primera página. |
| `limit` | consulta | integer (int32) | El tamaño de la página, de 1 a 200; 50 si se omite. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Los archivos de liquidación de la página, primero el más reciente. |
| `items[].closingBalance` | integer (int64) | El saldo final que dice el archivo, en la unidad menor de su moneda, negativo para un saldo débito; null cuando el archivo no se pudo leer. |
| `items[].creditCount` | integer (int32) | Cuántas de sus líneas son créditos, contadas a partir de sus líneas; null cuando el archivo no se pudo leer. |
| `items[].creditSum` | integer (int64) | Lo que suman sus líneas crédito, en la unidad menor de su moneda, contado a partir de sus líneas; null cuando el archivo no se pudo leer. |
| `items[].currency` | string | La moneda, por su código ISO 4217, como la dice el archivo: COP salvo que el archivo se haya rechazado; null cuando no se pudo leer. |
| `items[].debitCount` | integer (int32) | Cuántas de sus líneas son débitos, contadas a partir de sus líneas; null cuando el archivo no se pudo leer. |
| `items[].debitSum` | integer (int64) | Lo que suman sus líneas débito, en la unidad menor de su moneda, contado a partir de sus líneas; null cuando el archivo no se pudo leer. |
| `items[].id` | string (uuid) | El identificador del archivo de liquidación. |
| `items[].lineCount` | integer (int32) | Cuántas líneas tiene el archivo, contadas, no tomadas de los totales que dice; null cuando el archivo no se pudo leer. |
| `items[].messageId` | string | El identificador de mensaje que trae el archivo; para un archivo que no se pudo leer, el que dio su entrada del buzón. |
| `items[].openingBalance` | integer (int64) | El saldo inicial que dice el archivo, en la unidad menor de su moneda, negativo para un saldo débito; null cuando el archivo no se pudo leer. |
| `items[].periodFrom` | string (date-time) | El inicio del periodo del archivo, como lo dice; null cuando el archivo no se pudo leer. |
| `items[].periodTo` | string (date-time) | El fin del periodo del archivo, su corte: el libro mayor compara el archivo con las líneas de 1100 registradas antes de él. Null cuando el archivo no se pudo leer. |
| `items[].photo` | object | Lo que la conciliación del archivo dejó en él; null hasta que se concilie el archivo. |
| `items[].photo.differencesOpened` | object | Cuántas diferencias abrió la conciliación del archivo, con el tipo como clave (por ejemplo, `missing_in_ledger`); un tipo sin ninguna se omite, y el mapa queda vacío cuando no se abrió ninguna. |
| `items[].photo.inTransit` | integer (int64) | Lo que estaba en tránsito cuando se concilió el archivo: lo que el libro mayor había registrado en 1100 desde el corte del archivo y que la conciliación todavía no había emparejado ni puesto en una diferencia, sin contar los ajustes, en la unidad menor de su moneda. |
| `items[].photo.ledgerBalance` | integer (int64) | El saldo de la cuenta de compensación del riel (1100) en el libro mayor cuando se concilió el archivo, débitos menos créditos, en la unidad menor de su moneda. |
| `items[].photo.matchedLines` | integer (int32) | Cuántas de las líneas del archivo se emparejaron con el libro mayor cuando se concilió: líneas que eran las primeras de su operación en cualquier archivo, cuya operación tenía líneas en el libro mayor y ninguna diferencia abierta. |
| `items[].photo.openAmount` | integer (int64) | Lo que sumaban las diferencias abiertas de la organización cuando se concilió el archivo, cada una con su signo, en la unidad menor de su moneda. |
| `items[].photo.unexplained` | integer (int64) | Lo que sobró del cuadre de la conciliación cuando se concilió el archivo, en la unidad menor de su moneda: cero cuando la igualdad se cumplía. |
| `items[].receivedAt` | string (date-time) | Cuándo tomó el libro mayor el archivo del buzón. |
| `items[].reconciledAt` | string (date-time) | Cuándo se concilió el archivo; null hasta entonces. |
| `items[].rejectionReason` | string | Por qué se rechazó el archivo, en inglés; null salvo que esté rechazado. |
| `items[].sequence` | integer (int32) | El número del archivo, como lo dice; el primer archivo es el 1. Null cuando el archivo no se pudo leer. |
| `items[].settlementDate` | string (date) | La fecha de liquidación del riel simulado de pagos inmediatos que cierra el archivo, la fecha de su saldo final; null cuando el archivo no se pudo leer. |
| `items[].sha256` | string | El SHA-256 de los bytes del archivo, en hexadecimal en minúsculas: el digest de lo que responde la descarga del contenido. |
| `items[].size` | integer (int32) | Cuántos bytes tiene el archivo. |
| `items[].status` | string | En qué estado está el archivo. `waiting_previous`: espera un archivo con el número anterior al suyo que no esté rechazado ni en espera; `validated`: pasó sus comprobaciones, abre donde cerró ese archivo, o en cero si es el primero, y espera a que se concilie; `rejected`: no se pudo leer o no pasó una comprobación, como dice `rejectionReason`, nunca se aplica y deja su número a otro archivo; `reconciled`: comparado con el libro mayor, como muestra `photo`. |
| `items[].validatedAt` | string (date-time) | Cuándo se validó el archivo; null mientras espera el archivo anterior, y para un archivo rechazado. |
| `nextCursor` | string | El cursor de la página siguiente, que se envía de vuelta como `cursor`; null en la última página. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reconciliation/settlement-files?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000115",
      "messageId": "0007dddddddddddddddddddddddddddd",
      "sequence": 3,
      "settlementDate": "2026-12-04",
      "periodFrom": "2026-12-02T15:05:00Z",
      "periodTo": "2026-12-02T15:05:00Z",
      "currency": "COP",
      "openingBalance": 52810000,
      "closingBalance": 54360000,
      "lineCount": 1,
      "creditCount": 1,
      "creditSum": 1550000,
      "debitCount": 0,
      "debitSum": 0,
      "sha256": "0005eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "size": 1662,
      "receivedAt": "2026-12-02T15:05:00Z",
      "status": "reconciled",
      "rejectionReason": null,
      "validatedAt": "2026-12-02T15:05:00Z",
      "reconciledAt": "2026-12-02T15:05:00Z",
      "photo": {
        "ledgerBalance": 57030000,
        "inTransit": 0,
        "openAmount": -2670000,
        "unexplained": 0,
        "matchedLines": 1,
        "differencesOpened": {}
      }
    },
    {
      "id": "019ae000-0000-7000-8000-000000000112",
      "messageId": "0006dddddddddddddddddddddddddddd",
      "sequence": 2,
      "settlementDate": "2026-12-03",
      "periodFrom": "2026-12-02T15:05:00Z",
      "periodTo": "2026-12-02T15:05:00Z",
      "currency": "COP",
      "openingBalance": 27780000,
      "closingBalance": 52810000,
      "lineCount": 6,
      "creditCount": 6,
      "creditSum": 25030000,
      "debitCount": 0,
      "debitSum": 0,
      "sha256": "0004eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
      "size": 3749,
      "receivedAt": "2026-12-02T15:05:00Z",
      "status": "reconciled",
      "rejectionReason": null,
      "validatedAt": "2026-12-02T15:05:00Z",
      "reconciledAt": "2026-12-02T15:05:00Z",
      "photo": {
        "ledgerBalance": 55830000,
        "inTransit": 0,
        "openAmount": -3020000,
        "unexplained": 0,
        "matchedLines": 3,
        "differencesOpened": {
          "duplicate": 1,
          "amount_mismatch": 1,
          "missing_in_rail": 2,
          "missing_in_ledger": 1
        }
      }
    }
  ],
  "nextCursor": "EXAMPLE-cursor-7"
}
```

## `GET /api/v1/reconciliation/settlement-files/{fileId}`

**Obtiene un archivo de liquidación con sus líneas, sus diferencias y sus entradas del buzón**

Lee un archivo de liquidación de la organización con sus líneas y lo que la conciliación hizo con cada una, las diferencias encontradas con él y las entradas del buzón del riel que lo trajeron.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `reconciliation.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `fileId` | ruta | string (uuid), obligatorio | El identificador del archivo de liquidación. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `differences` | object[] | Las diferencias encontradas con el archivo, primero la más reciente: como mucho las 1.000 más recientes. |
| `differences[].amount` | integer (int64) | Lo que le falta a la diferencia, en la unidad menor de su moneda, como efecto en la posición de la organización en el riel: lo que dice el archivo menos lo que dice el libro mayor, menos lo que sumaron los ajustes aprobados. Positivo cuando el riel dice que hay más; nunca cero. |
| `differences[].cause` | string | Lo que llegó y abrió una diferencia `late`; null para cualquier otro tipo. `rail`: una línea de un archivo; `ledger`: una línea que registró el libro mayor; `reversal`: una reversión que registró el libro mayor. |
| `differences[].closedAt` | string (date-time) | Cuándo se cerró la diferencia; null mientras está abierta. |
| `differences[].closedHow` | string | Cómo se cerró la diferencia; null mientras está abierta. `adjusted`: un ajuste aprobado registró su asiento; `late`: algo que le faltaba llegó después, en un archivo o en el libro mayor, y se cerró sola, con el resto, si lo hay, en una diferencia nueva; `reversed`: llegó la reversión de su línea del libro mayor, y se cerró sola. |
| `differences[].currency` | string | La moneda, por su código ISO 4217: siempre COP. |
| `differences[].dueAt` | string (date-time) | Cuándo se esperaba lo que le falta a la diferencia: el corte de un archivo, o cuándo registró el libro mayor la línea que la trajo después de un corte. `lateByMs` cuenta desde ese momento. |
| `differences[].fileId` | string (uuid) | El archivo de liquidación con el que se encontró la diferencia: el archivo que se estaba conciliando, o el último conciliado cuando lo que la formó llegó después del corte de ese archivo. |
| `differences[].id` | string (uuid) | El identificador de la diferencia. |
| `differences[].lateByMs` | integer (int64) | Cuánto tardó lo que llegó, en milisegundos desde `dueAt`; null salvo que la diferencia se haya cerrado como `late` o `reversed`. |
| `differences[].openedAt` | string (date-time) | Cuándo se abrió la diferencia. |
| `differences[].reference` | string | La referencia del riel de la operación: el identificador de transacción de una transferencia en el riel simulado, o el identificador que la organización le dio a una devolución; null para una línea del libro mayor que no tiene ninguna. |
| `differences[].status` | string | En qué estado está la diferencia. `open`: a la espera de resolverse; `closed`: resuelta, como dice `closedHow`. |
| `differences[].type` | string | El tipo de la diferencia. `missing_in_ledger`: una línea de un archivo a la que no responde ninguna línea del libro mayor; `missing_in_rail`: una línea del libro mayor, registrada antes del corte de un archivo, que ningún archivo trae y que ninguna reversión explica; `amount_mismatch`: la misma referencia y el mismo sentido en los dos lados, con otro monto; `duplicate`: una línea de un archivo cuya referencia y cuyo sentido trae una línea anterior de un archivo conciliado; `late`: lo que faltaba llegó después de que se aprobó su ajuste, y su asiento deshace ese ajuste. |
| `differences[].undoesDifferenceId` | string (uuid) | La diferencia cuyo ajuste aprobado deshace el asiento de una diferencia `late`; null para cualquier otro tipo. |
| `file` | object | El archivo de liquidación. |
| `file.closingBalance` | integer (int64) | El saldo final que dice el archivo, en la unidad menor de su moneda, negativo para un saldo débito; null cuando el archivo no se pudo leer. |
| `file.creditCount` | integer (int32) | Cuántas de sus líneas son créditos, contadas a partir de sus líneas; null cuando el archivo no se pudo leer. |
| `file.creditSum` | integer (int64) | Lo que suman sus líneas crédito, en la unidad menor de su moneda, contado a partir de sus líneas; null cuando el archivo no se pudo leer. |
| `file.currency` | string | La moneda, por su código ISO 4217, como la dice el archivo: COP salvo que el archivo se haya rechazado; null cuando no se pudo leer. |
| `file.debitCount` | integer (int32) | Cuántas de sus líneas son débitos, contadas a partir de sus líneas; null cuando el archivo no se pudo leer. |
| `file.debitSum` | integer (int64) | Lo que suman sus líneas débito, en la unidad menor de su moneda, contado a partir de sus líneas; null cuando el archivo no se pudo leer. |
| `file.id` | string (uuid) | El identificador del archivo de liquidación. |
| `file.lineCount` | integer (int32) | Cuántas líneas tiene el archivo, contadas, no tomadas de los totales que dice; null cuando el archivo no se pudo leer. |
| `file.messageId` | string | El identificador de mensaje que trae el archivo; para un archivo que no se pudo leer, el que dio su entrada del buzón. |
| `file.openingBalance` | integer (int64) | El saldo inicial que dice el archivo, en la unidad menor de su moneda, negativo para un saldo débito; null cuando el archivo no se pudo leer. |
| `file.periodFrom` | string (date-time) | El inicio del periodo del archivo, como lo dice; null cuando el archivo no se pudo leer. |
| `file.periodTo` | string (date-time) | El fin del periodo del archivo, su corte: el libro mayor compara el archivo con las líneas de 1100 registradas antes de él. Null cuando el archivo no se pudo leer. |
| `file.photo` | object | Lo que la conciliación del archivo dejó en él; null hasta que se concilie el archivo. |
| `file.photo.differencesOpened` | object | Cuántas diferencias abrió la conciliación del archivo, con el tipo como clave (por ejemplo, `missing_in_ledger`); un tipo sin ninguna se omite, y el mapa queda vacío cuando no se abrió ninguna. |
| `file.photo.inTransit` | integer (int64) | Lo que estaba en tránsito cuando se concilió el archivo: lo que el libro mayor había registrado en 1100 desde el corte del archivo y que la conciliación todavía no había emparejado ni puesto en una diferencia, sin contar los ajustes, en la unidad menor de su moneda. |
| `file.photo.ledgerBalance` | integer (int64) | El saldo de la cuenta de compensación del riel (1100) en el libro mayor cuando se concilió el archivo, débitos menos créditos, en la unidad menor de su moneda. |
| `file.photo.matchedLines` | integer (int32) | Cuántas de las líneas del archivo se emparejaron con el libro mayor cuando se concilió: líneas que eran las primeras de su operación en cualquier archivo, cuya operación tenía líneas en el libro mayor y ninguna diferencia abierta. |
| `file.photo.openAmount` | integer (int64) | Lo que sumaban las diferencias abiertas de la organización cuando se concilió el archivo, cada una con su signo, en la unidad menor de su moneda. |
| `file.photo.unexplained` | integer (int64) | Lo que sobró del cuadre de la conciliación cuando se concilió el archivo, en la unidad menor de su moneda: cero cuando la igualdad se cumplía. |
| `file.receivedAt` | string (date-time) | Cuándo tomó el libro mayor el archivo del buzón. |
| `file.reconciledAt` | string (date-time) | Cuándo se concilió el archivo; null hasta entonces. |
| `file.rejectionReason` | string | Por qué se rechazó el archivo, en inglés; null salvo que esté rechazado. |
| `file.sequence` | integer (int32) | El número del archivo, como lo dice; el primer archivo es el 1. Null cuando el archivo no se pudo leer. |
| `file.settlementDate` | string (date) | La fecha de liquidación del riel simulado de pagos inmediatos que cierra el archivo, la fecha de su saldo final; null cuando el archivo no se pudo leer. |
| `file.sha256` | string | El SHA-256 de los bytes del archivo, en hexadecimal en minúsculas: el digest de lo que responde la descarga del contenido. |
| `file.size` | integer (int32) | Cuántos bytes tiene el archivo. |
| `file.status` | string | En qué estado está el archivo. `waiting_previous`: espera un archivo con el número anterior al suyo que no esté rechazado ni en espera; `validated`: pasó sus comprobaciones, abre donde cerró ese archivo, o en cero si es el primero, y espera a que se concilie; `rejected`: no se pudo leer o no pasó una comprobación, como dice `rejectionReason`, nunca se aplica y deja su número a otro archivo; `reconciled`: comparado con el libro mayor, como muestra `photo`. |
| `file.validatedAt` | string (date-time) | Cuándo se validó el archivo; null mientras espera el archivo anterior, y para un archivo rechazado. |
| `lines` | object[] | Las líneas del archivo, en el orden del archivo, cada una con lo que la conciliación hizo con ella. |
| `lines[].amount` | integer (int64) | El monto de la línea, en la unidad menor de su moneda; `direction` dice en qué sentido va. |
| `lines[].bookedAt` | string (date-time) | Cuándo registró la línea el riel simulado, como lo dice el archivo. |
| `lines[].direction` | string | En qué sentido mueve la línea la posición de la organización en el riel simulado. `credit`: le suma; `debit`: le resta. |
| `lines[].endToEndId` | string | El identificador de extremo a extremo de una transferencia, como lo trae el archivo; null para una devolución, y cuando el archivo no trae ninguno. |
| `lines[].kind` | string | Qué es la línea. `transfer`: una transferencia que liquidó el riel simulado; `return`: una devolución que envió la organización, entera o un reembolso. |
| `lines[].lineNo` | integer (int32) | El número de la línea en el archivo, desde 1, en el orden del archivo. |
| `lines[].openDifferenceId` | string (uuid) | La diferencia abierta a la que pertenece la línea, si la hay, entre las 10.000 diferencias abiertas más recientes de la organización: la de su operación para una línea `primary`, la suya propia para una `duplicate`. Null en otro caso, hasta que se concilie el archivo, y siempre en el `fileLine` de una diferencia. |
| `lines[].originalTransactionId` | string | El identificador de transacción del riel de la transferencia que devuelve una devolución; null para una transferencia, y cuando el archivo no trae ninguno. |
| `lines[].reference` | string | Aquello por lo que los dos lados conocen la operación: el identificador de transacción del riel de una transferencia, o el identificador que la organización le dio a una devolución. |
| `lines[].role` | string | Lo que la conciliación hizo con la línea; null hasta que se concilie el archivo, y siempre null en el `fileLine` de una diferencia. `primary`: la primera línea de los archivos conciliados con su referencia y su sentido; `duplicate`: una posterior. |
| `lines[].settlementDate` | string (date) | La fecha de liquidación del riel simulado en la que se liquidó la línea. |
| `receipts` | object[] | Las entradas del buzón del riel que trajeron el archivo, en el orden del buzón. |
| `receipts[].detail` | string | Lo que hizo la entrada, en inglés: null para `stored`; para `repeated`, que no tuvo efecto. |
| `receipts[].mailboxSequence` | integer (int64) | El número de la entrada en el buzón de la organización en el riel simulado. |
| `receipts[].outcome` | string | Qué fue la entrada. `stored`: trajo el archivo, que se guardó entonces por primera vez, rechazado o no; `repeated`: otra vez el mismo mensaje con el mismo contenido, sin efecto. |
| `receipts[].receivedAt` | string (date-time) | Cuándo tomó el libro mayor la entrada del buzón. |

**Errores**

Propios: [`settlement-file-not-found`](../problems.md#settlement-file-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reconciliation/settlement-files/019ae000-0000-7000-8000-000000000112"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "file": {
    "id": "019ae000-0000-7000-8000-000000000112",
    "messageId": "0006dddddddddddddddddddddddddddd",
    "sequence": 2,
    "settlementDate": "2026-12-03",
    "periodFrom": "2026-12-02T15:05:00Z",
    "periodTo": "2026-12-02T15:05:00Z",
    "currency": "COP",
    "openingBalance": 27780000,
    "closingBalance": 52810000,
    "lineCount": 6,
    "creditCount": 6,
    "creditSum": 25030000,
    "debitCount": 0,
    "debitSum": 0,
    "sha256": "0004eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
    "size": 3749,
    "receivedAt": "2026-12-02T15:05:00Z",
    "status": "reconciled",
    "rejectionReason": null,
    "validatedAt": "2026-12-02T15:05:00Z",
    "reconciledAt": "2026-12-02T15:05:00Z",
    "photo": {
      "ledgerBalance": 55830000,
      "inTransit": 0,
      "openAmount": -3020000,
      "unexplained": 0,
      "matchedLines": 3,
      "differencesOpened": {
        "duplicate": 1,
        "amount_mismatch": 1,
        "missing_in_rail": 2,
        "missing_in_ledger": 1
      }
    }
  },
  "lines": [
    {
      "lineNo": 1,
      "direction": "credit",
      "kind": "transfer",
      "amount": 13200000,
      "reference": "019ae000-0000-7000-8000-000000000032",
      "endToEndId": "DEMOMKT0009",
      "originalTransactionId": null,
      "settlementDate": "2026-12-03",
      "bookedAt": "2026-12-02T15:05:00Z",
      "role": "primary",
      "openDifferenceId": null
    },
    {
      "lineNo": 2,
      "direction": "credit",
      "kind": "transfer",
      "amount": 2730000,
      "reference": "019ae000-0000-7000-8000-000000000114",
      "endToEndId": "DEMOMKT0010",
      "originalTransactionId": null,
      "settlementDate": "2026-12-03",
      "bookedAt": "2026-12-02T15:05:00Z",
      "role": "primary",
      "openDifferenceId": null
    },
    {
      "lineNo": 3,
      "direction": "credit",
      "kind": "transfer",
      "amount": 2730000,
      "reference": "019ae000-0000-7000-8000-000000000114",
      "endToEndId": "DEMOMKT0010",
      "originalTransactionId": null,
      "settlementDate": "2026-12-03",
      "bookedAt": "2026-12-02T15:05:00Z",
      "role": "duplicate",
      "openDifferenceId": "019ae000-0000-7000-8000-000000000104"
    }
  ],
  "differences": [
    {
      "id": "019ae000-0000-7000-8000-000000000110",
      "type": "missing_in_rail",
      "amount": -1550000,
      "currency": "COP",
      "reference": "019ae000-0000-7000-8000-000000000111",
      "fileId": "019ae000-0000-7000-8000-000000000112",
      "status": "closed",
      "closedHow": "late",
      "lateByMs": 2000,
      "cause": null,
      "undoesDifferenceId": null,
      "dueAt": "2026-12-02T15:05:00Z",
      "openedAt": "2026-12-02T15:05:00Z",
      "closedAt": "2026-12-02T15:05:00Z"
    },
    {
      "id": "019ae000-0000-7000-8000-000000000109",
      "type": "missing_in_rail",
      "amount": -6400000,
      "currency": "COP",
      "reference": "019ae000-0000-7000-8000-000000000113",
      "fileId": "019ae000-0000-7000-8000-000000000112",
      "status": "open",
      "closedHow": null,
      "lateByMs": null,
      "cause": null,
      "undoesDifferenceId": null,
      "dueAt": "2026-12-02T15:05:00Z",
      "openedAt": "2026-12-02T15:05:00Z",
      "closedAt": null
    },
    {
      "id": "019ae000-0000-7000-8000-000000000107",
      "type": "missing_in_ledger",
      "amount": 1000000,
      "currency": "COP",
      "reference": "019ae000-0000-7000-8000-000000000116",
      "fileId": "019ae000-0000-7000-8000-000000000112",
      "status": "open",
      "closedHow": null,
      "lateByMs": null,
      "cause": null,
      "undoesDifferenceId": null,
      "dueAt": "2026-12-02T15:05:00Z",
      "openedAt": "2026-12-02T15:05:00Z",
      "closedAt": null
    }
  ],
  "receipts": [
    {
      "mailboxSequence": 2,
      "outcome": "stored",
      "detail": null,
      "receivedAt": "2026-12-02T15:05:00Z"
    }
  ]
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/reconciliation.json) las trae enteras.

## `GET /api/v1/reconciliation/settlement-files/{fileId}/content`

**Descarga los bytes de un archivo de liquidación**

Responde los bytes del archivo exactamente como el libro mayor los tomó del riel simulado de pagos inmediatos, los mismos en cada solicitud, como un adjunto `application/xml` con un nombre hecho de su número y su fecha de liquidación, como `settlement-file-000002-20261128.xml`, o de su identificador cuando no se pudo leer. Son un archivo de liquidación camt.053.001.08, salvo que el archivo no se haya podido leer. El encabezado `Repr-Digest` lleva su SHA-256 en Base64: el digest que el `sha256` del archivo da en hexadecimal.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `reconciliation.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `fileId` | ruta | string (uuid), obligatorio | El identificador del archivo de liquidación. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/xml`)

Sin cuerpo.

**Errores**

Propios: [`settlement-file-not-found`](../problems.md#settlement-file-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/reconciliation/settlement-files/019ae000-0000-7000-8000-000000000112/content"
```

```http
HTTP/1.1 200
Content-Type: application/xml

<?xml version="1.0" encoding="UTF-8"?><Document xmlns="urn:iso:std:iso:20022:tech:xsd:camt.053.001.08"><BkToCstmrStmt><GrpHdr><MsgId>0006dddddddddddddddddddddddddddd</MsgId><CreDtTm>2026-12-02T15:05:00Z</CreDtTm></GrpHdr><Stmt><Id>100002-20261210</Id><ElctrncSeqNb>2</ElctrncSeqNb><CreDtTm>2026-12-02T15:05:00Z</CreDtTm><FrToDt><FrDtTm>2026-12-02T15:05:00Z</FrDtTm><ToDtTm>2026-12-02T15:05:00Z</ToDtTm></FrToDt><Acct><Id><Othr><Id>100002</Id><SchmeNm><Prtry>SIMULATED-RAIL-PARTICIPANT</Prtry></SchmeNm></Othr></Id><Ccy>COP</Ccy><Svcr><FinInstnId><Othr><Id>SIMULATED-RAIL</Id></Othr></FinInstnId></Svcr></Acct><Bal><Tp><CdOrPrtry><Cd>OPBD</Cd></CdOrPrtry></Tp><Amt Ccy="COP">277800.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Dt><Dt>2026-12-03</Dt></Dt></Bal><Bal><Tp><CdOrPrtry><Cd>CLBD</Cd></CdOrPrtry></Tp><Amt Ccy="COP">528100.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Dt><Dt>2026-12-03</Dt></Dt></Bal><TxsSummry><TtlNtries><NbOfNtries>6</NbOfNtries><Sum>250300.00</Sum><TtlNetNtry><Amt>250300.00</Amt><CdtDbtInd>CRDT</CdtDbtInd></TtlNetNtry></TtlNtries><TtlCdtNtries><NbOfNtries>6</NbOfNtries><Sum>250300.00</Sum></TtlCdtNtries><TtlDbtNtries><NbOfNtries>0</NbOfNtries><Sum>0.00</Sum></TtlDbtNtries></TxsSummry><Ntry><NtryRef>1</NtryRef><Amt Ccy="COP">132000.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts><Cd>BOOK</Cd></Sts><BookgDt><DtTm>2026-12-02T15:05:00Z</DtTm></BookgDt><ValDt><Dt>2026-12-03</Dt></ValDt><BkTxCd><Prtry><Cd>TRANSFER</Cd><Issr>SIMULATED-RAIL</Issr></Prtry></BkTxCd><NtryDtls><TxDtls><Refs><EndToEndId>DEMOMKT0009</EndToEndId><TxId>019ae000-0000-7000-8000-000000000032</TxId></Refs></TxDtls></NtryDtls></Ntry><Ntry><NtryRef>2</NtryRef><Amt Ccy="COP">27300.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts><Cd>BOOK</Cd></Sts><BookgDt><DtTm>2026-12-02T15:05:00Z</DtTm></BookgDt><ValDt><Dt>2026-12-03</Dt></ValDt><BkTxCd><Prtry><Cd>TRANSFER</Cd><Issr>SIMULATED-RAIL</Issr></Prtry></BkTxCd><NtryDtls><TxDtls><Refs><EndToEndId>DEMOMKT0010</EndToEndId><TxId>019ae000-0000-7000-8000-000000000114</TxId></Refs></TxDtls></NtryDtls></Ntry><Ntry><NtryRef>3</NtryRef><Amt Ccy="COP">27300.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts><Cd>BOOK</Cd></Sts><BookgDt><DtTm>2026-12-02T15:05:00Z</DtTm></BookgDt><ValDt><Dt>2026-12-03</Dt></ValDt><BkTxCd><Prtry><Cd>TRANSFER</Cd><Issr>SIMULATED-RAIL</Issr></Prtry></BkTxCd><NtryDtls><TxDtls><Refs><EndToEndId>DEMOMKT0010</EndToEndId><TxId>019ae000-0000-7000-8000-000000000114</TxId></Refs></TxDtls></NtryDtls></Ntry><Ntry><NtryRef>4</NtryRef><Amt Ccy="COP">43800.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts><Cd>BOOK</Cd></Sts><BookgDt><DtTm>2026-12-02T15:05:00Z</DtTm></BookgDt><ValDt><Dt>2026-12-03</Dt></ValDt><BkTxCd><Prtry><Cd>TRANSFER</Cd><Issr>SIMULATED-RAIL</Issr></Prtry></BkTxCd><NtryDtls><TxDtls><Refs><EndToEndId>DEMOMKT0011</EndToEndId><TxId>019ae000-0000-7000-8000-000000000037</TxId></Refs></TxDtls></NtryDtls></Ntry><Ntry><NtryRef>5</NtryRef><Amt Ccy="COP">9900.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts><Cd>BOOK</Cd></Sts><BookgDt><DtTm>2026-12-02T15:05:00Z</DtTm></BookgDt><ValDt><Dt>2026-12-03</Dt></ValDt><BkTxCd><Prtry><Cd>TRANSFER</Cd><Issr>SIMULATED-RAIL</Issr></Prtry></BkTxCd><NtryDtls><TxDtls><Refs><EndToEndId>DEMOMKT0012</EndToEndId><TxId>019ae000-0000-7000-8000-000000000045</TxId></Refs></TxDtls></NtryDtls></Ntry><Ntry><NtryRef>6</NtryRef><Amt Ccy="COP">10000.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Sts><Cd>BOOK</Cd></Sts><BookgDt><DtTm>2026-12-02T15:05:00Z</DtTm></BookgDt><ValDt><Dt>2026-12-03</Dt></ValDt><BkTxCd><Prtry><Cd>TRANSFER</Cd><Issr>SIMULATED-RAIL</Issr></Prtry></BkTxCd><NtryDtls><TxDtls><Refs><EndToEndId>SIMPHANTOM2026121001</EndToEndId><TxId>019ae000-0000-7000-8000-000000000116</TxId></Refs></TxDtls></NtryDtls></Ntry></Stmt></BkToCstmrStmt></Document>
```
