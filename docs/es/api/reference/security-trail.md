# Bitácora de seguridad

[English](../../../api/reference/security-trail.md) <!-- source: sha256 5abb07c8af57dd3f -->

Inicios de sesión, esperas, cierres de sesión, tokens, invitaciones, roles y decisiones: quién, cuándo, desde dónde.

| Operación | Resumen |
| --- | --- |
| [`GET /api/v1/organization/security-events`](#get-apiv1organizationsecurity-events) | Lista los eventos de seguridad de la organización |

## `GET /api/v1/organization/security-events`

**Lista los eventos de seguridad de la organización**

Responde la bitácora de seguridad de la organización, primero lo más reciente: los inicios de sesión y sus fallas, las esperas que impusieron las fallas, los cierres de sesión, los cambios de contraseña y sus fallas, los tokens de API creados y revocados, las invitaciones, los cambios de rol, los miembros quitados y las decisiones sobre ajustes. Un evento sobre la propia cuenta de usuario de una persona aparece en cada organización a la que pertenece en ese momento. Un inicio de sesión fallido con un correo electrónico que nadie registró, y una espera impuesta a la creación de cuentas de usuario, no pertenecen a ninguna organización y nunca aparecen. Ninguna fila de la bitácora cambia ni desaparece nunca.

| Permiso | Idempotency-Key | Páginas |
| --- | --- | --- |
| `security.view`; solo una sesión | no se lee | por cursor |

**Parámetros**

| Nombre | En | Tipo | Descripción |
| --- | --- | --- | --- |
| `cursor` | consulta | string | El `nextCursor` de la página anterior; se omite para la primera página. |
| `limit` | consulta | integer (int32) | El tamaño de la página, de 1 a 200; 50 si se omite. |
| `Organization-Id` | encabezado | string (uuid) | La organización sobre la que actúa la solicitud. Se exige con una sesión, cuyo miembro debe pertenecer a ella; con un token de API se puede omitir, y cualquier organización distinta de la del propio token se responde con 404 organization-not-found. |

**Respuesta** (`200`, `application/json`)

| Campo | Tipo | Descripción |
| --- | --- | --- |
| `items` | object[] | Los eventos de seguridad de la página, primero el más reciente. |
| `items[].actorId` | string (uuid) | Quién actuó, del tipo que nombra `actorKind`. Null en `sign_in_failed`, `sign_in_wait_imposed` y `registration_wait_imposed`. |
| `items[].actorKind` | string | El tipo de actor que es `actorId`; null cuando `actorId` es null. `person`: una persona con una sesión iniciada; `token`: un token de API de la organización; `system`: el propio sistema, para lo que no hace ninguna persona ni ningún token. En esta bitácora siempre es `person` cuando tiene valor: solo las personas hacen lo que registra la bitácora. |
| `items[].address` | string | La dirección IP de donde vino la solicitud, tal como la resuelve la API: una dirección que reenvía un proxy cuenta solo cuando ese proxy es de confianza. Null para una fila escrita fuera de una solicitud. |
| `items[].id` | string (uuid) | El identificador del evento de seguridad. |
| `items[].kind` | string | Qué pasó. `signed_in`: una persona inició sesión, incluido el primer inicio de sesión al crear una cuenta de usuario; `sign_in_failed`: falló un inicio de sesión con el correo electrónico de la persona de `userId`; `sign_in_wait_imposed`: un inicio de sesión fallido o una contraseña actual equivocada impuso una espera a la cuenta de usuario o a la dirección IP de donde vino; `registration_wait_imposed`: las creaciones de cuentas de usuario desde una dirección IP le impusieron una espera a esa dirección, una fila de ninguna organización que esta bitácora nunca muestra; `signed_out`: una persona cerró sesión; `password_changed`: una persona cambió su propia contraseña, y sus otras sesiones terminaron; `password_change_failed`: una persona dio una contraseña actual equivocada, y su contraseña no cambió; `token_created`: un miembro creó un token de API; `token_revoked`: se revocó un token de API, por un miembro o al quitar a su creador; `member_invited`: un miembro invitó un correo electrónico con un rol; `invitation_cancelled`: un miembro canceló una invitación abierta; `invitation_accepted`: una persona aceptó una invitación y se volvió miembro; `role_changed`: cambió el rol de un miembro; `member_removed`: se quitó a un miembro de la organización; `adjustment_approved`: una persona aprobó un ajuste propuesto, con lo que se registró su asiento; `adjustment_rejected`: una persona rechazó un ajuste propuesto. |
| `items[].occurredAt` | string (date-time) | Cuándo ocurrió el evento, con precisión de milisegundos. |
| `items[].previousRole` | string | El rol que tenía antes: en `role_changed` y `member_removed`; null en cualquier otro tipo. `owner`: todos los permisos; `admin`: todos los permisos salvo `ownership.manage`; `operator`: los permisos de un observador, más `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` y `reconciliation.resolve`; `viewer`: todos los permisos que terminan en `.view` salvo `personal.data.view`, `tokens.view` y `security.view`. |
| `items[].role` | string | El rol dado: el de la invitación en `member_invited`, `invitation_cancelled` y `invitation_accepted`, el nuevo en `role_changed`; null en cualquier otro tipo. `owner`: todos los permisos; `admin`: todos los permisos salvo `ownership.manage`; `operator`: los permisos de un observador, más `wallets.manage`, `payments.refund`, `payouts.request`, `keys.manage` y `reconciliation.resolve`; `viewer`: todos los permisos que terminan en `.view` salvo `personal.data.view`, `tokens.view` y `security.view`. |
| `items[].subjectId` | string (uuid) | Aquello de lo que trata el evento, además de una persona: el token de API en `token_created` y `token_revoked`, la invitación en `member_invited`, `invitation_cancelled` y `invitation_accepted`, el ajuste en `adjustment_approved` y `adjustment_rejected`; null en cualquier otro tipo. |
| `items[].userId` | string (uuid) | La persona de cuya cuenta de usuario o membresía trata el evento; null en `token_created`, `token_revoked`, `member_invited`, `invitation_cancelled`, `adjustment_approved` y `adjustment_rejected`. |
| `items[].waitSeconds` | integer (int32) | La espera impuesta, en segundos enteros redondeados hacia arriba, al menos 1. Null en todos los tipos salvo `sign_in_wait_imposed` y `registration_wait_imposed`. |
| `nextCursor` | string | El cursor de la página siguiente, que se envía de vuelta como `cursor`; null en la última página. |

**Errores**

Ninguno propio; y [los comunes](README.md#errores-comunes-a-un-tipo-de-operación) de sus tipos: Toda, API, Parámetros, Credencial, Permiso, Organización.

**Ejemplo**

```sh
curl -s -b jar -c jar -H "Organization-Id: $ORG" "$API/organization/security-events?limit=2"
```

```http
HTTP/1.1 200
Content-Type: application/json

{
  "items": [
    {
      "id": "019ae000-0000-7000-8000-000000000159",
      "kind": "member_removed",
      "occurredAt": "2026-12-02T15:11:40Z",
      "actorId": "019ac7a0-0000-7000-8000-000000000101",
      "actorKind": "person",
      "userId": "019ac7a0-0000-7000-8000-000000000104",
      "subjectId": null,
      "role": null,
      "previousRole": "operator",
      "waitSeconds": null,
      "address": "172.25.0.11"
    },
    {
      "id": "019ae000-0000-7000-8000-000000000160",
      "kind": "role_changed",
      "occurredAt": "2026-12-02T15:11:35Z",
      "actorId": "019ac7a0-0000-7000-8000-000000000101",
      "actorKind": "person",
      "userId": "019ac7a0-0000-7000-8000-000000000104",
      "subjectId": null,
      "role": "operator",
      "previousRole": "viewer",
      "waitSeconds": null,
      "address": "172.25.0.11"
    }
  ],
  "nextCursor": "EXAMPLE-cursor-9"
}
```
