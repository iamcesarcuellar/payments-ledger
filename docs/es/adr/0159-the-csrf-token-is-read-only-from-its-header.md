# 159. El token CSRF se lee solo de su encabezado

[English](../../adr/0159-the-csrf-token-is-read-only-from-its-header.md) <!-- source: sha256 89f50e0d4f5f823f -->

- Estado: aceptada; modifica [ADR 139](0139-the-csrf-token-lasts-as-long-as-its-session.md)
- Fecha: 2 de diciembre de 2026

## Contexto

El ADR 139 hizo que el token CSRF durara tanto como su sesión. Leído otra vez como lo haría un atacante:

- Una página de otro sitio no puede leer la cookie, ni enviar el encabezado `X-XSRF-TOKEN` a la API: un encabezado
  propio hace que el navegador pregunte primero, y la API no permite ningún otro origen. De entrada, la cookie de
  sesión, SameSite=Strict, no viaja con una solicitud que inicia otro sitio.
- Un token que dura tanto como su sesión le sirve por más tiempo a quien lo roba. Las formas de robarlo son un script
  que corre en el origen del panel, que puede hacer todo lo que puede la persona, con el token o sin él, y el token
  escrito donde otros lo leen: una URL, un registro, un encabezado Referer.
- El manejador del framework también tomaba el token de un parámetro de la solicitud, `_csrf`, de la cadena de
  consulta o de un formulario. Un token en una dirección termina en los registros del servidor y de los proxies,
  en el historial del navegador y en el Referer de la solicitud siguiente.
- Un dominio hermano puede poner a propósito una cookie de token que elija (ADR 158).
- Iniciar sesión pone un token nuevo y cerrar sesión lo borra, así que un token puesto a propósito antes del
  inicio de sesión no lo sobrevive.

## Opciones consideradas

1. Dejar el ADR 139 como está.
2. Conservar la vida del token, tomarlo solo del encabezado `X-XSRF-TOKEN`, y darle a su cookie el prefijo `__Host-`
   por TLS.
3. Un token por solicitud, atado a la sesión en el servidor.

## Decisión

Opción 2. El doble envío basta contra otro sitio, que no puede leer la cookie ni enviar el encabezado; lo que quedaba
era el token que viajaba por donde queda en los registros, ahora rechazado, y una cookie puesta a propósito, que el
prefijo impide. Un token por solicitud traería de vuelta los conflictos que quitó el ADR 139, y no detendría nada
que un script en el origen no pueda hacer de todos modos; la política de seguridad de contenido (ADR 163) es lo que
mantiene afuera a un script así.

## Consecuencias

- Una escritura con el token en la cadena de consulta o en un formulario, y no en el encabezado, se rechaza con
  `403 csrf-token-invalid`.
- Las solicitudes con un token de API no llevan cookie y no necesitan token CSRF, como antes.
