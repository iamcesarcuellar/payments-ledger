# Tokens de API

[English](../../../api/reference/api-tokens.md) <!-- source: sha256 d663fd96517747b3 -->

Los tokens de API de la organización: creados en persona, mostrados una sola vez, revocados.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/organization/tokens`](#get-apiv1organizationtokens) | Lista los tokens de API de la organización |
| [`POST /api/v1/organization/tokens`](#post-apiv1organizationtokens) | Crea un token de API y muestra su secreto una sola vez |
| [`GET /api/v1/organization/tokens/scopes`](#get-apiv1organizationtokensscopes) | Lista los alcances que puede tener un token y los permisos que solo tiene una persona |
| [`GET /api/v1/organization/tokens/{tokenId}`](#get-apiv1organizationtokenstokenid) | Obtiene un token de API, sin su secreto |
| [`POST /api/v1/organization/tokens/{tokenId}/revoke`](#post-apiv1organizationtokenstokenidrevoke) | Revoca un token de API de forma definitiva |

## `GET /api/v1/organization/tokens`

**Lista los tokens de API de la organización**

Responde con todos los tokens de API de la organización, primero los más recientes, incluidos los revocados y los vencidos, cada uno con sus alcances, su estado y su último uso. La respuesta nunca lleva un secreto.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `tokens.view`; solo una sesión | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Los elementos, en el orden que da la descripción de la operación. |
| `items[].createdAt` | string (date-time) | Cuándo se creó el token de API. |
| `items[].createdBy` | string (uuid) | El identificador de usuario de la persona que creó el token. |
| `items[].createdByKind` | string | El tipo de actor que es `createdBy`. `person`: una persona con sesión iniciada; `token`: un token de API de la organización; `system`: el propio sistema, para lo que no hace ninguna persona ni ningún token. Solo una persona crea un token, así que siempre es `person`. |
| `items[].expiresAt` | string (date-time) | Cuándo vence el token; null cuando nunca vence. |
| `items[].id` | string (uuid) | El identificador del token de API. |
| `items[].lastUsedAt` | string (date-time) | Cuándo se autenticó por última vez una solicitud con el token, dato que se escribe como mucho una vez por minuto con los valores predeterminados del servidor; null hasta su primer uso. |
| `items[].name` | string | El nombre del token, único entre los tokens de la organización que no están revocados. |
| `items[].prefix` | string | Los primeros 12 caracteres del secreto, `plt_` y 8 más, que distinguen los tokens entre sí sin el secreto. |
| `items[].revokedAt` | string (date-time) | Cuándo se revocó el token; null mientras no lo está. |
| `items[].revokedBy` | string (uuid) | El identificador de usuario de la persona que revocó el token, o que quitó a su creador de la organización; null mientras no está revocado. |
| `items[].revokedByKind` | string | El tipo de actor que es `revokedBy`; null mientras el token no está revocado. `person`: una persona con sesión iniciada; `token`: un token de API de la organización; `system`: el propio sistema, para lo que no hace ninguna persona ni ningún token. Solo una persona revoca un token, así que es `person` cuando tiene valor. |
| `items[].scopes` | string[] | Los permisos que puede usar el token, como códigos; lo que hace también lo limita el rol que su creador tiene ahora. Los códigos vienen en el orden en que se listan aquí. `organization.view`: ver la organización; `organization.rename`: cambiar su nombre; `members.view`: ver los miembros y sus roles; `accounts.view`: ver el plan de cuentas y las monedas; `accounts.manage`: crear, cambiar de nombre, cerrar y reabrir las cuentas propias de la organización; `wallets.view`: ver las billeteras y sus titulares; `wallets.manage`: crear, cerrar y reabrir billeteras; `personal.data.view`: ver completo el documento de identidad de un comercio en el resumen de retenciones; `entries.view`: ver los asientos contables y los saldos; `entries.record`: registrar asientos contables manuales y reversar asientos; `holds.view`: ver las reservas; `holds.manage`: crear, capturar y liberar reservas; `payments.view`: ver los pagos entrantes, sus asientos y sus devoluciones; `payments.return`: devolver un pago entrante a su pagador; `payments.refund`: reembolsar una parte o todo un pago entrante a su pagador; `payouts.view`: ver las dispersiones, sus lotes y archivos, y las cuentas bancarias a las que van las dispersiones de las billeteras; `payouts.request`: solicitar y cancelar dispersiones, y agregar y desactivar esas cuentas bancarias; `payout.batches.close`: cerrar el lote de dispersiones antes de su corte programado y descargar los archivos de los lotes; `keys.view`: ver las llaves de las billeteras; `keys.manage`: registrar y cancelar llaves y generar sus códigos QR; `pricing.view`: ver la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención, las excepciones de los comercios y sus resúmenes de retenciones; `pricing.manage`: cambiar la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención y las excepciones de los comercios; `webhooks.view`: ver los destinos del webhook, nunca sus secretos, y sus entregas con cada intento; `webhooks.manage`: crear, pausar, reanudar y desactivar destinos del webhook, rotar sus secretos y reenviar entregas; `events.view`: ver la salud del sistema; `reconciliation.view`: ver la conciliación con el riel de pagos inmediatos simulado; `reconciliation.resolve`: proponer el asiento de ajuste de una diferencia, retirar la propuesta propia y leer ahora el buzón del riel; `reports.view`: ver y descargar los reportes: los extractos, el balance de prueba y las liquidaciones de los comercios; `seals.view`: ver los sellos del libro mayor; `seals.manage`: sellar ahora los asientos que esperan y verificar la cadena de sellos; `invariants.view`: ver los resultados de las invariantes y sus fallas; `invariants.evaluate`: evaluar ahora las invariantes; `dashboard.view`: ver el tablero. |
| `items[].secret` | string | El secreto que una solicitud envía como `Authorization: Bearer <secret>`: `plt_` y 43 caracteres de Base64 seguro para URL. Solo está en la respuesta que crea el token; cualquier otra respuesta lo omite, incluso una repetición de esa respuesta para un reintento con la misma Idempotency-Key. |
| `items[].status` | string | En qué punto está el token cuando se arma la respuesta. `revoked`: ya no funciona, de forma definitiva; `expired`: llegó su vencimiento, así que ya no funciona; `active`: ni revocado ni vencido. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -b jar -c jar -H "Organization-Id: $ORG" "$API/organization/tokens"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000001",
      "name": "A token of the reference examples to revoke",
      "prefix": "plt_EXAMPLE",
      "scopes": [
        "payments.view"
      ],
      "status": "active",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person",
      "createdAt": "2026-12-02T15:10:50Z",
      "expiresAt": null,
      "lastUsedAt": null,
      "revokedAt": null,
      "revokedBy": null,
      "revokedByKind": null
    },
    {
      "id": "019ae000-0000-7000-8000-000000000002",
      "name": "Payments reader of the reference examples",
      "prefix": "plt_EXAMPLE",
      "scopes": [
        "payments.view"
      ],
      "status": "active",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person",
      "createdAt": "2026-12-02T15:10:50Z",
      "expiresAt": null,
      "lastUsedAt": null,
      "revokedAt": null,
      "revokedBy": null,
      "revokedByKind": null
    },
    {
      "id": "019ae000-0000-7000-8000-000000000003",
      "name": "Back office of the reference examples",
      "prefix": "plt_EXAMPLE",
      "scopes": [
        "organization.view",
        "organization.rename",
        "members.view"
      ],
      "status": "active",
      "createdBy": "019ac7a0-0000-7000-8000-000000000101",
      "createdByKind": "person",
      "createdAt": "2026-12-02T15:10:50Z",
      "expiresAt": null,
      "lastUsedAt": null,
      "revokedAt": null,
      "revokedBy": null,
      "revokedByKind": null
    }
  ]
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/api-tokens.json) las trae enteras.

## `POST /api/v1/organization/tokens`

**Crea un token de API y muestra su secreto una sola vez**

Crea un token de API de la organización con un nombre, unos alcances y un vencimiento opcional. El token solo puede hacer lo que permiten a la vez sus alcances y el rol de su creador; deja de funcionar cuando vence, cuando se revoca o cuando su creador deja de ser miembro. El secreto está solo en esta respuesta: el servidor guarda su SHA-256 y sus primeros 12 caracteres, nunca el secreto. La bitácora de seguridad guarda la creación. Responde 201 con el token y su secreto, y la dirección del token en el encabezado Location.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `tokens.manage`; solo una sesión | opcional | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `expiresAt` | string (date-time) | Cuándo vence el token, guardado con precisión de milisegundo: al menos 1 minuto después de la solicitud, y como mucho 366 días después con los valores predeterminados del servidor. Si se omite o es null, el token nunca vence. |
| `name` | string, obligatorio | El nombre del token; de 80 caracteres como mucho, que se guarda sin los espacios de alrededor. Ningún otro token de la organización que no esté revocado puede tenerlo. |
| `scopes` | string[], obligatorio | Lo que puede hacer el token: de 1 a 64 códigos de permiso, cada uno concedido por el rol del creador; un código que se da dos veces se guarda una sola vez. El token los guarda en el orden en que se listan aquí. `organization.view`: ver la organización; `organization.rename`: cambiar su nombre; `members.view`: ver los miembros y sus roles; `accounts.view`: ver el plan de cuentas y las monedas; `accounts.manage`: crear, cambiar de nombre, cerrar y reabrir las cuentas propias de la organización; `wallets.view`: ver las billeteras y sus titulares; `wallets.manage`: crear, cerrar y reabrir billeteras; `personal.data.view`: ver completo el documento de identidad de un comercio en el resumen de retenciones; `entries.view`: ver los asientos contables y los saldos; `entries.record`: registrar asientos contables manuales y reversar asientos; `holds.view`: ver las reservas; `holds.manage`: crear, capturar y liberar reservas; `payments.view`: ver los pagos entrantes, sus asientos y sus devoluciones; `payments.return`: devolver un pago entrante a su pagador; `payments.refund`: reembolsar una parte o todo un pago entrante a su pagador; `payouts.view`: ver las dispersiones, sus lotes y archivos, y las cuentas bancarias a las que van las dispersiones de las billeteras; `payouts.request`: solicitar y cancelar dispersiones, y agregar y desactivar esas cuentas bancarias; `payout.batches.close`: cerrar el lote de dispersiones antes de su corte programado y descargar los archivos de los lotes; `keys.view`: ver las llaves de las billeteras; `keys.manage`: registrar y cancelar llaves y generar sus códigos QR; `pricing.view`: ver la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención, las excepciones de los comercios y sus resúmenes de retenciones; `pricing.manage`: cambiar la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención y las excepciones de los comercios; `webhooks.view`: ver los destinos del webhook, nunca sus secretos, y sus entregas con cada intento; `webhooks.manage`: crear, pausar, reanudar y desactivar destinos del webhook, rotar sus secretos y reenviar entregas; `events.view`: ver la salud del sistema; `reconciliation.view`: ver la conciliación con el riel de pagos inmediatos simulado; `reconciliation.resolve`: proponer el asiento de ajuste de una diferencia, retirar la propuesta propia y leer ahora el buzón del riel; `reports.view`: ver y descargar los reportes: los extractos, el balance de prueba y las liquidaciones de los comercios; `seals.view`: ver los sellos del libro mayor; `seals.manage`: sellar ahora los asientos que esperan y verificar la cadena de sellos; `invariants.view`: ver los resultados de las invariantes y sus fallas; `invariants.evaluate`: evaluar ahora las invariantes; `dashboard.view`: ver el tablero. `members.manage`, `ownership.manage`, `reconciliation.approve`, `tokens.view`, `tokens.manage` y `security.view` se rechazan: solo los tiene una persona. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `createdAt` | string (date-time) | Cuándo se creó el token de API. |
| `createdBy` | string (uuid) | El identificador de usuario de la persona que creó el token. |
| `createdByKind` | string | El tipo de actor que es `createdBy`. `person`: una persona con sesión iniciada; `token`: un token de API de la organización; `system`: el propio sistema, para lo que no hace ninguna persona ni ningún token. Solo una persona crea un token, así que siempre es `person`. |
| `expiresAt` | string (date-time) | Cuándo vence el token; null cuando nunca vence. |
| `id` | string (uuid) | El identificador del token de API. |
| `lastUsedAt` | string (date-time) | Cuándo se autenticó por última vez una solicitud con el token, dato que se escribe como mucho una vez por minuto con los valores predeterminados del servidor; null hasta su primer uso. |
| `name` | string | El nombre del token, único entre los tokens de la organización que no están revocados. |
| `prefix` | string | Los primeros 12 caracteres del secreto, `plt_` y 8 más, que distinguen los tokens entre sí sin el secreto. |
| `revokedAt` | string (date-time) | Cuándo se revocó el token; null mientras no lo está. |
| `revokedBy` | string (uuid) | El identificador de usuario de la persona que revocó el token, o que quitó a su creador de la organización; null mientras no está revocado. |
| `revokedByKind` | string | El tipo de actor que es `revokedBy`; null mientras el token no está revocado. `person`: una persona con sesión iniciada; `token`: un token de API de la organización; `system`: el propio sistema, para lo que no hace ninguna persona ni ningún token. Solo una persona revoca un token, así que es `person` cuando tiene valor. |
| `scopes` | string[] | Los permisos que puede usar el token, como códigos; lo que hace también lo limita el rol que su creador tiene ahora. Los códigos vienen en el orden en que se listan aquí. `organization.view`: ver la organización; `organization.rename`: cambiar su nombre; `members.view`: ver los miembros y sus roles; `accounts.view`: ver el plan de cuentas y las monedas; `accounts.manage`: crear, cambiar de nombre, cerrar y reabrir las cuentas propias de la organización; `wallets.view`: ver las billeteras y sus titulares; `wallets.manage`: crear, cerrar y reabrir billeteras; `personal.data.view`: ver completo el documento de identidad de un comercio en el resumen de retenciones; `entries.view`: ver los asientos contables y los saldos; `entries.record`: registrar asientos contables manuales y reversar asientos; `holds.view`: ver las reservas; `holds.manage`: crear, capturar y liberar reservas; `payments.view`: ver los pagos entrantes, sus asientos y sus devoluciones; `payments.return`: devolver un pago entrante a su pagador; `payments.refund`: reembolsar una parte o todo un pago entrante a su pagador; `payouts.view`: ver las dispersiones, sus lotes y archivos, y las cuentas bancarias a las que van las dispersiones de las billeteras; `payouts.request`: solicitar y cancelar dispersiones, y agregar y desactivar esas cuentas bancarias; `payout.batches.close`: cerrar el lote de dispersiones antes de su corte programado y descargar los archivos de los lotes; `keys.view`: ver las llaves de las billeteras; `keys.manage`: registrar y cancelar llaves y generar sus códigos QR; `pricing.view`: ver la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención, las excepciones de los comercios y sus resúmenes de retenciones; `pricing.manage`: cambiar la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención y las excepciones de los comercios; `webhooks.view`: ver los destinos del webhook, nunca sus secretos, y sus entregas con cada intento; `webhooks.manage`: crear, pausar, reanudar y desactivar destinos del webhook, rotar sus secretos y reenviar entregas; `events.view`: ver la salud del sistema; `reconciliation.view`: ver la conciliación con el riel de pagos inmediatos simulado; `reconciliation.resolve`: proponer el asiento de ajuste de una diferencia, retirar la propuesta propia y leer ahora el buzón del riel; `reports.view`: ver y descargar los reportes: los extractos, el balance de prueba y las liquidaciones de los comercios; `seals.view`: ver los sellos del libro mayor; `seals.manage`: sellar ahora los asientos que esperan y verificar la cadena de sellos; `invariants.view`: ver los resultados de las invariantes y sus fallas; `invariants.evaluate`: evaluar ahora las invariantes; `dashboard.view`: ver el tablero. |
| `secret` | string | El secreto que una solicitud envía como `Authorization: Bearer <secret>`: `plt_` y 43 caracteres de Base64 seguro para URL. Solo está en la respuesta que crea el token; cualquier otra respuesta lo omite, incluso una repetición de esa respuesta para un reintento con la misma Idempotency-Key. |
| `status` | string | En qué punto está el token cuando se arma la respuesta. `revoked`: ya no funciona, de forma definitiva; `expired`: llegó su vencimiento, así que ya no funciona; `active`: ni revocado ni vencido. |

**Errores**

Propios: [`token-name-taken`](../problems.md#token-name-taken) (409), [`token-scope-not-held`](../problems.md#token-scope-not-held) (403), [`token-scope-people-only`](../problems.md#token-scope-people-only) (422), [`token-expiry-out-of-range`](../problems.md#token-expiry-out-of-range) (422); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave opcional.

**Ejemplo**

```sh
curl -s -X POST -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H "Organization-Id: $ORG" -H 'Content-Type: application/json' "$API/organization/tokens" \
  --data-binary @- <<'JSON'
{
  "name": "Back office of the reference examples",
  "scopes": [
    "organization.view",
    "organization.rename",
    "members.view",
    "accounts.view",
    "accounts.manage",
    "wallets.view",
    "wallets.manage",
    "personal.data.view",
    "entries.view",
    "entries.record",
    "holds.view",
    "holds.manage",
    "payments.view",
    "payments.return",
    "payments.refund",
    "payouts.view",
    "payouts.request",
    "payout.batches.close",
    "keys.view",
    "keys.manage",
    "pricing.view",
    "pricing.manage",
    "webhooks.view",
    "webhooks.manage",
    "events.view",
    "reconciliation.view",
    "reconciliation.resolve",
    "reports.view",
    "seals.view",
    "seals.manage",
    "invariants.view",
    "invariants.evaluate",
    "dashboard.view"
  ]
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000003",
  "name": "Back office of the reference examples",
  "prefix": "plt_EXAMPLE",
  "scopes": [
    "organization.view",
    "organization.rename",
    "members.view"
  ],
  "status": "active",
  "createdBy": "019ac7a0-0000-7000-8000-000000000101",
  "createdByKind": "person",
  "createdAt": "2026-12-02T15:10:50Z",
  "expiresAt": null,
  "lastUsedAt": null,
  "revokedAt": null,
  "revokedBy": null,
  "revokedByKind": null,
  "secret": "plt_EXAMPLE-not-a-real-token-100000000000000000"
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/api-tokens.json) las trae enteras.

## `GET /api/v1/organization/tokens/scopes`

**Lista los alcances que puede tener un token y los permisos que solo tiene una persona**

Responde con dos listas: los permisos que se le pueden dar a un token de API, y los que solo tiene una persona, que nunca se le dan a ningún token. Las dos listas son las mismas sea cual sea el rol de quien llama; para darle un alcance a un token, el rol de su creador también debe concederlo.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `tokens.view`; solo una sesión | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `grantable` | string[] | Los permisos que se le pueden dar a un token de API, los mismos sea cual sea el rol de quien llama, en el orden en que se listan aquí. `organization.view`: ver la organización; `organization.rename`: cambiar su nombre; `members.view`: ver los miembros y sus roles; `accounts.view`: ver el plan de cuentas y las monedas; `accounts.manage`: crear, cambiar de nombre, cerrar y reabrir las cuentas propias de la organización; `wallets.view`: ver las billeteras y sus titulares; `wallets.manage`: crear, cerrar y reabrir billeteras; `personal.data.view`: ver completo el documento de identidad de un comercio en el resumen de retenciones; `entries.view`: ver los asientos contables y los saldos; `entries.record`: registrar asientos contables manuales y reversar asientos; `holds.view`: ver las reservas; `holds.manage`: crear, capturar y liberar reservas; `payments.view`: ver los pagos entrantes, sus asientos y sus devoluciones; `payments.return`: devolver un pago entrante a su pagador; `payments.refund`: reembolsar una parte o todo un pago entrante a su pagador; `payouts.view`: ver las dispersiones, sus lotes y archivos, y las cuentas bancarias a las que van las dispersiones de las billeteras; `payouts.request`: solicitar y cancelar dispersiones, y agregar y desactivar esas cuentas bancarias; `payout.batches.close`: cerrar el lote de dispersiones antes de su corte programado y descargar los archivos de los lotes; `keys.view`: ver las llaves de las billeteras; `keys.manage`: registrar y cancelar llaves y generar sus códigos QR; `pricing.view`: ver la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención, las excepciones de los comercios y sus resúmenes de retenciones; `pricing.manage`: cambiar la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención y las excepciones de los comercios; `webhooks.view`: ver los destinos del webhook, nunca sus secretos, y sus entregas con cada intento; `webhooks.manage`: crear, pausar, reanudar y desactivar destinos del webhook, rotar sus secretos y reenviar entregas; `events.view`: ver la salud del sistema; `reconciliation.view`: ver la conciliación con el riel de pagos inmediatos simulado; `reconciliation.resolve`: proponer el asiento de ajuste de una diferencia, retirar la propuesta propia y leer ahora el buzón del riel; `reports.view`: ver y descargar los reportes: los extractos, el balance de prueba y las liquidaciones de los comercios; `seals.view`: ver los sellos del libro mayor; `seals.manage`: sellar ahora los asientos que esperan y verificar la cadena de sellos; `invariants.view`: ver los resultados de las invariantes y sus fallas; `invariants.evaluate`: evaluar ahora las invariantes; `dashboard.view`: ver el tablero. |
| `peopleOnly` | string[] | Los permisos que solo tiene una persona, que nunca se le dan a ningún token de API, en el orden en que se listan aquí. `members.manage`: invitar miembros, cancelar invitaciones, cambiar roles y quitar miembros; `ownership.manage`: dar el rol de propietario, o cambiar o quitar a un propietario; `reconciliation.approve`: aprobar o rechazar el ajuste que propuso otro miembro, que registra su asiento cuando se aprueba; `tokens.view`: ver los tokens de API de la organización; `tokens.manage`: crear y revocar tokens de API; `security.view`: leer la bitácora de seguridad. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -b jar -c jar -H "Organization-Id: $ORG" "$API/organization/tokens/scopes"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "grantable": [
    "organization.view",
    "organization.rename",
    "members.view"
  ],
  "peopleOnly": [
    "members.manage",
    "ownership.manage",
    "reconciliation.approve"
  ]
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/api-tokens.json) las trae enteras.

## `GET /api/v1/organization/tokens/{tokenId}`

**Obtiene un token de API, sin su secreto**

Responde con un token de API de la organización, con sus alcances, su estado y su último uso; nunca con su secreto.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `tokens.view`; solo una sesión | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `tokenId` | ruta | string (uuid), obligatorio | El identificador del token de API. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `createdAt` | string (date-time) | Cuándo se creó el token de API. |
| `createdBy` | string (uuid) | El identificador de usuario de la persona que creó el token. |
| `createdByKind` | string | El tipo de actor que es `createdBy`. `person`: una persona con sesión iniciada; `token`: un token de API de la organización; `system`: el propio sistema, para lo que no hace ninguna persona ni ningún token. Solo una persona crea un token, así que siempre es `person`. |
| `expiresAt` | string (date-time) | Cuándo vence el token; null cuando nunca vence. |
| `id` | string (uuid) | El identificador del token de API. |
| `lastUsedAt` | string (date-time) | Cuándo se autenticó por última vez una solicitud con el token, dato que se escribe como mucho una vez por minuto con los valores predeterminados del servidor; null hasta su primer uso. |
| `name` | string | El nombre del token, único entre los tokens de la organización que no están revocados. |
| `prefix` | string | Los primeros 12 caracteres del secreto, `plt_` y 8 más, que distinguen los tokens entre sí sin el secreto. |
| `revokedAt` | string (date-time) | Cuándo se revocó el token; null mientras no lo está. |
| `revokedBy` | string (uuid) | El identificador de usuario de la persona que revocó el token, o que quitó a su creador de la organización; null mientras no está revocado. |
| `revokedByKind` | string | El tipo de actor que es `revokedBy`; null mientras el token no está revocado. `person`: una persona con sesión iniciada; `token`: un token de API de la organización; `system`: el propio sistema, para lo que no hace ninguna persona ni ningún token. Solo una persona revoca un token, así que es `person` cuando tiene valor. |
| `scopes` | string[] | Los permisos que puede usar el token, como códigos; lo que hace también lo limita el rol que su creador tiene ahora. Los códigos vienen en el orden en que se listan aquí. `organization.view`: ver la organización; `organization.rename`: cambiar su nombre; `members.view`: ver los miembros y sus roles; `accounts.view`: ver el plan de cuentas y las monedas; `accounts.manage`: crear, cambiar de nombre, cerrar y reabrir las cuentas propias de la organización; `wallets.view`: ver las billeteras y sus titulares; `wallets.manage`: crear, cerrar y reabrir billeteras; `personal.data.view`: ver completo el documento de identidad de un comercio en el resumen de retenciones; `entries.view`: ver los asientos contables y los saldos; `entries.record`: registrar asientos contables manuales y reversar asientos; `holds.view`: ver las reservas; `holds.manage`: crear, capturar y liberar reservas; `payments.view`: ver los pagos entrantes, sus asientos y sus devoluciones; `payments.return`: devolver un pago entrante a su pagador; `payments.refund`: reembolsar una parte o todo un pago entrante a su pagador; `payouts.view`: ver las dispersiones, sus lotes y archivos, y las cuentas bancarias a las que van las dispersiones de las billeteras; `payouts.request`: solicitar y cancelar dispersiones, y agregar y desactivar esas cuentas bancarias; `payout.batches.close`: cerrar el lote de dispersiones antes de su corte programado y descargar los archivos de los lotes; `keys.view`: ver las llaves de las billeteras; `keys.manage`: registrar y cancelar llaves y generar sus códigos QR; `pricing.view`: ver la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención, las excepciones de los comercios y sus resúmenes de retenciones; `pricing.manage`: cambiar la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención y las excepciones de los comercios; `webhooks.view`: ver los destinos del webhook, nunca sus secretos, y sus entregas con cada intento; `webhooks.manage`: crear, pausar, reanudar y desactivar destinos del webhook, rotar sus secretos y reenviar entregas; `events.view`: ver la salud del sistema; `reconciliation.view`: ver la conciliación con el riel de pagos inmediatos simulado; `reconciliation.resolve`: proponer el asiento de ajuste de una diferencia, retirar la propuesta propia y leer ahora el buzón del riel; `reports.view`: ver y descargar los reportes: los extractos, el balance de prueba y las liquidaciones de los comercios; `seals.view`: ver los sellos del libro mayor; `seals.manage`: sellar ahora los asientos que esperan y verificar la cadena de sellos; `invariants.view`: ver los resultados de las invariantes y sus fallas; `invariants.evaluate`: evaluar ahora las invariantes; `dashboard.view`: ver el tablero. |
| `secret` | string | El secreto que una solicitud envía como `Authorization: Bearer <secret>`: `plt_` y 43 caracteres de Base64 seguro para URL. Solo está en la respuesta que crea el token; cualquier otra respuesta lo omite, incluso una repetición de esa respuesta para un reintento con la misma Idempotency-Key. |
| `status` | string | En qué punto está el token cuando se arma la respuesta. `revoked`: ya no funciona, de forma definitiva; `expired`: llegó su vencimiento, así que ya no funciona; `active`: ni revocado ni vencido. |

**Errores**

Propios: [`token-not-found`](../problems.md#token-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -b jar -c jar -H "Organization-Id: $ORG" "$API/organization/tokens/019ae000-0000-7000-8000-000000000003"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000003",
  "name": "Back office of the reference examples",
  "prefix": "plt_EXAMPLE",
  "scopes": [
    "organization.view",
    "organization.rename",
    "members.view"
  ],
  "status": "active",
  "createdBy": "019ac7a0-0000-7000-8000-000000000101",
  "createdByKind": "person",
  "createdAt": "2026-12-02T15:10:50Z",
  "expiresAt": null,
  "lastUsedAt": null,
  "revokedAt": null,
  "revokedBy": null,
  "revokedByKind": null
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/api-tokens.json) las trae enteras.

## `POST /api/v1/organization/tokens/{tokenId}/revoke`

**Revoca un token de API de forma definitiva**

Revoca el token de API de forma definitiva: deja de funcionar de inmediato, y ninguna operación lo deshace. Revocar un token revocado no cambia nada. La bitácora de seguridad guarda cada revocación. Responde con el token.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `tokens.manage`; solo una sesión | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `tokenId` | ruta | string (uuid), obligatorio | El identificador del token de API. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `createdAt` | string (date-time) | Cuándo se creó el token de API. |
| `createdBy` | string (uuid) | El identificador de usuario de la persona que creó el token. |
| `createdByKind` | string | El tipo de actor que es `createdBy`. `person`: una persona con sesión iniciada; `token`: un token de API de la organización; `system`: el propio sistema, para lo que no hace ninguna persona ni ningún token. Solo una persona crea un token, así que siempre es `person`. |
| `expiresAt` | string (date-time) | Cuándo vence el token; null cuando nunca vence. |
| `id` | string (uuid) | El identificador del token de API. |
| `lastUsedAt` | string (date-time) | Cuándo se autenticó por última vez una solicitud con el token, dato que se escribe como mucho una vez por minuto con los valores predeterminados del servidor; null hasta su primer uso. |
| `name` | string | El nombre del token, único entre los tokens de la organización que no están revocados. |
| `prefix` | string | Los primeros 12 caracteres del secreto, `plt_` y 8 más, que distinguen los tokens entre sí sin el secreto. |
| `revokedAt` | string (date-time) | Cuándo se revocó el token; null mientras no lo está. |
| `revokedBy` | string (uuid) | El identificador de usuario de la persona que revocó el token, o que quitó a su creador de la organización; null mientras no está revocado. |
| `revokedByKind` | string | El tipo de actor que es `revokedBy`; null mientras el token no está revocado. `person`: una persona con sesión iniciada; `token`: un token de API de la organización; `system`: el propio sistema, para lo que no hace ninguna persona ni ningún token. Solo una persona revoca un token, así que es `person` cuando tiene valor. |
| `scopes` | string[] | Los permisos que puede usar el token, como códigos; lo que hace también lo limita el rol que su creador tiene ahora. Los códigos vienen en el orden en que se listan aquí. `organization.view`: ver la organización; `organization.rename`: cambiar su nombre; `members.view`: ver los miembros y sus roles; `accounts.view`: ver el plan de cuentas y las monedas; `accounts.manage`: crear, cambiar de nombre, cerrar y reabrir las cuentas propias de la organización; `wallets.view`: ver las billeteras y sus titulares; `wallets.manage`: crear, cerrar y reabrir billeteras; `personal.data.view`: ver completo el documento de identidad de un comercio en el resumen de retenciones; `entries.view`: ver los asientos contables y los saldos; `entries.record`: registrar asientos contables manuales y reversar asientos; `holds.view`: ver las reservas; `holds.manage`: crear, capturar y liberar reservas; `payments.view`: ver los pagos entrantes, sus asientos y sus devoluciones; `payments.return`: devolver un pago entrante a su pagador; `payments.refund`: reembolsar una parte o todo un pago entrante a su pagador; `payouts.view`: ver las dispersiones, sus lotes y archivos, y las cuentas bancarias a las que van las dispersiones de las billeteras; `payouts.request`: solicitar y cancelar dispersiones, y agregar y desactivar esas cuentas bancarias; `payout.batches.close`: cerrar el lote de dispersiones antes de su corte programado y descargar los archivos de los lotes; `keys.view`: ver las llaves de las billeteras; `keys.manage`: registrar y cancelar llaves y generar sus códigos QR; `pricing.view`: ver la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención, las excepciones de los comercios y sus resúmenes de retenciones; `pricing.manage`: cambiar la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención y las excepciones de los comercios; `webhooks.view`: ver los destinos del webhook, nunca sus secretos, y sus entregas con cada intento; `webhooks.manage`: crear, pausar, reanudar y desactivar destinos del webhook, rotar sus secretos y reenviar entregas; `events.view`: ver la salud del sistema; `reconciliation.view`: ver la conciliación con el riel de pagos inmediatos simulado; `reconciliation.resolve`: proponer el asiento de ajuste de una diferencia, retirar la propuesta propia y leer ahora el buzón del riel; `reports.view`: ver y descargar los reportes: los extractos, el balance de prueba y las liquidaciones de los comercios; `seals.view`: ver los sellos del libro mayor; `seals.manage`: sellar ahora los asientos que esperan y verificar la cadena de sellos; `invariants.view`: ver los resultados de las invariantes y sus fallas; `invariants.evaluate`: evaluar ahora las invariantes; `dashboard.view`: ver el tablero. |
| `secret` | string | El secreto que una solicitud envía como `Authorization: Bearer <secret>`: `plt_` y 43 caracteres de Base64 seguro para URL. Solo está en la respuesta que crea el token; cualquier otra respuesta lo omite, incluso una repetición de esa respuesta para un reintento con la misma Idempotency-Key. |
| `status` | string | En qué punto está el token cuando se arma la respuesta. `revoked`: ya no funciona, de forma definitiva; `expired`: llegó su vencimiento, así que ya no funciona; `active`: ni revocado ni vencido. |

**Errores**

Propios: [`token-not-found`](../problems.md#token-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

```sh
curl -s -X POST -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H "Organization-Id: $ORG" "$API/organization/tokens/019ae000-0000-7000-8000-000000000001/revoke"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000001",
  "name": "A token of the reference examples to revoke",
  "prefix": "plt_EXAMPLE",
  "scopes": [
    "payments.view"
  ],
  "status": "revoked",
  "createdBy": "019ac7a0-0000-7000-8000-000000000101",
  "createdByKind": "person",
  "createdAt": "2026-12-02T15:10:50Z",
  "expiresAt": null,
  "lastUsedAt": null,
  "revokedAt": "2026-12-02T15:11:05Z",
  "revokedBy": "019ac7a0-0000-7000-8000-000000000101",
  "revokedByKind": "person"
}
```
