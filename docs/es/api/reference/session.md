# Sesión

[English](../../../api/reference/session.md) <!-- source: sha256 5d0cc0a7ab54410c -->

La creación de cuentas de usuario, el inicio y el cierre de sesión en el panel, y su token CSRF.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/auth/csrf`](#get-apiv1authcsrf) | Pone la cookie CSRF |
| [`POST /api/v1/auth/login`](#post-apiv1authlogin) | Inicia la sesión de una persona con su correo electrónico y su contraseña |
| [`POST /api/v1/auth/logout`](#post-apiv1authlogout) | Cierra la sesión de la persona y borra las cookies de la sesión |
| [`POST /api/v1/auth/register`](#post-apiv1authregister) | Registra a una persona con su primera organización e inicia su sesión |
| [`GET /api/v1/auth/settings`](#get-apiv1authsettings) | Da los límites de la contraseña y si pueden existir cuentas de usuario de ejemplo |
| [`GET /api/v1/me`](#get-apiv1me) | Describe a la persona con sesión iniciada y las organizaciones a las que pertenece |
| [`PUT /api/v1/me/password`](#put-apiv1mepassword) | Cambia la contraseña propia de la persona con sesión iniciada |

## `GET /api/v1/auth/csrf`

**Pone la cookie CSRF**

Pone la cookie CSRF cuando la solicitud no trae ninguna, y deja como está la que trae. Responde 204 sin cuerpo.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| ninguno; ninguna credencial | no se lee | ninguno |

**Respuesta** (`204`)

Sin cuerpo.

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API.

**Ejemplo**

```sh
curl -s -b jar -c jar "$API/auth/csrf"
```

```http
HTTP/1.1 204
```

## `POST /api/v1/auth/login`

**Inicia la sesión de una persona con su correo electrónico y su contraseña**

Comprueba el correo electrónico y la contraseña, y luego abre una sesión: la respuesta pone su cookie y una cookie CSRF nueva, y termina cualquier sesión que traía la solicitud. La sesión termina 12 horas después del inicio de sesión, o después de 2 horas sin uso, con los valores predeterminados del servidor. Las invitaciones abiertas del correo electrónico se vuelven membresías, y la bitácora de seguridad guarda el inicio de sesión. La respuesta trae a la persona y cada organización a la que pertenece.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| ninguno; ninguna credencial | no se lee | ninguno |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `email` | string, obligatorio | El correo electrónico con el que se registró la persona, que se compara sin los espacios a su alrededor y en minúsculas; 254 caracteres como mucho. |
| `password` | string, obligatorio | La contraseña de la persona; 1.024 caracteres como mucho. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `organizations` | object[] | Las organizaciones a las que pertenece la persona, por nombre, cada una con su rol y los permisos que este concede; vacío cuando no pertenece a ninguna. |
| `organizations[].createdAt` | string (date-time) | Cuándo se creó la organización. |
| `organizations[].id` | string (uuid) | El identificador de la organización; envíalo en el encabezado `Organization-Id` para actuar sobre la organización. |
| `organizations[].name` | string | El nombre de la organización. |
| `organizations[].permissions` | string[] | Lo que quien llama puede hacer en la organización: para una persona, cada permiso que concede su rol; para un token de API, aquellos de sus alcances que concede el rol de su creador, nunca uno que solo tiene una persona. Los códigos vienen en el orden en que se listan aquí. `organization.view`: ver la organización; `organization.rename`: cambiar su nombre; `members.view`: ver los miembros y sus roles; `members.manage`: invitar miembros, cancelar invitaciones, cambiar roles y quitar miembros; `ownership.manage`: dar el rol de propietario, o cambiar o quitar a un propietario; `accounts.view`: ver el plan de cuentas y las monedas; `accounts.manage`: crear, cambiar de nombre, cerrar y reabrir las cuentas propias de la organización; `wallets.view`: ver las billeteras y sus titulares; `wallets.manage`: crear, cerrar y reabrir billeteras; `personal.data.view`: ver completo el documento de identidad de un comercio en el resumen de retenciones; `entries.view`: ver los asientos contables y los saldos; `entries.record`: registrar asientos contables manuales y reversar asientos; `holds.view`: ver las reservas; `holds.manage`: crear, capturar y liberar reservas; `payments.view`: ver los pagos entrantes, sus asientos y sus devoluciones; `payments.return`: devolver un pago entrante a su pagador; `payments.refund`: reembolsar una parte o todo un pago entrante a su pagador; `payouts.view`: ver las dispersiones, sus lotes y archivos, y las cuentas bancarias a las que van las dispersiones de las billeteras; `payouts.request`: solicitar y cancelar dispersiones, y agregar y desactivar esas cuentas bancarias; `payout.batches.close`: cerrar el lote de dispersiones antes de su corte programado y descargar los archivos de los lotes; `keys.view`: ver las llaves de las billeteras; `keys.manage`: registrar y cancelar llaves y generar sus códigos QR; `pricing.view`: ver la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención, las excepciones de los comercios y sus resúmenes de retenciones; `pricing.manage`: cambiar la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención y las excepciones de los comercios; `webhooks.view`: ver los destinos del webhook, nunca sus secretos, y sus entregas con cada intento; `webhooks.manage`: crear, pausar, reanudar y desactivar destinos del webhook, rotar sus secretos y reenviar entregas; `events.view`: ver la salud del sistema; `reconciliation.view`: ver la conciliación con el riel simulado de pagos inmediatos; `reconciliation.resolve`: proponer el asiento de ajuste de una diferencia, retirar la propuesta propia y leer ahora el buzón del riel; `reconciliation.approve`: aprobar o rechazar el ajuste que propuso otro miembro, lo que registra su asiento cuando se aprueba; `tokens.view`: ver los tokens de API de la organización; `tokens.manage`: crear y revocar tokens de API; `security.view`: leer la bitácora de seguridad; `reports.view`: ver y descargar los reportes: los extractos, el balance de prueba y las liquidaciones de los comercios; `seals.view`: ver los sellos del libro mayor; `seals.manage`: sellar ahora los asientos que esperan y verificar la cadena de sellos; `invariants.view`: ver los resultados de las invariantes y sus fallas; `invariants.evaluate`: evaluar ahora las invariantes; `dashboard.view`: ver el tablero. |
| `organizations[].role` | string | El rol de quien llama en la organización; para un token de API, el rol que tiene ahora su creador. `owner`: todos los permisos; `admin`: todos los permisos salvo `ownership.manage`; `operator`: los permisos de un observador, más `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` y `reconciliation.resolve`; `viewer`: todos los permisos que terminan en `.view` salvo `personal.data.view`, `tokens.view` y `security.view`. |
| `user` | object | La persona con sesión iniciada. |
| `user.displayName` | string | El nombre de la persona, tal como lo dio al crear su cuenta de usuario, sin los espacios a su alrededor. |
| `user.email` | string | El correo electrónico con el que inicia sesión la persona, sin los espacios a su alrededor y en minúsculas. |
| `user.id` | string (uuid) | El identificador del usuario. |

**Errores**

Propios: [`invalid-credentials`](../problems.md#invalid-credentials) (401); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Cuerpo, JSON, Escritura.

**Ejemplo**

```sh
curl -s -X POST -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H 'Content-Type: application/json' "$API/auth/login" \
  -d '{"email":"demo@example.com","password":"password"}'
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "user": {
    "id": "019ac7a0-0000-7000-8000-000000000101",
    "email": "demo@example.com",
    "displayName": "Valentina Restrepo"
  },
  "organizations": [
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

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/session.json) las trae enteras.

## `POST /api/v1/auth/logout`

**Cierra la sesión de la persona y borra las cookies de la sesión**

Termina la sesión que trae la solicitud, si trae una, y borra la cookie de sesión y la cookie CSRF. La bitácora de seguridad guarda el cierre de sesión. Responde 204, también cuando la solicitud no trae ninguna sesión.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| ninguno; ninguna credencial | no se lee | ninguno |

**Respuesta** (`204`)

Sin cuerpo.

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Escritura.

**Ejemplo**

```sh
curl -s -X POST -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" "$API/auth/logout"
```

```http
HTTP/1.1 204
```

## `POST /api/v1/auth/register`

**Registra a una persona con su primera organización e inicia su sesión**

Crea la cuenta de usuario de la persona y una organización nueva de la que es propietaria, con su plan de cuentas inicial; las invitaciones abiertas de su correo electrónico también se vuelven membresías. Luego inicia la sesión de la persona: abre una sesión, pone su cookie y una cookie CSRF nueva, y termina cualquier sesión que traía la solicitud. No se envía nada al correo electrónico para confirmarlo. Responde 201 con la persona y cada organización a la que pertenece.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| ninguno; ninguna credencial | no se lee | ninguno |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `displayName` | string, obligatorio | El nombre de la persona, como lo muestra el panel; 120 caracteres como mucho, y se guarda sin los espacios a su alrededor. |
| `email` | string (email), obligatorio | El correo electrónico con el que la persona iniciará sesión; 254 caracteres como mucho, y se guarda sin los espacios a su alrededor y en minúsculas. Ninguna otra cuenta de usuario puede tenerlo. |
| `organizationName` | string, obligatorio | El nombre de la primera organización de la persona, de la que será propietaria; 120 caracteres como mucho, y se guarda sin los espacios a su alrededor. |
| `password` | string, obligatorio | La contraseña, de 15 a 128 caracteres con los valores predeterminados del servidor, contados como puntos de código Unicode; `GET /api/v1/auth/settings` responde los límites. Se rechaza cuando, sin distinguir mayúsculas de minúsculas y sin contar los espacios a su alrededor, es una contraseña común, un fragmento escrito una y otra vez (una contraseña común o hasta cuatro caracteres), el correo electrónico o su parte antes de la @, el nombre dado, o `payments-ledger` o `paymentsledger`. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `organizations` | object[] | Las organizaciones a las que pertenece la persona, por nombre, cada una con su rol y los permisos que este concede; vacío cuando no pertenece a ninguna. |
| `organizations[].createdAt` | string (date-time) | Cuándo se creó la organización. |
| `organizations[].id` | string (uuid) | El identificador de la organización; envíalo en el encabezado `Organization-Id` para actuar sobre la organización. |
| `organizations[].name` | string | El nombre de la organización. |
| `organizations[].permissions` | string[] | Lo que quien llama puede hacer en la organización: para una persona, cada permiso que concede su rol; para un token de API, aquellos de sus alcances que concede el rol de su creador, nunca uno que solo tiene una persona. Los códigos vienen en el orden en que se listan aquí. `organization.view`: ver la organización; `organization.rename`: cambiar su nombre; `members.view`: ver los miembros y sus roles; `members.manage`: invitar miembros, cancelar invitaciones, cambiar roles y quitar miembros; `ownership.manage`: dar el rol de propietario, o cambiar o quitar a un propietario; `accounts.view`: ver el plan de cuentas y las monedas; `accounts.manage`: crear, cambiar de nombre, cerrar y reabrir las cuentas propias de la organización; `wallets.view`: ver las billeteras y sus titulares; `wallets.manage`: crear, cerrar y reabrir billeteras; `personal.data.view`: ver completo el documento de identidad de un comercio en el resumen de retenciones; `entries.view`: ver los asientos contables y los saldos; `entries.record`: registrar asientos contables manuales y reversar asientos; `holds.view`: ver las reservas; `holds.manage`: crear, capturar y liberar reservas; `payments.view`: ver los pagos entrantes, sus asientos y sus devoluciones; `payments.return`: devolver un pago entrante a su pagador; `payments.refund`: reembolsar una parte o todo un pago entrante a su pagador; `payouts.view`: ver las dispersiones, sus lotes y archivos, y las cuentas bancarias a las que van las dispersiones de las billeteras; `payouts.request`: solicitar y cancelar dispersiones, y agregar y desactivar esas cuentas bancarias; `payout.batches.close`: cerrar el lote de dispersiones antes de su corte programado y descargar los archivos de los lotes; `keys.view`: ver las llaves de las billeteras; `keys.manage`: registrar y cancelar llaves y generar sus códigos QR; `pricing.view`: ver la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención, las excepciones de los comercios y sus resúmenes de retenciones; `pricing.manage`: cambiar la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención y las excepciones de los comercios; `webhooks.view`: ver los destinos del webhook, nunca sus secretos, y sus entregas con cada intento; `webhooks.manage`: crear, pausar, reanudar y desactivar destinos del webhook, rotar sus secretos y reenviar entregas; `events.view`: ver la salud del sistema; `reconciliation.view`: ver la conciliación con el riel simulado de pagos inmediatos; `reconciliation.resolve`: proponer el asiento de ajuste de una diferencia, retirar la propuesta propia y leer ahora el buzón del riel; `reconciliation.approve`: aprobar o rechazar el ajuste que propuso otro miembro, lo que registra su asiento cuando se aprueba; `tokens.view`: ver los tokens de API de la organización; `tokens.manage`: crear y revocar tokens de API; `security.view`: leer la bitácora de seguridad; `reports.view`: ver y descargar los reportes: los extractos, el balance de prueba y las liquidaciones de los comercios; `seals.view`: ver los sellos del libro mayor; `seals.manage`: sellar ahora los asientos que esperan y verificar la cadena de sellos; `invariants.view`: ver los resultados de las invariantes y sus fallas; `invariants.evaluate`: evaluar ahora las invariantes; `dashboard.view`: ver el tablero. |
| `organizations[].role` | string | El rol de quien llama en la organización; para un token de API, el rol que tiene ahora su creador. `owner`: todos los permisos; `admin`: todos los permisos salvo `ownership.manage`; `operator`: los permisos de un observador, más `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` y `reconciliation.resolve`; `viewer`: todos los permisos que terminan en `.view` salvo `personal.data.view`, `tokens.view` y `security.view`. |
| `user` | object | La persona con sesión iniciada. |
| `user.displayName` | string | El nombre de la persona, tal como lo dio al crear su cuenta de usuario, sin los espacios a su alrededor. |
| `user.email` | string | El correo electrónico con el que inicia sesión la persona, sin los espacios a su alrededor y en minúsculas. |
| `user.id` | string (uuid) | El identificador del usuario. |

**Errores**

Propios: [`email-already-registered`](../problems.md#email-already-registered) (409), [`password-too-long`](../problems.md#password-too-long) (400), [`password-too-short`](../problems.md#password-too-short) (400), [`password-too-common`](../problems.md#password-too-common) (400); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Cuerpo, JSON, Escritura.

**Ejemplo**

```sh
curl -s -X POST -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H 'Content-Type: application/json' "$API/auth/register" \
  --data-binary @- <<'JSON'
{
  "displayName": "Sebastián Arango",
  "email": "sebastian.arango@example.com",
  "organizationName": "Tienda Demo Robledo SAS",
  "password": "an example passphrase from Medellín"
}
JSON
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "user": {
    "id": "019ae000-0000-7000-8000-000000000161",
    "email": "sebastian.arango@example.com",
    "displayName": "Sebastián Arango"
  },
  "organizations": [
    {
      "id": "019ae000-0000-7000-8000-000000000162",
      "name": "Tienda Demo Robledo SAS",
      "role": "owner",
      "permissions": [
        "organization.view",
        "organization.rename",
        "members.view"
      ],
      "createdAt": "2026-12-02T15:10:20Z"
    }
  ]
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/session.json) las trae enteras.

## `GET /api/v1/auth/settings`

**Da los límites de la contraseña y si pueden existir cuentas de usuario de ejemplo**

Responde lo que muestra el panel antes de que alguien inicie sesión: lo más corta y lo más larga que puede ser una contraseña nueva, y si la API corre como una pila local, donde pueden existir las cuentas de usuario de ejemplo de la demostración. La creación de una cuenta de usuario y el cambio de contraseña aplican estos límites.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| ninguno; ninguna credencial | no se lee | ninguno |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `passwordMaxLength` | integer (int32) | La mayor cantidad de caracteres que puede tener una contraseña nueva, contados como puntos de código Unicode: 128 con los valores predeterminados del servidor. |
| `passwordMinLength` | integer (int32) | La menor cantidad de caracteres que puede tener una contraseña nueva, contados como puntos de código Unicode: 15 con los valores predeterminados del servidor. |
| `sampleAccounts` | boolean | True cuando la API corre como una pila local, donde pueden existir las cuentas de usuario de ejemplo de la demostración, cuya contraseña está publicada; si no, false. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API.

**Ejemplo**

```sh
curl -s -b jar -c jar "$API/auth/settings"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "passwordMinLength": 15,
  "passwordMaxLength": 128,
  "sampleAccounts": true
}
```

## `GET /api/v1/me`

**Describe a la persona con sesión iniciada y las organizaciones a las que pertenece**

Responde la persona con sesión iniciada y cada organización a la que pertenece, con su rol y los permisos que ese rol concede en cada una. Las invitaciones abiertas de su correo electrónico se vuelven membresías primero, y la bitácora de seguridad guarda cada aceptación.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| ninguno; solo una sesión | no se lee | ninguno |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `organizations` | object[] | Las organizaciones a las que pertenece la persona, por nombre, cada una con su rol y los permisos que este concede; vacío cuando no pertenece a ninguna. |
| `organizations[].createdAt` | string (date-time) | Cuándo se creó la organización. |
| `organizations[].id` | string (uuid) | El identificador de la organización; envíalo en el encabezado `Organization-Id` para actuar sobre la organización. |
| `organizations[].name` | string | El nombre de la organización. |
| `organizations[].permissions` | string[] | Lo que quien llama puede hacer en la organización: para una persona, cada permiso que concede su rol; para un token de API, aquellos de sus alcances que concede el rol de su creador, nunca uno que solo tiene una persona. Los códigos vienen en el orden en que se listan aquí. `organization.view`: ver la organización; `organization.rename`: cambiar su nombre; `members.view`: ver los miembros y sus roles; `members.manage`: invitar miembros, cancelar invitaciones, cambiar roles y quitar miembros; `ownership.manage`: dar el rol de propietario, o cambiar o quitar a un propietario; `accounts.view`: ver el plan de cuentas y las monedas; `accounts.manage`: crear, cambiar de nombre, cerrar y reabrir las cuentas propias de la organización; `wallets.view`: ver las billeteras y sus titulares; `wallets.manage`: crear, cerrar y reabrir billeteras; `personal.data.view`: ver completo el documento de identidad de un comercio en el resumen de retenciones; `entries.view`: ver los asientos contables y los saldos; `entries.record`: registrar asientos contables manuales y reversar asientos; `holds.view`: ver las reservas; `holds.manage`: crear, capturar y liberar reservas; `payments.view`: ver los pagos entrantes, sus asientos y sus devoluciones; `payments.return`: devolver un pago entrante a su pagador; `payments.refund`: reembolsar una parte o todo un pago entrante a su pagador; `payouts.view`: ver las dispersiones, sus lotes y archivos, y las cuentas bancarias a las que van las dispersiones de las billeteras; `payouts.request`: solicitar y cancelar dispersiones, y agregar y desactivar esas cuentas bancarias; `payout.batches.close`: cerrar el lote de dispersiones antes de su corte programado y descargar los archivos de los lotes; `keys.view`: ver las llaves de las billeteras; `keys.manage`: registrar y cancelar llaves y generar sus códigos QR; `pricing.view`: ver la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención, las excepciones de los comercios y sus resúmenes de retenciones; `pricing.manage`: cambiar la comisión y su IVA, las reglas de retención, el plazo de liberación, los datos del agente de retención y las excepciones de los comercios; `webhooks.view`: ver los destinos del webhook, nunca sus secretos, y sus entregas con cada intento; `webhooks.manage`: crear, pausar, reanudar y desactivar destinos del webhook, rotar sus secretos y reenviar entregas; `events.view`: ver la salud del sistema; `reconciliation.view`: ver la conciliación con el riel simulado de pagos inmediatos; `reconciliation.resolve`: proponer el asiento de ajuste de una diferencia, retirar la propuesta propia y leer ahora el buzón del riel; `reconciliation.approve`: aprobar o rechazar el ajuste que propuso otro miembro, lo que registra su asiento cuando se aprueba; `tokens.view`: ver los tokens de API de la organización; `tokens.manage`: crear y revocar tokens de API; `security.view`: leer la bitácora de seguridad; `reports.view`: ver y descargar los reportes: los extractos, el balance de prueba y las liquidaciones de los comercios; `seals.view`: ver los sellos del libro mayor; `seals.manage`: sellar ahora los asientos que esperan y verificar la cadena de sellos; `invariants.view`: ver los resultados de las invariantes y sus fallas; `invariants.evaluate`: evaluar ahora las invariantes; `dashboard.view`: ver el tablero. |
| `organizations[].role` | string | El rol de quien llama en la organización; para un token de API, el rol que tiene ahora su creador. `owner`: todos los permisos; `admin`: todos los permisos salvo `ownership.manage`; `operator`: los permisos de un observador, más `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` y `reconciliation.resolve`; `viewer`: todos los permisos que terminan en `.view` salvo `personal.data.view`, `tokens.view` y `security.view`. |
| `user` | object | La persona con sesión iniciada. |
| `user.displayName` | string | El nombre de la persona, tal como lo dio al crear su cuenta de usuario, sin los espacios a su alrededor. |
| `user.email` | string | El correo electrónico con el que inicia sesión la persona, sin los espacios a su alrededor y en minúsculas. |
| `user.id` | string (uuid) | El identificador del usuario. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Persona.

**Ejemplo**

```sh
curl -s -b jar -c jar "$API/me"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "user": {
    "id": "019ac7a0-0000-7000-8000-000000000101",
    "email": "demo@example.com",
    "displayName": "Valentina Restrepo"
  },
  "organizations": [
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

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/session.json) las trae enteras.

## `PUT /api/v1/me/password`

**Cambia la contraseña propia de la persona con sesión iniciada**

Comprueba la contraseña actual de la persona con sesión iniciada, y luego la reemplaza por la nueva, que sigue las reglas de la creación de una cuenta de usuario. Cada una de las otras sesiones de la persona termina, y la que hizo el cambio continúa. Una contraseña actual equivocada cuenta como un inicio de sesión fallido de la cuenta de usuario y de la dirección IP de donde vino. La bitácora de seguridad guarda el cambio, o la falla. Responde 204.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| ninguno; solo una sesión | no se lee | ninguno |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `currentPassword` | string, obligatorio | La contraseña actual de la persona; 1.024 caracteres como mucho. |
| `newPassword` | string, obligatorio | La contraseña nueva, con las reglas de la creación de una cuenta de usuario: de 15 a 128 caracteres con los valores predeterminados del servidor, contados como puntos de código Unicode. Se rechaza cuando, sin distinguir mayúsculas de minúsculas y sin contar los espacios a su alrededor, es una contraseña común, un fragmento escrito una y otra vez (una contraseña común o hasta cuatro caracteres), el correo electrónico de la persona o su parte antes de la @, su nombre, o `payments-ledger` o `paymentsledger`. |

**Respuesta** (`204`)

Sin cuerpo.

**Errores**

Propios: [`sample-account`](../problems.md#sample-account) (403), [`current-password-incorrect`](../problems.md#current-password-incorrect) (403), [`password-too-long`](../problems.md#password-too-long) (400), [`password-too-short`](../problems.md#password-too-short) (400), [`password-too-common`](../problems.md#password-too-common) (400); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Cuerpo, JSON, Credencial, Escritura, Persona.

**Ejemplo**

```sh
curl -s -X PUT -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H 'Content-Type: application/json' "$API/me/password" \
  --data-binary @- <<'JSON'
{
  "currentPassword": "an example passphrase from Medellín",
  "newPassword": "another example passphrase from Laureles"
}
JSON
```

```http
HTTP/1.1 204
```
