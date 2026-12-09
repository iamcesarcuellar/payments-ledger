# 158. Por TLS, las dos cookies son Secure y llevan el prefijo __Host-

[English](../../adr/0158-host-prefixed-cookies-over-tls.md) <!-- source: sha256 17889a669b6d33bf -->

- Estado: aceptada; modifica [ADR 4](0004-panel-session-same-origin-cookie.md)
- Fecha: 2 de diciembre de 2026

## Contexto

La cookie de sesión (`ledger_session`, ruta `/api`, HttpOnly, SameSite=Strict) y la cookie CSRF (`XSRF-TOKEN`, ruta
`/`, SameSite=Strict, que el panel puede leer) se volvían Secure por un parámetro, que la pila local apaga porque usa
HTTP plano. Una página de un dominio hermano puede establecer una cookie para su dominio padre, y con ella poner a
propósito un token CSRF que elija o una sesión propia; un navegador rechaza eso para una cookie cuyo nombre lleva el
prefijo `__Host-`, que debe ser Secure, tener la ruta `/` y no tener dominio.

## Opciones consideradas

1. Mantener los nombres, y Secure según el parámetro.
2. Con el parámetro encendido (su valor por defecto), nombrar las dos cookies con `__Host-`, con la ruta `/` y sin
   dominio; con el parámetro apagado, los nombres simples.

## Decisión

Opción 2. Donde las cookies son Secure, la sesión es `__Host-ledger_session` y el token CSRF, `__Host-XSRF-TOKEN`,
las dos con la ruta `/`; en el HTTP plano de la pila local conservan sus nombres, y la sesión, su ruta `/api`.
La sesión sigue siendo HttpOnly y las dos siguen siendo SameSite=Strict. El panel lee el token CSRF bajo cualquiera de
los dos nombres. Una sesión sigue terminando después de 2 horas sin uso o de 12 horas en total, cerrar sesión la
revoca en el servidor, y el rol y la membresía se leen otra vez en cada solicitud, así que un cambio cuenta desde la
siguiente.

## Consecuencias

- Por HTTPS, ningún dominio hermano puede poner a propósito ni reemplazar ninguna de las dos cookies.
- Por HTTPS, la cookie de sesión viaja con cada solicitud del origen, no solo con las de la API;
  los scripts y los otros sitios siguen sin acceso a ella.
- La pila local, que usa HTTP plano, no tiene ni el prefijo ni Secure: quien opere el producto de verdad sirve el panel
  por TLS y mantiene el parámetro encendido.
