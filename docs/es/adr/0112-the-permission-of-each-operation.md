# 112. El permiso de cada operación, dicho por una anotación y mostrado en el documento OpenAPI

[English](../../adr/0112-the-permission-of-each-operation.md) <!-- source: sha256 99d5b070082f5bc7 -->

- Estado: aceptada; modificada por [ADR 113](0113-the-permission-before-the-content.md)
- Fecha: 27 de noviembre de 2026

## Contexto

El documento OpenAPI debe describir las dos formas de autenticarse y, en cada operación, el permiso que pide. La
comprobación misma vive en cada servicio (`ActiveOrganization.require`), donde siempre ha estado, y no se puede leer
desde fuera.

## Opciones consideradas

1. Escribir el permiso a mano en la descripción de cada operación.
2. Pasar cada comprobación a una regla declarativa en los controladores.
3. Una anotación de documentación en cada operación, `@RequiresPermission`, que lee el generador del documento; y
   `@PersonOnly` para lo que una persona hace por sí misma.

## Decisión

La opción 3. Cada operación de la API lleva el permiso que pide (y, en `also`, los que algunas de sus solicitudes
piden además). El documento declara dos esquemas de seguridad, `session` (la cookie) y `apiToken` (HTTP bearer); cada
operación lista los esquemas que la pueden llamar (solo `session` cuando solo una persona puede tener su permiso,
o para `@PersonOnly`), dice el permiso en su descripción y en `x-permission`, y marca `x-person-only`.
Iniciar sesión no requiere ninguno de los dos; los endpoints del riel conservan su firma (ADR 42).

## Consecuencias

- Un programa cliente lee, por operación, lo que necesita un token.
- Lo que cuesta: la anotación repite lo que comprueba el servicio, y nada compara todavía las dos cosas; debería
  hacerlo una prueba de contrato.
