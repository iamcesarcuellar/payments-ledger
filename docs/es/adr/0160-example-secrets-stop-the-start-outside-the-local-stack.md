# 160. Fuera de la pila local, los secretos de ejemplo y las cuentas de usuario de ejemplo detienen el arranque

[English](../../adr/0160-example-secrets-stop-the-start-outside-the-local-stack.md) <!-- source: sha256 8c4cad12e212e987 -->

- Estado: aceptada; modificada por [ADR 173](0173-secrets-the-product-reads-back-are-sealed-by-the-application.md) y
  [ADR 178](0178-the-workers-operations-ask-for-a-token.md)
- Fecha: 2 de diciembre de 2026

## Contexto

El repositorio publica los secretos de su pila local y de sus pruebas (la contraseña de la base de datos, el secreto
compartido con el riel simulado) y las cuentas de usuario de ejemplo de la demostración, todas con la contraseña
`password`, para que cualquiera pueda correrlo en un minuto. Un despliegue que conservara alguno de ellos correría con
un secreto que todos pueden leer, y la página de inicio de sesión le ofrecía la cuenta de usuario de ejemplo a cada
visitante.

## Opciones consideradas

1. Decir en la documentación que se deben cambiar.
2. Marcar cada ejemplo para que un programa pueda reconocerlo, y hacer que cada servicio se niegue a arrancar con uno
   fuera de la pila local y de las pruebas.

## Decisión

Opción 2. Cada secreto de ejemplo termina en `-local-only`, `-test-only` o `-tests-only`. Cada servicio Java lee
`ledger.environment` (`LEDGER_ENVIRONMENT`), que la pila de compose pone en `local` y las pruebas, en `test`. En
cualquier otro lugar, incluido un entorno que no nombra nada, el servicio comprueba, antes de que arranque cualquier
cosa, cada parámetro cuyo nombre termina en `password`, `secret` o `key`, y se niega a arrancar cuando uno tiene un
ejemplo: nombra los parámetros, nunca sus valores. Allí la API también se niega a arrancar mientras exista alguna de
las cuentas de usuario de ejemplo. `GET /api/v1/auth/settings` dice si el servicio corre como la pila local, el único
lugar donde pueden existir; el panel nombra la cuenta de usuario de ejemplo, como sintética, solo allí.

## Consecuencias

- Una copia de la pila con sus ejemplos solo arranca como la pila local.
- Un secreto de ejemplo nuevo debe terminar en una de las marcas; la prueba de la protección nombra las que tiene el
  repositorio.
- Las cuentas de usuario de ejemplo conservan la contraseña `password` en la pila local, donde el README las ofrece.
