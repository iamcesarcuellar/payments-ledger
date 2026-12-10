# Webhooks

[English](../../../api/reference/webhooks.md) <!-- source: sha256 3a2ee5b616fe21ca -->

Destinos del webhook, sus secretos y sus entregas.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/webhooks`](#get-apiv1webhooks) | Lista los destinos del webhook de la organización |
| [`POST /api/v1/webhooks`](#post-apiv1webhooks) | Crea un destino del webhook |
| [`GET /api/v1/webhooks/event-types`](#get-apiv1webhooksevent-types) | Lista los tipos de evento que puede recibir un destino del webhook |
| [`GET /api/v1/webhooks/{webhookId}`](#get-apiv1webhookswebhookid) | Obtiene un destino del webhook |
| [`GET /api/v1/webhooks/{webhookId}/deliveries`](#get-apiv1webhookswebhookiddeliveries) | Lista las entregas de un destino del webhook |
| [`GET /api/v1/webhooks/{webhookId}/deliveries/{deliveryId}`](#get-apiv1webhookswebhookiddeliveriesdeliveryid) | Obtiene una entrega con sus intentos y su evento |
| [`POST /api/v1/webhooks/{webhookId}/deliveries/{deliveryId}/resend`](#post-apiv1webhookswebhookiddeliveriesdeliveryidresend) | Reenvía una entrega a mano |
| [`POST /api/v1/webhooks/{webhookId}/disable`](#post-apiv1webhookswebhookiddisable) | Desactiva un destino del webhook |
| [`POST /api/v1/webhooks/{webhookId}/pause`](#post-apiv1webhookswebhookidpause) | Pausa un destino del webhook |
| [`POST /api/v1/webhooks/{webhookId}/resume`](#post-apiv1webhookswebhookidresume) | Reanuda un destino del webhook |
| [`POST /api/v1/webhooks/{webhookId}/secret`](#post-apiv1webhookswebhookidsecret) | Rota el secreto de un destino del webhook |

## `GET /api/v1/webhooks`

**Lista los destinos del webhook de la organización**

Lee cada destino del webhook de la organización, primero el más reciente, sea cual sea su estado, sin sus secretos.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `webhooks.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Los destinos del webhook de la organización, primero el más reciente, sin sus secretos. |
| `items[].consecutiveFailures` | integer (int32) | Cuántas de sus entregas fallaron seguidas; vuelve a 0 cuando se entrega una o se reanuda el destino. Al llegar a 3, salvo que se configure otra cosa, el sistema lo desactiva. |
| `items[].createdAt` | string (date-time) | Cuándo se creó el destino del webhook. |
| `items[].createdBy` | string (uuid) | Quién creó el destino: el identificador de un miembro o de un token de API. |
| `items[].createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `items[].description` | string | Para qué es el destino. |
| `items[].disabledReason` | string | Quién desactivó el destino; null salvo que esté desactivado. `by_member`: un miembro o un token de API, a mano; `consecutive_failures`: el sistema, después de que fallaron 3 entregas seguidas (salvo que se configure otra cosa). |
| `items[].eventTypes` | string[] | Los tipos de evento que recibe el destino, en el orden en que se nombraron. |
| `items[].id` | string (uuid) | El identificador del destino del webhook. |
| `items[].secret` | string | El secreto que firma sus entregas, 43 caracteres de Base64 seguro para URL. Solo en la respuesta que creó el destino o rotó su secreto; se omite en cualquier otra respuesta, incluidas las repeticiones de esas respuestas. |
| `items[].secretRotatedAt` | string (date-time) | Cuándo se reemplazó su secreto por última vez; cuándo se creó el destino, si nunca se ha reemplazado. |
| `items[].status` | string | En qué estado está el destino. `active`: los eventos de sus tipos tienen una entrega hacia él, y sus entregas se envían; `paused`: los eventos que llegan no tienen entrega hacia él, y sus entregas pendientes esperan; `disabled`: los eventos que llegan no tienen entrega hacia él, y sus entregas pendientes terminaron fallidas. |
| `items[].statusChangedAt` | string (date-time) | Cuándo cambió por última vez el estado del destino; cuándo se creó, si nunca ha cambiado. |
| `items[].statusChangedBy` | string (uuid) | Quién cambió su estado por última vez: el identificador de un miembro o de un token de API, o el identificador nulo cuando lo desactivó el sistema; quien lo creó, si nunca cambió. |
| `items[].statusChangedByKind` | string | El tipo de actor que es `statusChangedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `items[].url` | string | Adónde van las entregas: una URL `http` o `https`. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/webhooks"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000166",
      "url": "http://simulator:8080/webhooks/demo-marketplace",
      "description": "Back office of the marketplace in Medellín (the simulator's test receiver)",
      "eventTypes": [
        "payment.accepted",
        "payment.rejected",
        "payment.completed"
      ],
      "status": "active",
      "disabledReason": null,
      "statusChangedAt": "2026-12-02T15:05:00Z",
      "statusChangedBy": "019ac7a0-0000-7000-8000-000000000101",
      "statusChangedByKind": "person",
      "consecutiveFailures": 0,
      "secretRotatedAt": "2026-12-02T15:05:00Z",
      "createdAt": "2026-12-02T15:05:00Z",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person"
    }
  ]
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/webhooks.json) las trae enteras.

## `POST /api/v1/webhooks`

**Crea un destino del webhook**

Crea un destino activo: a partir de entonces, cada evento de un tipo que el destino recibe tiene una entrega hacia él mientras esté activo, firmada con su secreto. Su host se comprueba otra vez antes de cada intento, en las direcciones a las que se resuelve en ese momento. Un evento puede llegarle más de una vez, y los eventos llegan sin un orden particular. Responde 201 con el destino y su secreto, que ninguna otra respuesta muestra, y su dirección en el encabezado `Location`.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `webhooks.manage`; una sesión o un token de API | opcional | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `description` | string, obligatorio | Para qué es el destino: de 1 a 200 caracteres, una vez que se quitan los espacios a su alrededor. |
| `eventTypes` | string[], obligatorio | Los tipos de evento que recibe el destino: de 1 a 64 nombrados, cada uno entre los que lista `GET /api/v1/webhooks/event-types`. Se quitan los espacios alrededor de cada uno, y un tipo nombrado dos veces se guarda una vez. |
| `url` | string (uri), obligatorio | Adónde van las entregas: una URL `http` o `https` absoluta, de como mucho 2.000 caracteres, con un host y sin información de usuario, fragmento ni espacios en blanco; se quitan los espacios a su alrededor. Su host debe resolverse, y solo a direcciones públicas, salvo que sea un receptor que nombra una pila local. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `consecutiveFailures` | integer (int32) | Cuántas de sus entregas fallaron seguidas; vuelve a 0 cuando se entrega una o se reanuda el destino. Al llegar a 3, salvo que se configure otra cosa, el sistema lo desactiva. |
| `createdAt` | string (date-time) | Cuándo se creó el destino del webhook. |
| `createdBy` | string (uuid) | Quién creó el destino: el identificador de un miembro o de un token de API. |
| `createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `description` | string | Para qué es el destino. |
| `disabledReason` | string | Quién desactivó el destino; null salvo que esté desactivado. `by_member`: un miembro o un token de API, a mano; `consecutive_failures`: el sistema, después de que fallaron 3 entregas seguidas (salvo que se configure otra cosa). |
| `eventTypes` | string[] | Los tipos de evento que recibe el destino, en el orden en que se nombraron. |
| `id` | string (uuid) | El identificador del destino del webhook. |
| `secret` | string | El secreto que firma sus entregas, 43 caracteres de Base64 seguro para URL. Solo en la respuesta que creó el destino o rotó su secreto; se omite en cualquier otra respuesta, incluidas las repeticiones de esas respuestas. |
| `secretRotatedAt` | string (date-time) | Cuándo se reemplazó su secreto por última vez; cuándo se creó el destino, si nunca se ha reemplazado. |
| `status` | string | En qué estado está el destino. `active`: los eventos de sus tipos tienen una entrega hacia él, y sus entregas se envían; `paused`: los eventos que llegan no tienen entrega hacia él, y sus entregas pendientes esperan; `disabled`: los eventos que llegan no tienen entrega hacia él, y sus entregas pendientes terminaron fallidas. |
| `statusChangedAt` | string (date-time) | Cuándo cambió por última vez el estado del destino; cuándo se creó, si nunca ha cambiado. |
| `statusChangedBy` | string (uuid) | Quién cambió su estado por última vez: el identificador de un miembro o de un token de API, o el identificador nulo cuando lo desactivó el sistema; quien lo creó, si nunca cambió. |
| `statusChangedByKind` | string | El tipo de actor que es `statusChangedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `url` | string | Adónde van las entregas: una URL `http` o `https`. |

**Errores**

Propios: [`webhook-url-invalid`](../problems.md#webhook-url-invalid) (422), [`webhook-url-not-allowed`](../problems.md#webhook-url-not-allowed) (422), [`webhook-event-type-not-offered`](../problems.md#webhook-event-type-not-offered) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave opcional.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" -H 'Idempotency-Key: example-webhook-0001' -H 'Content-Type: application/json' "$API/webhooks" \
  --data-binary @- <<'JSON'
{
  "url": "http://simulator:8080/webhooks/reference-examples",
  "description": "Payouts, for the accounting team in Medellín",
  "eventTypes": [
    "payout.requested",
    "payout.cancelled",
    "payout.batched",
    "payout.sent",
    "payout.paid",
    "payout.rejected",
    "payout.returned"
  ]
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000167",
  "url": "http://simulator:8080/webhooks/reference-examples",
  "description": "Payouts, for the accounting team in Medellín",
  "eventTypes": [
    "payout.requested",
    "payout.cancelled",
    "payout.batched"
  ],
  "status": "active",
  "disabledReason": null,
  "statusChangedAt": "2026-12-02T15:17:50Z",
  "statusChangedBy": "019ae000-0000-7000-8000-000000000003",
  "statusChangedByKind": "token",
  "consecutiveFailures": 0,
  "secretRotatedAt": "2026-12-02T15:17:50Z",
  "createdAt": "2026-12-02T15:17:50Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "secret": "EXAMPLE-not-a-real-webhook-secret-200000000"
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/webhooks.json) las trae enteras.

## `GET /api/v1/webhooks/event-types`

**Lista los tipos de evento que puede recibir un destino del webhook**

Lee los tipos de evento que ofrecen los webhooks, cada uno con la versión de su esquema y su tópico: los de los pagos, sus devoluciones, los reembolsos, las dispersiones y la conciliación. Los movimientos, las reservas y los sellos no se ofrecen.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `webhooks.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Los tipos de evento que ofrecen los webhooks. |
| `items[].topic` | string | El tópico en el que se publican sus eventos, como `ledger.payments.v1`. |
| `items[].type` | string | El nombre del tipo de evento, como `payment.completed`. |
| `items[].version` | integer (int32) | La versión de su esquema. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/webhooks/event-types"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "type": "payment.accepted",
      "version": 1,
      "topic": "ledger.payments.v1"
    },
    {
      "type": "payment.rejected",
      "version": 1,
      "topic": "ledger.payments.v1"
    },
    {
      "type": "payment.completed",
      "version": 1,
      "topic": "ledger.payments.v1"
    }
  ]
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/webhooks.json) las trae enteras.

## `GET /api/v1/webhooks/{webhookId}`

**Obtiene un destino del webhook**

Lee un destino del webhook de la organización, sin su secreto.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `webhooks.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `webhookId` | ruta | string (uuid), obligatorio | El identificador del destino del webhook. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `consecutiveFailures` | integer (int32) | Cuántas de sus entregas fallaron seguidas; vuelve a 0 cuando se entrega una o se reanuda el destino. Al llegar a 3, salvo que se configure otra cosa, el sistema lo desactiva. |
| `createdAt` | string (date-time) | Cuándo se creó el destino del webhook. |
| `createdBy` | string (uuid) | Quién creó el destino: el identificador de un miembro o de un token de API. |
| `createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `description` | string | Para qué es el destino. |
| `disabledReason` | string | Quién desactivó el destino; null salvo que esté desactivado. `by_member`: un miembro o un token de API, a mano; `consecutive_failures`: el sistema, después de que fallaron 3 entregas seguidas (salvo que se configure otra cosa). |
| `eventTypes` | string[] | Los tipos de evento que recibe el destino, en el orden en que se nombraron. |
| `id` | string (uuid) | El identificador del destino del webhook. |
| `secret` | string | El secreto que firma sus entregas, 43 caracteres de Base64 seguro para URL. Solo en la respuesta que creó el destino o rotó su secreto; se omite en cualquier otra respuesta, incluidas las repeticiones de esas respuestas. |
| `secretRotatedAt` | string (date-time) | Cuándo se reemplazó su secreto por última vez; cuándo se creó el destino, si nunca se ha reemplazado. |
| `status` | string | En qué estado está el destino. `active`: los eventos de sus tipos tienen una entrega hacia él, y sus entregas se envían; `paused`: los eventos que llegan no tienen entrega hacia él, y sus entregas pendientes esperan; `disabled`: los eventos que llegan no tienen entrega hacia él, y sus entregas pendientes terminaron fallidas. |
| `statusChangedAt` | string (date-time) | Cuándo cambió por última vez el estado del destino; cuándo se creó, si nunca ha cambiado. |
| `statusChangedBy` | string (uuid) | Quién cambió su estado por última vez: el identificador de un miembro o de un token de API, o el identificador nulo cuando lo desactivó el sistema; quien lo creó, si nunca cambió. |
| `statusChangedByKind` | string | El tipo de actor que es `statusChangedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `url` | string | Adónde van las entregas: una URL `http` o `https`. |

**Errores**

Propios: [`webhook-not-found`](../problems.md#webhook-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/webhooks/019ae000-0000-7000-8000-000000000167"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000167",
  "url": "http://simulator:8080/webhooks/reference-examples",
  "description": "Payouts, for the accounting team in Medellín",
  "eventTypes": [
    "payout.requested",
    "payout.cancelled",
    "payout.batched"
  ],
  "status": "active",
  "disabledReason": null,
  "statusChangedAt": "2026-12-02T15:17:50Z",
  "statusChangedBy": "019ae000-0000-7000-8000-000000000003",
  "statusChangedByKind": "token",
  "consecutiveFailures": 0,
  "secretRotatedAt": "2026-12-02T15:17:50Z",
  "createdAt": "2026-12-02T15:17:50Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token"
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/webhooks.json) las trae enteras.

## `GET /api/v1/webhooks/{webhookId}/deliveries`

**Lista las entregas de un destino del webhook**

Lee las entregas del destino, primero la más reciente, cada una con el identificador y el tipo de su evento, su conteo de intentos y en qué estado está. Una entrega es un evento para este destino, que se crea una sola vez sin importar cuántas veces llegue el evento.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `webhooks.view`; una sesión o un token de API | no se lee | por cursor |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `webhookId` | ruta | string (uuid), obligatorio | El identificador del destino del webhook. |
| `status` | consulta | string | Solo las entregas en este estado. `pending`: a la espera de su próximo intento; `delivered`: un intento recibió una respuesta con un estado 2xx; `failed`: se le acabaron los intentos, falló un intento pedido a mano, o su destino se desactivó mientras esperaba. |
| `cursor` | consulta | string | El `nextCursor` de la página anterior; se omite para la primera página. |
| `limit` | consulta | integer (int32) | El tamaño de la página, de 1 a 200; 50 si se omite. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Las entregas de la página, primero la más reciente. |
| `items[].attemptCount` | integer (int32) | Cuántos intentos tuvo, incluidos los pedidos a mano. |
| `items[].createdAt` | string (date-time) | Cuándo se creó la entrega. |
| `items[].deliveredAt` | string (date-time) | Cuándo la entregó un intento por última vez; null si ninguno lo ha hecho. Se mantiene cuando falla un intento posterior. |
| `items[].eventId` | string (uuid) | El identificador del evento que lleva, enviado como `Ledger-Event-Id`: el `id` del sobre. |
| `items[].eventOccurredAt` | string (date-time) | Cuándo ocurrió el evento: el `occurredAt` del sobre. |
| `items[].eventType` | string | El tipo del evento, enviado como `Ledger-Event-Type`, como `payment.completed`. |
| `items[].failedAt` | string (date-time) | Cuándo terminó fallida por última vez; null si nunca ha terminado así. Se mantiene cuando un intento posterior la entrega. |
| `items[].id` | string (uuid) | El identificador de la entrega. |
| `items[].lastAttemptAt` | string (date-time) | Cuándo terminó su último intento; null antes del primero. |
| `items[].nextAttemptAt` | string (date-time) | Cuándo puede tomarla la próxima vez el trabajo de envío; null salvo que esté pendiente. |
| `items[].resendRequestedAt` | string (date-time) | Cuándo se pidió un intento a mano, hasta que se hace ese intento; null en otro caso. |
| `items[].status` | string | En qué estado está la entrega. `pending`: a la espera de su próximo intento; `delivered`: un intento recibió una respuesta con un estado 2xx; `failed`: se le acabaron los intentos, falló un intento pedido a mano, o su destino se desactivó mientras esperaba. |
| `nextCursor` | string | El cursor de la página siguiente, que se envía de vuelta como `cursor`; null en la última página. |

**Errores**

Propios: [`webhook-not-found`](../problems.md#webhook-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/webhooks/019ae000-0000-7000-8000-000000000166/deliveries?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000168",
      "eventId": "019ae000-0000-7000-8000-000000000169",
      "eventType": "reconciliation_adjustment.rejected",
      "eventOccurredAt": "2026-12-02T15:17:30Z",
      "status": "delivered",
      "attemptCount": 1,
      "nextAttemptAt": null,
      "lastAttemptAt": "2026-12-02T15:17:30Z",
      "deliveredAt": "2026-12-02T15:17:30Z",
      "failedAt": null,
      "resendRequestedAt": null,
      "createdAt": "2026-12-02T15:17:30Z"
    },
    {
      "id": "019ae000-0000-7000-8000-000000000170",
      "eventId": "019ae000-0000-7000-8000-000000000171",
      "eventType": "reconciliation_adjustment.proposed",
      "eventOccurredAt": "2026-12-02T15:17:25Z",
      "status": "delivered",
      "attemptCount": 1,
      "nextAttemptAt": null,
      "lastAttemptAt": "2026-12-02T15:17:25Z",
      "deliveredAt": "2026-12-02T15:17:25Z",
      "failedAt": null,
      "resendRequestedAt": null,
      "createdAt": "2026-12-02T15:17:25Z"
    }
  ],
  "nextCursor": "EXAMPLE-cursor-10"
}
```

## `GET /api/v1/webhooks/{webhookId}/deliveries/{deliveryId}`

**Obtiene una entrega con sus intentos y su evento**

Lee una entrega del destino con cada intento que tuvo, primero el más antiguo, y el evento que lleva.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `webhooks.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `webhookId` | ruta | string (uuid), obligatorio | El identificador del destino del webhook. |
| `deliveryId` | ruta | string (uuid), obligatorio | El identificador de la entrega. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `attempts` | object[] | Cada intento que tuvo la entrega, primero el más antiguo. |
| `attempts[].durationMs` | integer (int32) | Cuánto tardó el intento, en milisegundos; null cuando es `unreachable`. |
| `attempts[].error` | string | Lo que salió mal, en inglés, para `http_error`: el estado que respondió el destino; null en otro caso. |
| `attempts[].manual` | boolean | Si el intento se pidió a mano, con un reenvío. |
| `attempts[].number` | integer (int32) | El número del intento en su entrega, desde 1. |
| `attempts[].outcome` | string | Cómo terminó el intento. `delivered`: el destino respondió con un estado 2xx; `http_error`: respondió con otro estado; `unreachable`: no llegó ninguna respuesta, sea cual sea el motivo, y el intento no dice nada más. |
| `attempts[].startedAt` | string (date-time) | Cuándo empezó el intento. |
| `attempts[].statusCode` | integer (int32) | El estado HTTP que respondió el destino; null cuando es `unreachable`. |
| `delivery` | object | La entrega. |
| `delivery.attemptCount` | integer (int32) | Cuántos intentos tuvo, incluidos los pedidos a mano. |
| `delivery.createdAt` | string (date-time) | Cuándo se creó la entrega. |
| `delivery.deliveredAt` | string (date-time) | Cuándo la entregó un intento por última vez; null si ninguno lo ha hecho. Se mantiene cuando falla un intento posterior. |
| `delivery.eventId` | string (uuid) | El identificador del evento que lleva, enviado como `Ledger-Event-Id`: el `id` del sobre. |
| `delivery.eventOccurredAt` | string (date-time) | Cuándo ocurrió el evento: el `occurredAt` del sobre. |
| `delivery.eventType` | string | El tipo del evento, enviado como `Ledger-Event-Type`, como `payment.completed`. |
| `delivery.failedAt` | string (date-time) | Cuándo terminó fallida por última vez; null si nunca ha terminado así. Se mantiene cuando un intento posterior la entrega. |
| `delivery.id` | string (uuid) | El identificador de la entrega. |
| `delivery.lastAttemptAt` | string (date-time) | Cuándo terminó su último intento; null antes del primero. |
| `delivery.nextAttemptAt` | string (date-time) | Cuándo puede tomarla la próxima vez el trabajo de envío; null salvo que esté pendiente. |
| `delivery.resendRequestedAt` | string (date-time) | Cuándo se pidió un intento a mano, hasta que se hace ese intento; null en otro caso. |
| `delivery.status` | string | En qué estado está la entrega. `pending`: a la espera de su próximo intento; `delivered`: un intento recibió una respuesta con un estado 2xx; `failed`: se le acabaron los intentos, falló un intento pedido a mano, o su destino se desactivó mientras esperaba. |
| `event` | any | El evento que lleva la entrega, su sobre como JSON: el contenido del cuerpo que envía cada intento, no sus bytes exactos, que son los que cubre la firma. |

**Errores**

Propios: [`webhook-not-found`](../problems.md#webhook-not-found) (404), [`webhook-delivery-not-found`](../problems.md#webhook-delivery-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/webhooks/019ae000-0000-7000-8000-000000000166/deliveries/019ae000-0000-7000-8000-000000000168"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "delivery": {
    "id": "019ae000-0000-7000-8000-000000000168",
    "eventId": "019ae000-0000-7000-8000-000000000169",
    "eventType": "reconciliation_adjustment.rejected",
    "eventOccurredAt": "2026-12-02T15:17:30Z",
    "status": "delivered",
    "attemptCount": 1,
    "nextAttemptAt": null,
    "lastAttemptAt": "2026-12-02T15:17:30Z",
    "deliveredAt": "2026-12-02T15:17:30Z",
    "failedAt": null,
    "resendRequestedAt": null,
    "createdAt": "2026-12-02T15:17:30Z"
  },
  "attempts": [
    {
      "number": 1,
      "startedAt": "2026-12-02T15:17:30Z",
      "durationMs": 10,
      "statusCode": 200,
      "outcome": "delivered",
      "error": null,
      "manual": false
    }
  ],
  "event": {
    "id": "019ae000-0000-7000-8000-000000000169",
    "type": "reconciliation_adjustment.rejected",
    "schemaVersion": 1,
    "occurredAt": "2026-12-02T15:17:30Z",
    "organizationId": "019ae000-0000-7000-8000-000000000029",
    "key": "019ae000-0000-7000-8000-000000000006",
    "traceparent": "00-0008dddddddddddddddddddddddddddd-0001cccccccccccc-00",
    "data": {
      "adjustmentId": "019ae000-0000-7000-8000-000000000106",
      "differenceId": "019ae000-0000-7000-8000-000000000107",
      "proposedBy": "019ac7a0-0000-7000-8000-000000000103",
      "rejectedBy": "019ac7a0-0000-7000-8000-000000000101"
    }
  }
}
```

## `POST /api/v1/webhooks/{webhookId}/deliveries/{deliveryId}/resend`

**Reenvía una entrega a mano**

Vuelve a dejar pendiente la entrega, sea cual sea el estado al que llegó, para un intento a mano en cuanto la tome el trabajo de envío. Si ese intento falla, la entrega termina fallida, sin reintentos, y cuenta como una falla seguida más del destino. Cuando en ese momento hay un intento en curso, el que se pidió va después de él. Solo se reenvían las entregas de un destino activo. Responde 202 con la entrega tal como está, sus intentos y su evento.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `webhooks.manage`; una sesión o un token de API | opcional | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `webhookId` | ruta | string (uuid), obligatorio | El identificador del destino del webhook. |
| `deliveryId` | ruta | string (uuid), obligatorio | El identificador de la entrega. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. |

**Respuesta** (`202`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `attempts` | object[] | Cada intento que tuvo la entrega, primero el más antiguo. |
| `attempts[].durationMs` | integer (int32) | Cuánto tardó el intento, en milisegundos; null cuando es `unreachable`. |
| `attempts[].error` | string | Lo que salió mal, en inglés, para `http_error`: el estado que respondió el destino; null en otro caso. |
| `attempts[].manual` | boolean | Si el intento se pidió a mano, con un reenvío. |
| `attempts[].number` | integer (int32) | El número del intento en su entrega, desde 1. |
| `attempts[].outcome` | string | Cómo terminó el intento. `delivered`: el destino respondió con un estado 2xx; `http_error`: respondió con otro estado; `unreachable`: no llegó ninguna respuesta, sea cual sea el motivo, y el intento no dice nada más. |
| `attempts[].startedAt` | string (date-time) | Cuándo empezó el intento. |
| `attempts[].statusCode` | integer (int32) | El estado HTTP que respondió el destino; null cuando es `unreachable`. |
| `delivery` | object | La entrega. |
| `delivery.attemptCount` | integer (int32) | Cuántos intentos tuvo, incluidos los pedidos a mano. |
| `delivery.createdAt` | string (date-time) | Cuándo se creó la entrega. |
| `delivery.deliveredAt` | string (date-time) | Cuándo la entregó un intento por última vez; null si ninguno lo ha hecho. Se mantiene cuando falla un intento posterior. |
| `delivery.eventId` | string (uuid) | El identificador del evento que lleva, enviado como `Ledger-Event-Id`: el `id` del sobre. |
| `delivery.eventOccurredAt` | string (date-time) | Cuándo ocurrió el evento: el `occurredAt` del sobre. |
| `delivery.eventType` | string | El tipo del evento, enviado como `Ledger-Event-Type`, como `payment.completed`. |
| `delivery.failedAt` | string (date-time) | Cuándo terminó fallida por última vez; null si nunca ha terminado así. Se mantiene cuando un intento posterior la entrega. |
| `delivery.id` | string (uuid) | El identificador de la entrega. |
| `delivery.lastAttemptAt` | string (date-time) | Cuándo terminó su último intento; null antes del primero. |
| `delivery.nextAttemptAt` | string (date-time) | Cuándo puede tomarla la próxima vez el trabajo de envío; null salvo que esté pendiente. |
| `delivery.resendRequestedAt` | string (date-time) | Cuándo se pidió un intento a mano, hasta que se hace ese intento; null en otro caso. |
| `delivery.status` | string | En qué estado está la entrega. `pending`: a la espera de su próximo intento; `delivered`: un intento recibió una respuesta con un estado 2xx; `failed`: se le acabaron los intentos, falló un intento pedido a mano, o su destino se desactivó mientras esperaba. |
| `event` | any | El evento que lleva la entrega, su sobre como JSON: el contenido del cuerpo que envía cada intento, no sus bytes exactos, que son los que cubre la firma. |

**Errores**

Propios: [`webhook-not-found`](../problems.md#webhook-not-found) (404), [`webhook-delivery-not-found`](../problems.md#webhook-delivery-not-found) (404), [`webhook-not-active`](../problems.md#webhook-not-active) (409); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Escritura, Permiso, Organización, Clave opcional.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/webhooks/019ae000-0000-7000-8000-000000000166/deliveries/019ae000-0000-7000-8000-000000000168/resend"
```

```http
HTTP/1.1 202
Content-Type: application/json

{
  "delivery": {
    "id": "019ae000-0000-7000-8000-000000000168",
    "eventId": "019ae000-0000-7000-8000-000000000169",
    "eventType": "reconciliation_adjustment.rejected",
    "eventOccurredAt": "2026-12-02T15:17:30Z",
    "status": "pending",
    "attemptCount": 1,
    "nextAttemptAt": "2026-12-02T15:18:30Z",
    "lastAttemptAt": "2026-12-02T15:17:30Z",
    "deliveredAt": "2026-12-02T15:17:30Z",
    "failedAt": null,
    "resendRequestedAt": "2026-12-02T15:18:30Z",
    "createdAt": "2026-12-02T15:17:30Z"
  },
  "attempts": [
    {
      "number": 1,
      "startedAt": "2026-12-02T15:17:30Z",
      "durationMs": 10,
      "statusCode": 200,
      "outcome": "delivered",
      "error": null,
      "manual": false
    }
  ],
  "event": {
    "id": "019ae000-0000-7000-8000-000000000169",
    "type": "reconciliation_adjustment.rejected",
    "schemaVersion": 1,
    "occurredAt": "2026-12-02T15:17:30Z",
    "organizationId": "019ae000-0000-7000-8000-000000000029",
    "key": "019ae000-0000-7000-8000-000000000006",
    "traceparent": "00-0008dddddddddddddddddddddddddddd-0001cccccccccccc-00",
    "data": {
      "adjustmentId": "019ae000-0000-7000-8000-000000000106",
      "differenceId": "019ae000-0000-7000-8000-000000000107",
      "proposedBy": "019ac7a0-0000-7000-8000-000000000103",
      "rejectedBy": "019ac7a0-0000-7000-8000-000000000101"
    }
  }
}
```

## `POST /api/v1/webhooks/{webhookId}/disable`

**Desactiva un destino del webhook**

Desactiva un destino a mano: los eventos que llegan mientras está desactivado no tienen entrega hacia él, y cada entrega pendiente termina fallida. Desactivar un destino desactivado lo responde tal como está.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `webhooks.manage`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `webhookId` | ruta | string (uuid), obligatorio | El identificador del destino del webhook. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `consecutiveFailures` | integer (int32) | Cuántas de sus entregas fallaron seguidas; vuelve a 0 cuando se entrega una o se reanuda el destino. Al llegar a 3, salvo que se configure otra cosa, el sistema lo desactiva. |
| `createdAt` | string (date-time) | Cuándo se creó el destino del webhook. |
| `createdBy` | string (uuid) | Quién creó el destino: el identificador de un miembro o de un token de API. |
| `createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `description` | string | Para qué es el destino. |
| `disabledReason` | string | Quién desactivó el destino; null salvo que esté desactivado. `by_member`: un miembro o un token de API, a mano; `consecutive_failures`: el sistema, después de que fallaron 3 entregas seguidas (salvo que se configure otra cosa). |
| `eventTypes` | string[] | Los tipos de evento que recibe el destino, en el orden en que se nombraron. |
| `id` | string (uuid) | El identificador del destino del webhook. |
| `secret` | string | El secreto que firma sus entregas, 43 caracteres de Base64 seguro para URL. Solo en la respuesta que creó el destino o rotó su secreto; se omite en cualquier otra respuesta, incluidas las repeticiones de esas respuestas. |
| `secretRotatedAt` | string (date-time) | Cuándo se reemplazó su secreto por última vez; cuándo se creó el destino, si nunca se ha reemplazado. |
| `status` | string | En qué estado está el destino. `active`: los eventos de sus tipos tienen una entrega hacia él, y sus entregas se envían; `paused`: los eventos que llegan no tienen entrega hacia él, y sus entregas pendientes esperan; `disabled`: los eventos que llegan no tienen entrega hacia él, y sus entregas pendientes terminaron fallidas. |
| `statusChangedAt` | string (date-time) | Cuándo cambió por última vez el estado del destino; cuándo se creó, si nunca ha cambiado. |
| `statusChangedBy` | string (uuid) | Quién cambió su estado por última vez: el identificador de un miembro o de un token de API, o el identificador nulo cuando lo desactivó el sistema; quien lo creó, si nunca cambió. |
| `statusChangedByKind` | string | El tipo de actor que es `statusChangedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `url` | string | Adónde van las entregas: una URL `http` o `https`. |

**Errores**

Propios: [`webhook-not-found`](../problems.md#webhook-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/webhooks/019ae000-0000-7000-8000-000000000167/disable"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000167",
  "url": "http://simulator:8080/webhooks/reference-examples",
  "description": "Payouts, for the accounting team in Medellín",
  "eventTypes": [
    "payout.requested",
    "payout.cancelled",
    "payout.batched"
  ],
  "status": "disabled",
  "disabledReason": "by_member",
  "statusChangedAt": "2026-12-02T15:18:15Z",
  "statusChangedBy": "019ae000-0000-7000-8000-000000000003",
  "statusChangedByKind": "token",
  "consecutiveFailures": 0,
  "secretRotatedAt": "2026-12-02T15:18:10Z",
  "createdAt": "2026-12-02T15:17:50Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token"
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/webhooks.json) las trae enteras.

## `POST /api/v1/webhooks/{webhookId}/pause`

**Pausa un destino del webhook**

Pausa un destino activo: los eventos que llegan mientras está en pausa no tienen entrega hacia él, y sus entregas pendientes esperan, sin enviarse, hasta que se reanude. Pausar un destino en pausa lo responde tal como está; uno desactivado no se pausa.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `webhooks.manage`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `webhookId` | ruta | string (uuid), obligatorio | El identificador del destino del webhook. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `consecutiveFailures` | integer (int32) | Cuántas de sus entregas fallaron seguidas; vuelve a 0 cuando se entrega una o se reanuda el destino. Al llegar a 3, salvo que se configure otra cosa, el sistema lo desactiva. |
| `createdAt` | string (date-time) | Cuándo se creó el destino del webhook. |
| `createdBy` | string (uuid) | Quién creó el destino: el identificador de un miembro o de un token de API. |
| `createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `description` | string | Para qué es el destino. |
| `disabledReason` | string | Quién desactivó el destino; null salvo que esté desactivado. `by_member`: un miembro o un token de API, a mano; `consecutive_failures`: el sistema, después de que fallaron 3 entregas seguidas (salvo que se configure otra cosa). |
| `eventTypes` | string[] | Los tipos de evento que recibe el destino, en el orden en que se nombraron. |
| `id` | string (uuid) | El identificador del destino del webhook. |
| `secret` | string | El secreto que firma sus entregas, 43 caracteres de Base64 seguro para URL. Solo en la respuesta que creó el destino o rotó su secreto; se omite en cualquier otra respuesta, incluidas las repeticiones de esas respuestas. |
| `secretRotatedAt` | string (date-time) | Cuándo se reemplazó su secreto por última vez; cuándo se creó el destino, si nunca se ha reemplazado. |
| `status` | string | En qué estado está el destino. `active`: los eventos de sus tipos tienen una entrega hacia él, y sus entregas se envían; `paused`: los eventos que llegan no tienen entrega hacia él, y sus entregas pendientes esperan; `disabled`: los eventos que llegan no tienen entrega hacia él, y sus entregas pendientes terminaron fallidas. |
| `statusChangedAt` | string (date-time) | Cuándo cambió por última vez el estado del destino; cuándo se creó, si nunca ha cambiado. |
| `statusChangedBy` | string (uuid) | Quién cambió su estado por última vez: el identificador de un miembro o de un token de API, o el identificador nulo cuando lo desactivó el sistema; quien lo creó, si nunca cambió. |
| `statusChangedByKind` | string | El tipo de actor que es `statusChangedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `url` | string | Adónde van las entregas: una URL `http` o `https`. |

**Errores**

Propios: [`webhook-not-found`](../problems.md#webhook-not-found) (404), [`webhook-not-active`](../problems.md#webhook-not-active) (409); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/webhooks/019ae000-0000-7000-8000-000000000167/pause"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000167",
  "url": "http://simulator:8080/webhooks/reference-examples",
  "description": "Payouts, for the accounting team in Medellín",
  "eventTypes": [
    "payout.requested",
    "payout.cancelled",
    "payout.batched"
  ],
  "status": "paused",
  "disabledReason": null,
  "statusChangedAt": "2026-12-02T15:18:00Z",
  "statusChangedBy": "019ae000-0000-7000-8000-000000000003",
  "statusChangedByKind": "token",
  "consecutiveFailures": 0,
  "secretRotatedAt": "2026-12-02T15:17:50Z",
  "createdAt": "2026-12-02T15:17:50Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token"
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/webhooks.json) las trae enteras.

## `POST /api/v1/webhooks/{webhookId}/resume`

**Reanuda un destino del webhook**

Vuelve a dejar activo un destino en pausa o desactivado, con su conteo de entregas fallidas seguidas otra vez en cero: sus entregas pendientes salen cuando les toca, y los eventos que llegaron mientras tanto no tienen entrega. Las entregas que terminaron fallidas cuando se desactivó vuelven a salir solo si se reenvían a mano. Reanudar un destino activo lo responde tal como está.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `webhooks.manage`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `webhookId` | ruta | string (uuid), obligatorio | El identificador del destino del webhook. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `consecutiveFailures` | integer (int32) | Cuántas de sus entregas fallaron seguidas; vuelve a 0 cuando se entrega una o se reanuda el destino. Al llegar a 3, salvo que se configure otra cosa, el sistema lo desactiva. |
| `createdAt` | string (date-time) | Cuándo se creó el destino del webhook. |
| `createdBy` | string (uuid) | Quién creó el destino: el identificador de un miembro o de un token de API. |
| `createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `description` | string | Para qué es el destino. |
| `disabledReason` | string | Quién desactivó el destino; null salvo que esté desactivado. `by_member`: un miembro o un token de API, a mano; `consecutive_failures`: el sistema, después de que fallaron 3 entregas seguidas (salvo que se configure otra cosa). |
| `eventTypes` | string[] | Los tipos de evento que recibe el destino, en el orden en que se nombraron. |
| `id` | string (uuid) | El identificador del destino del webhook. |
| `secret` | string | El secreto que firma sus entregas, 43 caracteres de Base64 seguro para URL. Solo en la respuesta que creó el destino o rotó su secreto; se omite en cualquier otra respuesta, incluidas las repeticiones de esas respuestas. |
| `secretRotatedAt` | string (date-time) | Cuándo se reemplazó su secreto por última vez; cuándo se creó el destino, si nunca se ha reemplazado. |
| `status` | string | En qué estado está el destino. `active`: los eventos de sus tipos tienen una entrega hacia él, y sus entregas se envían; `paused`: los eventos que llegan no tienen entrega hacia él, y sus entregas pendientes esperan; `disabled`: los eventos que llegan no tienen entrega hacia él, y sus entregas pendientes terminaron fallidas. |
| `statusChangedAt` | string (date-time) | Cuándo cambió por última vez el estado del destino; cuándo se creó, si nunca ha cambiado. |
| `statusChangedBy` | string (uuid) | Quién cambió su estado por última vez: el identificador de un miembro o de un token de API, o el identificador nulo cuando lo desactivó el sistema; quien lo creó, si nunca cambió. |
| `statusChangedByKind` | string | El tipo de actor que es `statusChangedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `url` | string | Adónde van las entregas: una URL `http` o `https`. |

**Errores**

Propios: [`webhook-not-found`](../problems.md#webhook-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/webhooks/019ae000-0000-7000-8000-000000000167/resume"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000167",
  "url": "http://simulator:8080/webhooks/reference-examples",
  "description": "Payouts, for the accounting team in Medellín",
  "eventTypes": [
    "payout.requested",
    "payout.cancelled",
    "payout.batched"
  ],
  "status": "active",
  "disabledReason": null,
  "statusChangedAt": "2026-12-02T15:18:05Z",
  "statusChangedBy": "019ae000-0000-7000-8000-000000000003",
  "statusChangedByKind": "token",
  "consecutiveFailures": 0,
  "secretRotatedAt": "2026-12-02T15:17:50Z",
  "createdAt": "2026-12-02T15:17:50Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token"
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/webhooks.json) las trae enteras.

## `POST /api/v1/webhooks/{webhookId}/secret`

**Rota el secreto de un destino del webhook**

Reemplaza de inmediato el secreto del destino por uno nuevo: cada intento que el trabajo de envío toma desde entonces se firma con él, mientras que uno que tomó antes todavía puede salir firmado con el anterior. Responde con el destino y su secreto nuevo, que ninguna otra respuesta muestra.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `webhooks.manage`; una sesión o un token de API | opcional | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `webhookId` | ruta | string (uuid), obligatorio | El identificador del destino del webhook. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `consecutiveFailures` | integer (int32) | Cuántas de sus entregas fallaron seguidas; vuelve a 0 cuando se entrega una o se reanuda el destino. Al llegar a 3, salvo que se configure otra cosa, el sistema lo desactiva. |
| `createdAt` | string (date-time) | Cuándo se creó el destino del webhook. |
| `createdBy` | string (uuid) | Quién creó el destino: el identificador de un miembro o de un token de API. |
| `createdByKind` | string | El tipo de actor que es `createdBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `description` | string | Para qué es el destino. |
| `disabledReason` | string | Quién desactivó el destino; null salvo que esté desactivado. `by_member`: un miembro o un token de API, a mano; `consecutive_failures`: el sistema, después de que fallaron 3 entregas seguidas (salvo que se configure otra cosa). |
| `eventTypes` | string[] | Los tipos de evento que recibe el destino, en el orden en que se nombraron. |
| `id` | string (uuid) | El identificador del destino del webhook. |
| `secret` | string | El secreto que firma sus entregas, 43 caracteres de Base64 seguro para URL. Solo en la respuesta que creó el destino o rotó su secreto; se omite en cualquier otra respuesta, incluidas las repeticiones de esas respuestas. |
| `secretRotatedAt` | string (date-time) | Cuándo se reemplazó su secreto por última vez; cuándo se creó el destino, si nunca se ha reemplazado. |
| `status` | string | En qué estado está el destino. `active`: los eventos de sus tipos tienen una entrega hacia él, y sus entregas se envían; `paused`: los eventos que llegan no tienen entrega hacia él, y sus entregas pendientes esperan; `disabled`: los eventos que llegan no tienen entrega hacia él, y sus entregas pendientes terminaron fallidas. |
| `statusChangedAt` | string (date-time) | Cuándo cambió por última vez el estado del destino; cuándo se creó, si nunca ha cambiado. |
| `statusChangedBy` | string (uuid) | Quién cambió su estado por última vez: el identificador de un miembro o de un token de API, o el identificador nulo cuando lo desactivó el sistema; quien lo creó, si nunca cambió. |
| `statusChangedByKind` | string | El tipo de actor que es `statusChangedBy`. `person`: un miembro con sesión iniciada en el panel; `token`: un token de API de la organización; `system`: el propio libro mayor. |
| `url` | string | Adónde van las entregas: una URL `http` o `https`. |

**Errores**

Propios: [`webhook-not-found`](../problems.md#webhook-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Escritura, Permiso, Organización, Clave opcional.

**Ejemplo**

```sh
curl -s -X POST -H "Authorization: Bearer $TOKEN" "$API/webhooks/019ae000-0000-7000-8000-000000000167/secret"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000167",
  "url": "http://simulator:8080/webhooks/reference-examples",
  "description": "Payouts, for the accounting team in Medellín",
  "eventTypes": [
    "payout.requested",
    "payout.cancelled",
    "payout.batched"
  ],
  "status": "active",
  "disabledReason": null,
  "statusChangedAt": "2026-12-02T15:18:05Z",
  "statusChangedBy": "019ae000-0000-7000-8000-000000000003",
  "statusChangedByKind": "token",
  "consecutiveFailures": 0,
  "secretRotatedAt": "2026-12-02T15:18:10Z",
  "createdAt": "2026-12-02T15:17:50Z",
  "createdBy": "019ae000-0000-7000-8000-000000000003",
  "createdByKind": "token",
  "secret": "EXAMPLE-not-a-real-webhook-secret-300000000"
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/webhooks.json) las trae enteras.
