# 102. Lo que solo hace una persona

[English](../../adr/0102-what-only-a-person-does.md) <!-- source: sha256 f87eb7ebafab3ec5 -->

- Estado: aceptada; modificada por [ADR 181](0181-security-events-are-kept-in-a-trail-that-only-grows.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Un token de API tiene permisos como alcances (ADR 101). Algunas acciones deben quedar en manos de personas,
quiera lo que quiera el creador de un token: la membresía y la propiedad de la organización, los tokens mismos (un
token que crea tokens se le escapa a la persona que responde por él), y la segunda aprobación de un ajuste de la
conciliación, que existe para que dos personas estén de acuerdo (ADR 95).

## Opciones consideradas

1. Dejar que decida el creador, y advertir.
2. Marcar, en la única tabla de permisos, los permisos que solo una persona puede tener,
   y negárselos a todo token.
3. Una lista aparte de operaciones, por fuera de los permisos.

## Decisión

Opción 2. `RolePermissions` guarda, junto a los roles, la única lista de permisos que solo tiene una persona:
`members.manage`, `ownership.manage`, `tokens.view`, `tokens.manage` y `reconciliation.approve`.
Pedir uno como alcance se rechaza con 422 `token-scope-people-only`, que los nombra; un token que llama a una
operación que pide uno recibe 403 `permission-denied`, cuyo detalle dice que solo una persona lo tiene.
`GET /api/v1/organization/tokens/scopes` lista los dos conjuntos.
Las operaciones que una persona hace para sí misma, que no piden ningún permiso (`/me`, la lista de sus
organizaciones, crear una organización), le responden a un token 403 `person-required`.

Un token puede proponer un ajuste (`reconciliation.resolve`). La propuesta queda a nombre del token (ADR 103); la
persona que creó ese token tampoco la aprueba ni la rechaza: la doble aprobación es de dos personas.
La base de datos rechaza que el mismo actor proponga y decida; el caso del creador lo comprueba la API.

## Consecuencias

- Ningún propietario puede entregarle a un sistema la membresía, los tokens ni la segunda aprobación.
- La lista es código en un solo lugar; el documento OpenAPI muestra, en cada operación, si un token puede llamarla
  (ADR 112).
- Lo que cuesta: un sistema no puede agregar miembros ni aprobar ajustes, y una integración
  que necesite cualquiera de las dos cosas pasa por una persona en el panel.
