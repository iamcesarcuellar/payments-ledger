# 156. Las personas entran por invitación, y las creaciones de cuentas de usuario se cuentan por dirección

[English](../../adr/0156-people-join-through-invitations.md) <!-- source: sha256 357e008b9621ba74 -->

- Estado: aceptada; modifica [ADR 24](0024-idempotency-by-header-and-fingerprint.md)
- Fecha: 2 de diciembre de 2026

## Contexto

Un miembro se agregaba por el correo electrónico de una cuenta de usuario existente, y un correo electrónico que nadie
había registrado se rechazaba con `422 user-not-registered`. Cada persona registrada tiene una organización propia,
donde puede agregar miembros, así que cualquiera podía preguntar si cualquier correo electrónico tenía una cuenta de
usuario. Registrarse también lo dice, con `409 email-already-registered`: sin un correo de confirmación, que la primera
versión no envía, no hay forma de responder a quien se registra sin decir si su correo electrónico ya está tomado.

## Opciones consideradas

1. Seguir agregando miembros por el correo electrónico de una cuenta de usuario.
2. Invitar a un correo electrónico con un rol, y responder igual se haya registrado alguien con él o no; la invitación
   se vuelve una membresía cuando esa persona se registra, inicia sesión o pregunta quién es.
3. Confirmar los correos electrónicos enviándoles un mensaje antes de decir nada,
   lo que necesita un servicio de correo.

## Decisión

Opción 2, y las creaciones de cuentas de usuario, contadas por dirección. `POST /api/v1/organization/members` ya no
existe; `/api/v1/organization/invitations` lista, crea y cancela invitaciones. Una organización tiene como mucho una
invitación abierta por correo electrónico; solo quien gestiona los propietarios invita a un propietario o cancela la
invitación de un propietario. Aceptar es una sola transacción que bloquea las invitaciones abiertas de la persona: las
solicitudes simultáneas crean una sola membresía. Invitar al correo electrónico de un miembro responde
`409 already-a-member`, que dice solo lo que la lista de miembros ya muestra.

Registrarse sigue respondiendo `409 email-already-registered`, y se cuenta por dirección como los inicios de sesión
fallidos (ADR 155): 10 creaciones gratis y luego una espera de 1 minuto que se duplica hasta una hora; se olvidan
después de 24 horas.

## Consecuencias

- Nadie se entera, por las operaciones de los miembros, de si un correo electrónico tiene una cuenta de usuario.
- Registrarse todavía lo dice, como mucho diez veces al día desde una dirección antes de que empiecen las esperas.
  Confirmar los correos electrónicos enviándoles un mensaje, lo que acabaría con eso, está en la hoja de ruta.
- La API cambia: una operación quitada y tres agregadas, declaradas en
  [los cambios de la API](../api/declared-changes.md).
- El panel invita en lugar de agregar, y lista las invitaciones abiertas con una forma de cancelarlas.
