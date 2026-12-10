# 7. Los errores de la API como problemas del RFC 9457 con tipos documentados

[English](../../adr/0007-api-errors-problem-types.md) <!-- source: sha256 2755f9981f2f8e9f -->

- Estado: aceptada; modificada por [ADR 295](0295-every-answer-says-what-happened.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Los programas cliente necesitan distinguir una falla de otra sin interpretar frases en inglés, y el panel debe
mostrar cada error en el idioma de quien lo lee. Spring mismo responde algunos errores (rutas desconocidas, cuerpos
que no se pueden leer, fallas de seguridad) en formatos propios.

## Opciones consideradas

1. Cuerpos de error ad hoc para cada endpoint.
2. Problemas del RFC 9457 con `about:blank` en todas partes y un miembro `code` propio.
3. Problemas del RFC 9457 cuyo `type` es un URI absoluto que apunta a una entrada de un catálogo de problemas.

## Decisión

La opción 3. Cada error que devuelve la API es `application/problem+json`. Una falla con tipo tiene un `type` como
`.../docs/api/problems.md#organization-not-found`; el fragmento es el slug estable que usan los programas cliente
y las traducciones. Las fallas de validación agregan un miembro `errors` que trae, por cada campo, un JSON Pointer y
la restricción que no se cumplió. Un solo advice arma la respuesta de los errores de los manejadores; el punto de
entrada de seguridad y el manejador de acceso denegado delegan en él, y un controlador de errores de reemplazo cubre
todo lo que se lance fuera de los manejadores. El catálogo vive en [docs/api/problems.md](../api/problems.md).

## Consecuencias

- Los programas cliente deciden según un identificador documentado; las personas reciben un enlace a su
  explicación.
- `title` y `detail` se quedan en inglés para los desarrolladores; las interfaces traducen a partir del slug.
- Una falla nueva necesita una entrada en el catálogo y una clave de traducción.
- Los URI de los tipos resuelven una vez que el repositorio es público.
