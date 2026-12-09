# 139. El token CSRF dura lo mismo que su sesión

[English](../../adr/0139-the-csrf-token-lasts-as-long-as-its-session.md) <!-- source: sha256 864fbc1c16539095 -->

- Estado: aceptada; modifica [ADR 4](0004-panel-session-same-origin-cookie.md); modificada por [ADR 159](0159-the-csrf-token-is-read-only-from-its-header.md)
- Fecha: 28 de noviembre de 2026

## Contexto

Las escrituras con la sesión del panel llevan el token CSRF dos veces: en la cookie `XSRF-TOKEN` y en el encabezado
`X-XSRF-TOKEN`, y la API compara los dos (ADR 4). La API no guarda ninguna sesión HTTP, así que cada solicitud se
autentica otra vez, y la estrategia de sesión propia de Spring Security tomaba cada una de ellas por un inicio de sesión
nuevo: cada respuesta borraba el token y ponía uno nuevo. El panel lee el token cuando arma una escritura, y el
navegador envía la cookie que tiene cuando la escritura sale. Una escritura armada mientras otra solicitud de la misma
sesión iba en camino salía con un encabezado con el que la cookie ya no coincidía, y se rechazaba con 403; el panel
pedía un token nuevo y enviaba otra vez la escritura.

## Opciones consideradas

1. Mantener un token nuevo en cada respuesta, y el reintento del panel.
2. Mantener un solo token durante toda la sesión: se pone cuando la sesión empieza y se borra cuando termina.
3. Atar el token a la sesión en el servidor.

## Decisión

Opción 2. La protección contra CSRF de la cadena de la API no tiene una estrategia de sesión propia; iniciar sesión pone
un token nuevo y cerrar sesión lo borra, como ya lo hacían. La opción 3 necesita un estado que la API no guarda, y el
doble envío ya se apoya en una cookie que una página de otro sitio no puede leer.

## Consecuencias

- Las solicitudes simultáneas de una sesión, desde una pestaña o desde varias, llevan un token que coincide con su
  cookie.
- Una respuesta ya no lleva las dos cookies del token. El panel todavía pide un token nuevo y envía otra vez una
  escritura cuando se la rechazan por su token, lo que ahora solo pasa cuando la sesión cambió entre tanto.
