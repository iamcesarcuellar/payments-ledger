# 101. Tokens de API: un secreto que se guarda como su SHA-256, con alcances, no un estándar de autorización

[English](../../adr/0101-api-tokens-with-a-fingerprint-and-scopes.md) <!-- source: sha256 a431c06717b48ffb -->

- Estado: aceptada; modificada por [ADR 161](0161-requests-are-counted-per-credential-and-per-address.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Hasta ahora, solo una persona con una sesión usaba la API. Un sistema de una organización
(su área de operaciones, un script) debe usar la misma API sin la sesión de una persona,
limitado a lo que necesita, y la organización debe poder ver y detener lo que entregó.
Los secretos no deben quedar en la base de datos en una forma que se pueda volver a usar.

## Opciones consideradas

1. Un estándar de autorización con un servidor de autorización, inscripción de programas cliente, tokens de acceso
   firmados que vencen en minutos y su renovación.
2. Tokens firmados y autocontenidos (lo que afirma el token va dentro de él, y una clave lo comprueba),
   revocados con una lista.
3. Una credencial de portador propia de este producto: un secreto aleatorio, que se guarda como su SHA-256, que se
   busca en cada solicitud, con alcances que son permisos de la tabla que ya existe.

## Decisión

Opción 3. Un token pertenece a una organización y lleva un nombre, sus alcances y un vencimiento opcional
(al menos un minuto, como mucho `ledger.identity.tokens.max-lifetime`, 366 días); recuerda quién lo creó y cuándo,
y se revoca, nunca se borra (la base de datos rechaza un borrado, y solo deja cambiar el último uso y la
revocación, y la revocación, una vez).

- **El secreto** es `plt_` seguido de 32 bytes aleatorios en Base64 seguro para URL (43 caracteres).
  Se muestra una vez, en la respuesta que crea el token; una repetición de esa creación
  con el mismo Idempotency-Key responde sin él (ADR 86). La base de datos guarda su SHA-256 (único) y sus primeros
  12 caracteres, para distinguir los tokens en una lista.
- **Por qué basta un hash rápido.** Un hash lento y con sal protege las contraseñas,
  que eligen las personas y que se adivinan con diccionarios. Un secreto de 256 bits aleatorios
  no se puede adivinar: una copia de la tabla da resúmenes SHA-256 cuyas preimágenes son tan difíciles de hallar
  como los propios secretos. Un hash rápido permite resolver cada solicitud con una sola búsqueda por índice.
- **Autenticación.** `Authorization: Bearer plt_...`. Una solicitud con ese encabezado
  se autentica solo con el token; una cookie de sesión que venga con ella se ignora,
  así que la solicitud no necesita un token CSRF. Un token desconocido, revocado, vencido o mal formado,
  o uno cuyo creador ya no es miembro, recibe 401 `token-invalid`, igual para cada motivo;
  el motivo solo se cuenta (`ledger.identity.tokens.rejected`). Cada 401 nombra el esquema Bearer en
  `WWW-Authenticate`.
- **Alcances y límites.** Un token actúa solo dentro de su organización (el encabezado `Organization-Id` se puede
  omitir; cualquier otra organización da 404, como para quien no es miembro).
  Puede hacer lo que incluyan sus alcances y conceda ahora el rol de su creador:
  un creador que pierde un permiso se lo quita a sus tokens, y a un miembro al que se quita de la organización
  se le revocan sus tokens en la misma transacción.
  Su creador solo da alcances que tiene (403 `token-scope-not-held`).
- **El último uso**, sin escribir en cada solicitud: cada instancia lo escribe como mucho una vez por
  `touch-interval` (un minuto) por token; primero lo recuerda en memoria, y luego lo escribe con una actualización
  que solo lo hace avanzar.
- **Gestión**, bajo `/api/v1/organization/tokens`: crear, listar, ver, revocar y listar los alcances
  que puede tener un token, a cargo de un propietario o un administrador en persona (ADR 102).

## Consecuencias

- Un sistema usa la única API (no hay un segundo conjunto de rutas), con, como mucho, lo que necesita;
  revocar un token lo detiene de inmediato.
- La base de datos nunca tiene un secreto que se pueda usar; una tabla filtrada no da nada que volver a usar.
- Lo que cuesta: no hay vencimiento por defecto ni rotación (los dos quedan a cargo del dueño del token);
  cada solicitud con un token lee el token y la membresía de su creador; un secreto perdido no se puede recuperar,
  solo reemplazar; y todavía no hay un límite de solicitudes. No es OAuth ni ningún otro estándar, y no interopera
  con programas cliente hechos para uno.
