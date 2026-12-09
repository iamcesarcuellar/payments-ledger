# 4. Sesiones del panel: una cookie del mismo origen, no tokens en el navegador

[English](../../adr/0004-panel-session-same-origin-cookie.md) <!-- source: sha256 eb843f1187ddb13f -->

- Estado: aceptada; modificada por [ADR 139](0139-the-csrf-token-lasts-as-long-as-its-session.md) y [ADR 158](0158-host-prefixed-cookies-over-tls.md)
- Fecha: 26 de noviembre de 2026

## Contexto

El panel necesita mantener a una persona con la sesión iniciada. Lo que demuestra la sesión no debe poder leerse
desde los scripts (un script inyectado no debe poder robarlo), no deben enviarlo otros sitios, y se debe poder
revocar de inmediato desde el servidor.

## Opciones consideradas

1. Un token de portador (por ejemplo, un JWT) que el panel guarda en el almacenamiento local y envía en un
   encabezado.
2. La sesión HTTP del servlet, o Spring Session con sus propias tablas.
3. Un token opaco y aleatorio en una cookie HttpOnly y SameSite=Strict, guardado como su hash en PostgreSQL, con el
   panel y la API en un mismo origen.

## Decisión

La opción 3. Al iniciar sesión se crean 256 bits aleatorios; el navegador los guarda en la cookie `ledger_session`
(HttpOnly, SameSite=Strict, Secure fuera de la pila local en HTTP sin cifrar, ruta `/api`) y la base de datos
guarda solo su SHA-256. Una sesión termina tras dos horas sin actividad o doce horas en total, y cerrar sesión la
revoca. El servidor web del panel reenvía `/api` a la API, así que la cookie es propia. Las escrituras
también llevan un token CSRF (doble envío: la cookie `XSRF-TOKEN` copiada en `X-XSRF-TOKEN`). Cada credencial pasa
por un solo filtro con resolutores intercambiables, así que los tokens de API con alcances para los programas
cliente llegan como un segundo resolutor, no como una segunda configuración de seguridad.

## Consecuencias

- Ningún token queda nunca expuesto a los scripts, y una copia robada de la tabla de sesiones no se puede
  reutilizar.
- La revocación es inmediata; el costo es una consulta indexada por solicitud.
- La API no guarda ninguna sesión HTTP del lado del servidor: cualquier instancia puede atender cualquier
  solicitud.
- La autenticación con cookies requiere protección contra CSRF y un despliegue en un mismo origen; los dos ya
  están implementados.
