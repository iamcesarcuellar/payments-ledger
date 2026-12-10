# Organización

[English](../../../api/reference/organization.md) <!-- source: sha256 f37e5c0cce5c37bf -->

Las organizaciones de la persona y la activa.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/organization`](#get-apiv1organization) | Describe la organización activa y lo que quien llama puede hacer allí |
| [`PATCH /api/v1/organization`](#patch-apiv1organization) | Cambia el nombre de la organización activa |
| [`GET /api/v1/organizations`](#get-apiv1organizations) | Lista las organizaciones a las que pertenece la persona con sesión iniciada |
| [`POST /api/v1/organizations`](#post-apiv1organizations) | Crea una organización de la que es propietaria la persona con sesión iniciada |

## `GET /api/v1/organization`

**Describe la organización activa y lo que quien llama puede hacer allí**

Responde con la organización activa, el rol de quien llama en ella y cada permiso que quien llama puede usar allí. Para un token de API, el rol es el que tiene ahora su creador, y los permisos son los alcances del token que ese rol concede, nunca uno que solo tiene una persona.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `organization.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `createdAt` | string (date-time) | Cuándo se creó la organización. |
| `id` | string (uuid) | El identificador de la organización; envíalo en el encabezado `Organization-Id` para actuar sobre la organización. |
| `name` | string | El nombre de la organización. |
| `permissions` | string[] | Lo que quien llama puede hacer en la organización: para una persona, cada permiso que concede su rol; para un token de API, aquellos de sus alcances que concede el rol de su creador, nunca uno que solo tiene una persona. Los códigos vienen en el orden en que se listan aquí. `organization.view`: ver la organización; `organization.rename`: cambiar su nombre; `members.view`: ver los miembros y sus roles; `members.manage`: invitar miembros, cancelar invitaciones, cambiar roles y quitar miembros; `ownership.manage`: dar el rol de propietario, o cambiar o quitar a un propietario; `accounts.view`: ver el plan de cuentas y las monedas; `accounts.manage`: crear, cambiar de nombre, cerrar y reabrir las cuentas propias de la organización; `wallets.view`: ver las billeteras y sus titulares; `wallets.manage`: crear, cerrar y reabrir billeteras; `personal.data.view`: ver completo el documento de identidad de un comercio en el resumen de retenciones; `entries.view`: ver los asientos contables y los saldos; `entries.record`: registrar asientos contables manuales y reversar asientos; `holds.view`: ver las reservas; `holds.manage`: crear, capturar y liberar reservas; `payments.view`: ver los pagos entrantes, sus asientos y sus devoluciones; `payments.return`: devolver un pago entrante a su pagador; `payments.refund`: reembolsar una parte o todo un pago entrante a su pagador; `payouts.view`: ver las dispersiones, sus lotes y archivos, y las cuentas bancarias a las que van las dispersiones de las billeteras; `payouts.request`: solicitar y cancelar dispersiones, y agregar y desactivar esas cuentas bancarias; `payout.batches.close`: cerrar el lote de dispersiones antes de su corte programado y descargar los archivos de los lotes; `keys.view`: ver las llaves de las billeteras; `keys.manage`: registrar y cancelar llaves y generar sus códigos QR; `pricing.view`: ver la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención, las excepciones de los comercios y sus resúmenes de retenciones; `pricing.manage`: cambiar la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención y las excepciones de los comercios; `webhooks.view`: ver los destinos del webhook, nunca sus secretos, y sus entregas con cada intento; `webhooks.manage`: crear, pausar, reanudar y desactivar destinos del webhook, rotar sus secretos y reenviar entregas; `events.view`: ver la salud del sistema; `reconciliation.view`: ver la conciliación con el riel simulado de pagos inmediatos; `reconciliation.resolve`: proponer el asiento de ajuste de una diferencia, retirar la propuesta propia y leer ahora el buzón del riel; `reconciliation.approve`: aprobar o rechazar el ajuste que propuso otro miembro, lo que registra su asiento cuando se aprueba; `tokens.view`: ver los tokens de API de la organización; `tokens.manage`: crear y revocar tokens de API; `security.view`: leer la bitácora de seguridad; `reports.view`: ver y descargar los reportes: los extractos, el balance de prueba y las liquidaciones de los comercios; `seals.view`: ver los sellos del libro mayor; `seals.manage`: sellar ahora los asientos que esperan y verificar la cadena de sellos; `invariants.view`: ver los resultados de las invariantes y sus fallas; `invariants.evaluate`: evaluar ahora las invariantes; `dashboard.view`: ver el tablero. |
| `role` | string | El rol de quien llama en la organización; para un token de API, el rol que tiene ahora su creador. `owner`: todos los permisos; `admin`: todos los permisos salvo `ownership.manage`; `operator`: los permisos de un observador, más `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` y `reconciliation.resolve`; `viewer`: todos los permisos que terminan en `.view` salvo `personal.data.view`, `tokens.view` y `security.view`. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/organization"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000029",
  "name": "Demo Marketplace SAS",
  "role": "owner",
  "permissions": [
    "organization.view",
    "organization.rename",
    "members.view"
  ],
  "createdAt": "2026-12-02T15:05:00Z"
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/organization.json) las trae enteras.

## `PATCH /api/v1/organization`

**Cambia el nombre de la organización activa**

Le da un nombre nuevo a la organización activa y responde con ella como lo hace GET /api/v1/organization. Otra organización puede tener el mismo nombre.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `organization.rename`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `name` | string, obligatorio | El nombre de la organización; de 120 caracteres como mucho, que se guarda sin los espacios de alrededor. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `createdAt` | string (date-time) | Cuándo se creó la organización. |
| `id` | string (uuid) | El identificador de la organización; envíalo en el encabezado `Organization-Id` para actuar sobre la organización. |
| `name` | string | El nombre de la organización. |
| `permissions` | string[] | Lo que quien llama puede hacer en la organización: para una persona, cada permiso que concede su rol; para un token de API, aquellos de sus alcances que concede el rol de su creador, nunca uno que solo tiene una persona. Los códigos vienen en el orden en que se listan aquí. `organization.view`: ver la organización; `organization.rename`: cambiar su nombre; `members.view`: ver los miembros y sus roles; `members.manage`: invitar miembros, cancelar invitaciones, cambiar roles y quitar miembros; `ownership.manage`: dar el rol de propietario, o cambiar o quitar a un propietario; `accounts.view`: ver el plan de cuentas y las monedas; `accounts.manage`: crear, cambiar de nombre, cerrar y reabrir las cuentas propias de la organización; `wallets.view`: ver las billeteras y sus titulares; `wallets.manage`: crear, cerrar y reabrir billeteras; `personal.data.view`: ver completo el documento de identidad de un comercio en el resumen de retenciones; `entries.view`: ver los asientos contables y los saldos; `entries.record`: registrar asientos contables manuales y reversar asientos; `holds.view`: ver las reservas; `holds.manage`: crear, capturar y liberar reservas; `payments.view`: ver los pagos entrantes, sus asientos y sus devoluciones; `payments.return`: devolver un pago entrante a su pagador; `payments.refund`: reembolsar una parte o todo un pago entrante a su pagador; `payouts.view`: ver las dispersiones, sus lotes y archivos, y las cuentas bancarias a las que van las dispersiones de las billeteras; `payouts.request`: solicitar y cancelar dispersiones, y agregar y desactivar esas cuentas bancarias; `payout.batches.close`: cerrar el lote de dispersiones antes de su corte programado y descargar los archivos de los lotes; `keys.view`: ver las llaves de las billeteras; `keys.manage`: registrar y cancelar llaves y generar sus códigos QR; `pricing.view`: ver la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención, las excepciones de los comercios y sus resúmenes de retenciones; `pricing.manage`: cambiar la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención y las excepciones de los comercios; `webhooks.view`: ver los destinos del webhook, nunca sus secretos, y sus entregas con cada intento; `webhooks.manage`: crear, pausar, reanudar y desactivar destinos del webhook, rotar sus secretos y reenviar entregas; `events.view`: ver la salud del sistema; `reconciliation.view`: ver la conciliación con el riel simulado de pagos inmediatos; `reconciliation.resolve`: proponer el asiento de ajuste de una diferencia, retirar la propuesta propia y leer ahora el buzón del riel; `reconciliation.approve`: aprobar o rechazar el ajuste que propuso otro miembro, lo que registra su asiento cuando se aprueba; `tokens.view`: ver los tokens de API de la organización; `tokens.manage`: crear y revocar tokens de API; `security.view`: leer la bitácora de seguridad; `reports.view`: ver y descargar los reportes: los extractos, el balance de prueba y las liquidaciones de los comercios; `seals.view`: ver los sellos del libro mayor; `seals.manage`: sellar ahora los asientos que esperan y verificar la cadena de sellos; `invariants.view`: ver los resultados de las invariantes y sus fallas; `invariants.evaluate`: evaluar ahora las invariantes; `dashboard.view`: ver el tablero. |
| `role` | string | El rol de quien llama en la organización; para un token de API, el rol que tiene ahora su creador. `owner`: todos los permisos; `admin`: todos los permisos salvo `ownership.manage`; `operator`: los permisos de un observador, más `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` y `reconciliation.resolve`; `viewer`: todos los permisos que terminan en `.view` salvo `personal.data.view`, `tokens.view` y `security.view`. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

```sh
curl -s -X PATCH -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H "Organization-Id: $ORG" -H 'Content-Type: application/json' "$API/organization" \
  -d '{"name":"Demo Logistics Belén SAS"}'
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000050",
  "name": "Demo Logistics Belén SAS",
  "role": "owner",
  "permissions": [
    "organization.view",
    "organization.rename",
    "members.view"
  ],
  "createdAt": "2026-12-02T15:10:35Z"
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/organization.json) las trae enteras.

## `GET /api/v1/organizations`

**Lista las organizaciones a las que pertenece la persona con sesión iniciada**

Responde con todas las organizaciones a las que pertenece la persona con sesión iniciada, ordenadas por nombre, cada una con el rol de la persona y los permisos que ese rol concede. Deja abiertas las invitaciones abiertas de la dirección de correo electrónico de la persona; GET /api/v1/me las convierte en membresías.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| ninguno; solo una sesión | no se lee | ninguno |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Los elementos, en el orden que da la descripción de la operación. |
| `items[].createdAt` | string (date-time) | Cuándo se creó la organización. |
| `items[].id` | string (uuid) | El identificador de la organización; envíalo en el encabezado `Organization-Id` para actuar sobre la organización. |
| `items[].name` | string | El nombre de la organización. |
| `items[].permissions` | string[] | Lo que quien llama puede hacer en la organización: para una persona, cada permiso que concede su rol; para un token de API, aquellos de sus alcances que concede el rol de su creador, nunca uno que solo tiene una persona. Los códigos vienen en el orden en que se listan aquí. `organization.view`: ver la organización; `organization.rename`: cambiar su nombre; `members.view`: ver los miembros y sus roles; `members.manage`: invitar miembros, cancelar invitaciones, cambiar roles y quitar miembros; `ownership.manage`: dar el rol de propietario, o cambiar o quitar a un propietario; `accounts.view`: ver el plan de cuentas y las monedas; `accounts.manage`: crear, cambiar de nombre, cerrar y reabrir las cuentas propias de la organización; `wallets.view`: ver las billeteras y sus titulares; `wallets.manage`: crear, cerrar y reabrir billeteras; `personal.data.view`: ver completo el documento de identidad de un comercio en el resumen de retenciones; `entries.view`: ver los asientos contables y los saldos; `entries.record`: registrar asientos contables manuales y reversar asientos; `holds.view`: ver las reservas; `holds.manage`: crear, capturar y liberar reservas; `payments.view`: ver los pagos entrantes, sus asientos y sus devoluciones; `payments.return`: devolver un pago entrante a su pagador; `payments.refund`: reembolsar una parte o todo un pago entrante a su pagador; `payouts.view`: ver las dispersiones, sus lotes y archivos, y las cuentas bancarias a las que van las dispersiones de las billeteras; `payouts.request`: solicitar y cancelar dispersiones, y agregar y desactivar esas cuentas bancarias; `payout.batches.close`: cerrar el lote de dispersiones antes de su corte programado y descargar los archivos de los lotes; `keys.view`: ver las llaves de las billeteras; `keys.manage`: registrar y cancelar llaves y generar sus códigos QR; `pricing.view`: ver la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención, las excepciones de los comercios y sus resúmenes de retenciones; `pricing.manage`: cambiar la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención y las excepciones de los comercios; `webhooks.view`: ver los destinos del webhook, nunca sus secretos, y sus entregas con cada intento; `webhooks.manage`: crear, pausar, reanudar y desactivar destinos del webhook, rotar sus secretos y reenviar entregas; `events.view`: ver la salud del sistema; `reconciliation.view`: ver la conciliación con el riel simulado de pagos inmediatos; `reconciliation.resolve`: proponer el asiento de ajuste de una diferencia, retirar la propuesta propia y leer ahora el buzón del riel; `reconciliation.approve`: aprobar o rechazar el ajuste que propuso otro miembro, lo que registra su asiento cuando se aprueba; `tokens.view`: ver los tokens de API de la organización; `tokens.manage`: crear y revocar tokens de API; `security.view`: leer la bitácora de seguridad; `reports.view`: ver y descargar los reportes: los extractos, el balance de prueba y las liquidaciones de los comercios; `seals.view`: ver los sellos del libro mayor; `seals.manage`: sellar ahora los asientos que esperan y verificar la cadena de sellos; `invariants.view`: ver los resultados de las invariantes y sus fallas; `invariants.evaluate`: evaluar ahora las invariantes; `dashboard.view`: ver el tablero. |
| `items[].role` | string | El rol de quien llama en la organización; para un token de API, el rol que tiene ahora su creador. `owner`: todos los permisos; `admin`: todos los permisos salvo `ownership.manage`; `operator`: los permisos de un observador, más `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` y `reconciliation.resolve`; `viewer`: todos los permisos que terminan en `.view` salvo `personal.data.view`, `tokens.view` y `security.view`. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Persona.

**Ejemplo**

```sh
curl -s -b jar -c jar "$API/organizations"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000029",
      "name": "Demo Marketplace SAS",
      "role": "owner",
      "permissions": [
        "organization.view",
        "organization.rename",
        "members.view"
      ],
      "createdAt": "2026-12-02T15:05:00Z"
    },
    {
      "id": "019ae000-0000-7000-8000-000000000051",
      "name": "Demo Wallet SAS",
      "role": "owner",
      "permissions": [
        "organization.view",
        "organization.rename",
        "members.view"
      ],
      "createdAt": "2026-12-02T15:05:00Z"
    }
  ]
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/organization.json) las trae enteras.

## `POST /api/v1/organizations`

**Crea una organización de la que es propietaria la persona con sesión iniciada**

Crea una organización con su plan de cuentas inicial y hace propietaria de ella a la persona con sesión iniciada. Responde 201 con la organización, el rol de propietario y todos los permisos.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| ninguno; solo una sesión | opcional | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Idempotency-Key` | encabezado | string | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `name` | string, obligatorio | El nombre de la organización; de 120 caracteres como mucho, que se guarda sin los espacios de alrededor. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `createdAt` | string (date-time) | Cuándo se creó la organización. |
| `id` | string (uuid) | El identificador de la organización; envíalo en el encabezado `Organization-Id` para actuar sobre la organización. |
| `name` | string | El nombre de la organización. |
| `permissions` | string[] | Lo que quien llama puede hacer en la organización: para una persona, cada permiso que concede su rol; para un token de API, aquellos de sus alcances que concede el rol de su creador, nunca uno que solo tiene una persona. Los códigos vienen en el orden en que se listan aquí. `organization.view`: ver la organización; `organization.rename`: cambiar su nombre; `members.view`: ver los miembros y sus roles; `members.manage`: invitar miembros, cancelar invitaciones, cambiar roles y quitar miembros; `ownership.manage`: dar el rol de propietario, o cambiar o quitar a un propietario; `accounts.view`: ver el plan de cuentas y las monedas; `accounts.manage`: crear, cambiar de nombre, cerrar y reabrir las cuentas propias de la organización; `wallets.view`: ver las billeteras y sus titulares; `wallets.manage`: crear, cerrar y reabrir billeteras; `personal.data.view`: ver completo el documento de identidad de un comercio en el resumen de retenciones; `entries.view`: ver los asientos contables y los saldos; `entries.record`: registrar asientos contables manuales y reversar asientos; `holds.view`: ver las reservas; `holds.manage`: crear, capturar y liberar reservas; `payments.view`: ver los pagos entrantes, sus asientos y sus devoluciones; `payments.return`: devolver un pago entrante a su pagador; `payments.refund`: reembolsar una parte o todo un pago entrante a su pagador; `payouts.view`: ver las dispersiones, sus lotes y archivos, y las cuentas bancarias a las que van las dispersiones de las billeteras; `payouts.request`: solicitar y cancelar dispersiones, y agregar y desactivar esas cuentas bancarias; `payout.batches.close`: cerrar el lote de dispersiones antes de su corte programado y descargar los archivos de los lotes; `keys.view`: ver las llaves de las billeteras; `keys.manage`: registrar y cancelar llaves y generar sus códigos QR; `pricing.view`: ver la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención, las excepciones de los comercios y sus resúmenes de retenciones; `pricing.manage`: cambiar la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención y las excepciones de los comercios; `webhooks.view`: ver los destinos del webhook, nunca sus secretos, y sus entregas con cada intento; `webhooks.manage`: crear, pausar, reanudar y desactivar destinos del webhook, rotar sus secretos y reenviar entregas; `events.view`: ver la salud del sistema; `reconciliation.view`: ver la conciliación con el riel simulado de pagos inmediatos; `reconciliation.resolve`: proponer el asiento de ajuste de una diferencia, retirar la propuesta propia y leer ahora el buzón del riel; `reconciliation.approve`: aprobar o rechazar el ajuste que propuso otro miembro, lo que registra su asiento cuando se aprueba; `tokens.view`: ver los tokens de API de la organización; `tokens.manage`: crear y revocar tokens de API; `security.view`: leer la bitácora de seguridad; `reports.view`: ver y descargar los reportes: los extractos, el balance de prueba y las liquidaciones de los comercios; `seals.view`: ver los sellos del libro mayor; `seals.manage`: sellar ahora los asientos que esperan y verificar la cadena de sellos; `invariants.view`: ver los resultados de las invariantes y sus fallas; `invariants.evaluate`: evaluar ahora las invariantes; `dashboard.view`: ver el tablero. |
| `role` | string | El rol de quien llama en la organización; para un token de API, el rol que tiene ahora su creador. `owner`: todos los permisos; `admin`: todos los permisos salvo `ownership.manage`; `operator`: los permisos de un observador, más `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` y `reconciliation.resolve`; `viewer`: todos los permisos que terminan en `.view` salvo `personal.data.view`, `tokens.view` y `security.view`. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Cuerpo, JSON, Credencial, Escritura, Persona, Clave opcional.

**Ejemplo**

```sh
curl -s -X POST -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H 'Content-Type: application/json' "$API/organizations" \
  -d '{"name":"Demo Logistics El Poblado SAS"}'
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000050",
  "name": "Demo Logistics El Poblado SAS",
  "role": "owner",
  "permissions": [
    "organization.view",
    "organization.rename",
    "members.view"
  ],
  "createdAt": "2026-12-02T15:10:35Z"
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/organization.json) las trae enteras.
