# 113. El permiso que declara una operación se comprueba antes de leer su contenido

[English](../../adr/0113-the-permission-before-the-content.md) <!-- source: sha256 3cf8a76d00226fc7 -->

- Estado: aceptada; modifica [ADR 112](0112-the-permission-of-each-operation.md)
- Fecha: 27 de noviembre de 2026

## Contexto

El permiso de cada operación se comprobaba en su servicio, después de que el framework había leído y validado
el cuerpo de la solicitud y convertido sus parámetros. Quien llamaba sin el permiso y enviaba un cuerpo que no pasaba
la validación recibía 400, no 403: la respuesta le decía a alguien que no puede llamar a la operación cómo se
comprueba su cuerpo, y el orden de las respuestas dependía del cuerpo.

## Opciones consideradas

1. Dejarlo así: el servicio es el único lugar que comprueba.
2. Comprobar en un filtro de solicitudes, asociando las rutas con los permisos que guarda una segunda tabla.
3. Comprobar el permiso que cada operación ya declara (`@RequiresPermission`, ADR 112) en un interceptor que corre
   cuando ya se conoce el handler y antes de que se resuelvan sus argumentos, y dejar la comprobación del servicio
   donde está.

## Decisión

La opción 3. El interceptor resuelve la organización activa como lo hace el resolvedor de argumentos (y la deja en la
solicitud, para que se resuelva una sola vez), y luego exige el permiso declarado. Una operación que una persona hace
por sí misma (`@PersonOnly`) le responde a un token 403 person-required en ese mismo punto. El orden es el mismo con
una sesión y con un token: sin credencial, 401 (el filtro de seguridad); sin ser miembro de la organización, o con un
token de otra, 404; sin el permiso declarado, 403, y no se lee ni se valida nada del contenido de la solicitud; luego
el contenido, 400 cuando no es válido; luego el servicio, que vuelve a comprobar, con los permisos que algunas
solicitudes piden además (`also`), que solo el servicio sabe cuándo pedir.

## Consecuencias

- Quien llama sin el permiso recibe el mismo 403, envíe lo que envíe.
- La anotación ya no es solo documentación: si la anotación de una operación está mal, es ella la que rechaza la
  operación o la deja pasar. Lo que cuesta: el permiso declarado y la comprobación del servicio deben coincidir, y
  todavía falta escribir una prueba de contrato de cada operación frente a su anotación; la organización se resuelve
  antes de cada operación que declara un permiso, también cuando el servicio habría rechazado la solicitud antes por
  otra razón.
