# Miembros

[English](../../../api/reference/members.md) <!-- source: sha256 2d21adb07e673c90 -->

Los miembros de la organización, sus roles y las invitaciones que los convierten en miembros.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/organization/invitations`](#get-apiv1organizationinvitations) | Lista las invitaciones abiertas de la organización |
| [`POST /api/v1/organization/invitations`](#post-apiv1organizationinvitations) | Invita a una dirección de correo electrónico a la organización con un rol |
| [`DELETE /api/v1/organization/invitations/{invitationId}`](#delete-apiv1organizationinvitationsinvitationid) | Cancela una invitación abierta |
| [`GET /api/v1/organization/members`](#get-apiv1organizationmembers) | Lista los miembros de la organización y sus roles |
| [`PATCH /api/v1/organization/members/{userId}`](#patch-apiv1organizationmembersuserid) | Cambia el rol de un miembro |
| [`DELETE /api/v1/organization/members/{userId}`](#delete-apiv1organizationmembersuserid) | Quita a un miembro de la organización |

## `GET /api/v1/organization/invitations`

**Lista las invitaciones abiertas de la organización**

Responde con las invitaciones abiertas de la organización, las que no se han aceptado ni cancelado, primero las más recientes.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `members.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Los elementos, en el orden que da la descripción de la operación. |
| `items[].email` | string | La dirección de correo electrónico invitada, sin espacios en los extremos y en minúsculas. |
| `items[].id` | string (uuid) | El identificador de la invitación. |
| `items[].invitedAt` | string (date-time) | Cuándo se creó la invitación. |
| `items[].invitedBy` | string (uuid) | El identificador de usuario de la persona que creó la invitación. |
| `items[].role` | string | El rol que tendrá la persona cuando la invitación se convierta en una membresía. `owner`: todos los permisos; `admin`: todos los permisos salvo `ownership.manage`; `operator`: los permisos de un observador, más `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` y `reconciliation.resolve`; `viewer`: todos los permisos que terminan en `.view` salvo `personal.data.view`, `tokens.view` y `security.view`. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/organization/invitations"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000049",
      "email": "santiago.uribe@example.com",
      "role": "viewer",
      "invitedBy": "019ac7a0-0000-7000-8000-000000000101",
      "invitedAt": "2026-12-02T15:11:20Z"
    }
  ]
}
```

## `POST /api/v1/organization/invitations`

**Invita a una dirección de correo electrónico a la organización con un rol**

Invita a una dirección de correo electrónico a la organización con un rol. La invitación se convierte en una membresía cuando la persona con esa dirección se registra, inicia sesión o llama a GET /api/v1/me; no se envía nada a la dirección. La respuesta es la misma, se haya registrado o no alguien con ella. La bitácora de seguridad guarda la invitación. Responde 201 con la invitación.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `members.manage`; solo una sesión | opcional | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |
| `Idempotency-Key` | encabezado | string | Una clave que elige el programa cliente para esta sola operación (de 8 a 128 letras, dígitos, puntos, guiones bajos, dos puntos o guiones; lo usual es un UUID aleatorio), tal cual o como una cadena de Structured Field. Una clave se guarda durante 24 horas, en la organización (o, cuando la solicitud crea una organización, para la persona): si el mismo que llama envía otra vez la misma operación con el mismo cuerpo, recibe la primera respuesta, sin un secreto que se mostró una sola vez, y no se ejecuta nada; cualquier otra solicitud con la clave, de otro que llama, a otra operación o con otro cuerpo, se responde con 422 idempotency-key-reused. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `email` | string (email), obligatorio | La dirección de correo electrónico que se invita; de 254 caracteres como mucho, que se guarda sin espacios en los extremos y en minúsculas. |
| `role` | string, obligatorio | El rol que tendrá la persona cuando la invitación se convierta en una membresía. `owner`: todos los permisos; `admin`: todos los permisos salvo `ownership.manage`; `operator`: los permisos de un observador, más `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` y `reconciliation.resolve`; `viewer`: todos los permisos que terminan en `.view` salvo `personal.data.view`, `tokens.view` y `security.view`. |

**Respuesta** (`201`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `email` | string | La dirección de correo electrónico invitada, sin espacios en los extremos y en minúsculas. |
| `id` | string (uuid) | El identificador de la invitación. |
| `invitedAt` | string (date-time) | Cuándo se creó la invitación. |
| `invitedBy` | string (uuid) | El identificador de usuario de la persona que creó la invitación. |
| `role` | string | El rol que tendrá la persona cuando la invitación se convierta en una membresía. `owner`: todos los permisos; `admin`: todos los permisos salvo `ownership.manage`; `operator`: los permisos de un observador, más `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` y `reconciliation.resolve`; `viewer`: todos los permisos que terminan en `.view` salvo `personal.data.view`, `tokens.view` y `security.view`. |

**Errores**

Propios: [`already-a-member`](../problems.md#already-a-member) (409), [`already-invited`](../problems.md#already-invited) (409); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización, Clave opcional.

**Ejemplo**

```sh
curl -s -X POST -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H "Organization-Id: $ORG" -H 'Content-Type: application/json' "$API/organization/invitations" \
  -d '{"email":"santiago.uribe@example.com","role":"viewer"}'
```

```http
HTTP/1.1 201
Content-Type: application/json

{
  "id": "019ae000-0000-7000-8000-000000000049",
  "email": "santiago.uribe@example.com",
  "role": "viewer",
  "invitedBy": "019ac7a0-0000-7000-8000-000000000101",
  "invitedAt": "2026-12-02T15:11:20Z"
}
```

## `DELETE /api/v1/organization/invitations/{invitationId}`

**Cancela una invitación abierta**

Cancela una invitación abierta, para que nunca se convierta en una membresía. La bitácora de seguridad guarda la cancelación. Responde 204.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `members.manage`; solo una sesión | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `invitationId` | ruta | string (uuid), obligatorio | El identificador de la invitación. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`204`)

Sin cuerpo.

**Errores**

Propios: [`invitation-not-found`](../problems.md#invitation-not-found) (404); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

```sh
curl -s -X DELETE -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H "Organization-Id: $ORG" "$API/organization/invitations/019ae000-0000-7000-8000-000000000049"
```

```http
HTTP/1.1 204
```

## `GET /api/v1/organization/members`

**Lista los miembros de la organización y sus roles**

Responde con los miembros de la organización y sus roles, en el orden en que entraron, primero el más antiguo, y luego por dirección de correo electrónico.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `members.view`; una sesión o un token de API | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Los elementos, en el orden que da la descripción de la operación. |
| `items[].displayName` | string | El nombre del miembro, tal como lo dio al registrarse, sin los espacios de alrededor. |
| `items[].email` | string | La dirección de correo electrónico del miembro, sin espacios en los extremos y en minúsculas. |
| `items[].joinedAt` | string (date-time) | Cuándo la persona se volvió miembro: cuando creó la organización, o cuando su invitación se convirtió en una membresía. |
| `items[].role` | string | El rol del miembro en la organización. `owner`: todos los permisos; `admin`: todos los permisos salvo `ownership.manage`; `operator`: los permisos de un observador, más `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` y `reconciliation.resolve`; `viewer`: todos los permisos que terminan en `.view` salvo `personal.data.view`, `tokens.view` y `security.view`. |
| `items[].userId` | string (uuid) | El identificador de usuario del miembro. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -H "Authorization: Bearer $TOKEN" "$API/organization/members"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "userId": "019ac7a0-0000-7000-8000-000000000101",
      "email": "demo@example.com",
      "displayName": "Valentina Restrepo",
      "role": "owner",
      "joinedAt": "2026-12-02T15:05:00Z"
    },
    {
      "userId": "019ac7a0-0000-7000-8000-000000000103",
      "email": "operator@example.com",
      "displayName": "Daniela Arango",
      "role": "operator",
      "joinedAt": "2026-12-02T15:05:00Z"
    },
    {
      "userId": "019ac7a0-0000-7000-8000-000000000102",
      "email": "admin@example.com",
      "displayName": "Santiago Ochoa",
      "role": "admin",
      "joinedAt": "2026-12-02T15:05:00Z"
    }
  ]
}
```

Aquí sus listas se cortan en sus primeros 3 elementos; [el archivo del ejemplo](../../../api/examples/members.json) las trae enteras.

## `PATCH /api/v1/organization/members/{userId}`

**Cambia el rol de un miembro**

Le da otro rol a un miembro y responde con el miembro. Darle el rol que ya tiene no cambia nada. La bitácora de seguridad guarda cada cambio. Los tokens de API que creó el miembro conservan sus alcances, pero desde entonces actúan dentro del rol nuevo.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `members.manage`; solo una sesión | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `userId` | ruta | string (uuid), obligatorio | El identificador de usuario del miembro. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Cuerpo de la solicitud** (`application/json`, obligatorio)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `role` | string, obligatorio | El rol que tendrá el miembro desde ahora. `owner`: todos los permisos; `admin`: todos los permisos salvo `ownership.manage`; `operator`: los permisos de un observador, más `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` y `reconciliation.resolve`; `viewer`: todos los permisos que terminan en `.view` salvo `personal.data.view`, `tokens.view` y `security.view`. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `displayName` | string | El nombre del miembro, tal como lo dio al registrarse, sin los espacios de alrededor. |
| `email` | string | La dirección de correo electrónico del miembro, sin espacios en los extremos y en minúsculas. |
| `joinedAt` | string (date-time) | Cuándo la persona se volvió miembro: cuando creó la organización, o cuando su invitación se convirtió en una membresía. |
| `role` | string | El rol del miembro en la organización. `owner`: todos los permisos; `admin`: todos los permisos salvo `ownership.manage`; `operator`: los permisos de un observador, más `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` y `reconciliation.resolve`; `viewer`: todos los permisos que terminan en `.view` salvo `personal.data.view`, `tokens.view` y `security.view`. |
| `userId` | string (uuid) | El identificador de usuario del miembro. |

**Errores**

Propios: [`member-not-found`](../problems.md#member-not-found) (404), [`last-owner`](../problems.md#last-owner) (409); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Cuerpo, JSON, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

```sh
curl -s -X PATCH -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H "Organization-Id: $ORG" -H 'Content-Type: application/json' "$API/organization/members/019ac7a0-0000-7000-8000-000000000104" \
  -d '{"role":"operator"}'
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "userId": "019ac7a0-0000-7000-8000-000000000104",
  "email": "viewer@example.com",
  "displayName": "Mateo Zuluaga",
  "role": "operator",
  "joinedAt": "2026-12-02T15:11:10Z"
}
```

## `DELETE /api/v1/organization/members/{userId}`

**Quita a un miembro de la organización**

Quita a un miembro de la organización y revoca cada token de API que creó en ella. La bitácora de seguridad guarda el retiro y cada token revocado. La cuenta de usuario de la persona se conserva, y también sus otras membresías. Responde 204.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `members.manage`; solo una sesión | no se lee | ninguno |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `userId` | ruta | string (uuid), obligatorio | El identificador de usuario del miembro. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`204`)

Sin cuerpo.

**Errores**

Propios: [`member-not-found`](../problems.md#member-not-found) (404), [`last-owner`](../problems.md#last-owner) (409); y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Escritura, Permiso, Organización.

**Ejemplo**

```sh
curl -s -X DELETE -b jar -c jar -H "X-XSRF-TOKEN: $(awk '$6 ~ /XSRF-TOKEN$/ {print $7}' jar)" -H "Organization-Id: $ORG" "$API/organization/members/019ac7a0-0000-7000-8000-000000000104"
```

```http
HTTP/1.1 204
```
