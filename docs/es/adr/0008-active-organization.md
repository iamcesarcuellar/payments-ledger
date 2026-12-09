# 8. Una organización activa por solicitud, elegida por un encabezado

[English](../../adr/0008-active-organization.md) <!-- source: sha256 2a286b793920849d -->

- Estado: aceptada
- Fecha: 26 de noviembre de 2026

## Contexto

Una persona puede pertenecer a varias organizaciones, con un rol distinto en cada una. Cada solicitud que toca
datos de una organización debe actuar sobre exactamente una de ellas, y nada de una organización puede filtrarse a
alguien de fuera, ni siquiera su existencia.

## Opciones consideradas

1. La organización en cada ruta (`/organizations/{id}/payments`).
2. Una organización activa guardada en la sesión del lado del servidor.
3. Un encabezado `Organization-Id` en cada solicitud, resuelto y comprobado antes de que corra el manejador.

## Decisión

La opción 3. Los manejadores que actúan sobre una organización declaran un parámetro `ActiveOrganization`, que se
resuelve a partir del encabezado, después de comprobar que quien llama es miembro, y que lleva el rol de quien
llama. Un encabezado que falta es un 400; un identificador mal formado, una organización desconocida y una a la que
quien llama no pertenece son el mismo 404. Las consultas reciben el identificador de la organización como un
argumento obligatorio. `/organizations` lista las organizaciones de quien llama; `/organization` es la activa. Los
tokens de API pertenecerán a una sola organización, que entonces es la activa.

## Consecuencias

- Las rutas de los recursos siguen siendo cortas e idénticas para las sesiones del panel y los tokens de API.
- El panel cambia de organización cambiando un encabezado; dos pestañas pueden trabajar en dos organizaciones.
- Cada consulta se limita de forma explícita a su organización; la seguridad a nivel de fila de PostgreSQL sigue
  siendo una posible segunda barrera.
