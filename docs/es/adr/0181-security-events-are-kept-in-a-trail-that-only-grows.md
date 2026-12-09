# 181. Los eventos de seguridad se guardan en una bitácora que solo crece

[English](../../adr/0181-security-events-are-kept-in-a-trail-that-only-grows.md) <!-- source: sha256 c2235b3484ef0b49 -->

- Estado: aceptada; modifica [ADR 102](0102-what-only-a-person-does.md) y [ADR 111](0111-lock-order-with-tokens-and-seals.md)
- Fecha: 2 de diciembre de 2026

## Contexto

El producto no dejaba constancia de quién inició sesión o no lo logró, de cuándo una falla impuso una espera, de quién
cerró sesión, de quién creó o revocó un token, de quién invitó a un miembro, lo quitó o le cambió el rol, ni de quién
aprobó o rechazó un ajuste. Algunos de estos cambios no dejan nada en sus propias filas: una membresía que se quita se
borra, un rol cambiado solo guarda la hora del cambio, una invitación cancelada no dice quién la canceló. Los registros
no llevan datos de ninguna persona (ADR 179) y no se conservan.

## Opciones consideradas

1. Escribir estos eventos en los registros.
2. Publicarlos por la bandeja de salida (ADR 70), como hechos del libro mayor.
3. Una tabla propia de identity, en la que solo se inserta, escrita en la transacción del cambio que anota, y que leen
   los propietarios y los administradores de la organización por la API y el panel.

## Decisión

La opción 3. Los registros no pueden llevar una dirección ni un identificador de una persona, y no conservan nada que
alguien pueda pedir después; la bandeja de salida llevaría las direcciones de las personas a Kafka, a los webhooks y a
sus destinos, y estos no son hechos del libro mayor.

- **Qué se guarda.** `identity.security_events`: los inicios de sesión exitosos, incluido el de quien se
  registra, y los que fallaron; las esperas que impuso una falla (ADR 155); los cierres de sesión; los tokens creados y
  revocados, incluidos los que se revocan al quitar a su creador; las invitaciones enviadas, canceladas y aceptadas; los
  roles cambiados; los miembros quitados; los ajustes aprobados y rechazados (ADR 95).
- **Quién, cuándo, desde dónde.** Cada fila dice quién actuó (una persona, un token o el sistema, ADR 103), a quién se
  refiere, cuándo (su identificador, de la versión 7) y la dirección del programa cliente tal como la ve la API: la que
  pasa el servidor web del panel, que solo se cree cuando viene de los proxies de confianza (ADR 155). La dirección se
  guarda completa, a diferencia de los conteos de intentos, que solo comparan resúmenes: quien investiga un inicio de
  sesión necesita saber de dónde vino.
- **De quién.** Un cambio dentro de una organización le pertenece a ella. Los inicios y los cierres de sesión le
  pertenecen a la persona: una organización ve los de sus miembros. Un inicio de sesión fallido con una dirección que
  nadie registró no le pertenece a nadie, y ninguna organización lo ve.
- **Qué no se guarda.** Un intento rechazado mientras dura su espera no cuesta nada más (ADR 155), los límites de
  solicitudes lo acotan (ADR 161) y una métrica lo cuenta: una fila por cada uno dejaría que cualquiera llenara la
  tabla. Tampoco se guarda la dirección escrita en un inicio de sesión fallido, ni la sesión que un inicio de sesión
  nuevo reemplaza.
- **Cómo se guarda.** Un trigger rechaza cualquier actualización, borrado o vaciado, y el rol de la API solo puede
  insertar y leer (ADR 176). Una fila se escribe en la transacción del cambio que anota: un cambio que se deshace no
  deja ninguna, y una escritura repetida con su clave de idempotencia, que no ejecuta nada (ADR 24), tampoco deja otra.
- **Quién la lee.** `GET /api/v1/organization/security-events`, primero lo más reciente, por páginas, con el permiso
  `security.view`, que tienen los propietarios y los administradores, y solo las personas: un token nunca la lee. El
  panel la muestra como la Bitácora de seguridad, en el grupo Organización.

## Consecuencias

- Los propietarios y los administradores de una organización pueden responder quién cambió su acceso o decidió un
  ajuste, cuándo y desde dónde.
- La bitácora guarda las direcciones de las personas mientras la base de datos la conserve; `docs/security/data.md`
  dice quién las ve y cómo se atendería un borrado por fuera de los privilegios de los servicios.
- Un tipo nuevo de cambio de acceso necesita un tipo propio, en la restricción check de la tabla y en los nombres del
  panel.
