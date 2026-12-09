# 164. Los secretos, los resúmenes y las firmas se comparan en tiempo constante

[English](../../adr/0164-secrets-and-digests-are-compared-in-constant-time.md) <!-- source: sha256 801602cdc212e90b -->

- Estado: aceptada
- Fecha: 2 de diciembre de 2026

## Contexto

Una comparación que se detiene en el primer byte distinto tarda más cuanto más acierta un intento; medido muchas
veces, el tiempo le dice a un atacante cuánto tiene de una firma o de un resumen. Las firmas del riel, del banco y de
los webhooks, y las huellas de idempotencia, se comparaban con `MessageDigest.isEqual`, que no se detiene antes de
tiempo, pero las huellas de los sellos se comparaban con `Arrays.equals`, que sí se detiene, y nada hacía cumplir la
regla.

## Opciones consideradas

1. Comparar cada secreto con cuidado, mediante la revisión del código.
2. Comparar cada arreglo de bytes con `MessageDigest.isEqual`, y una prueba de arquitectura que falle con cualquier
   clase del producto que compare arreglos de bytes o de caracteres con `Arrays.equals`, `Arrays.compare` o
   `Arrays.mismatch`.

## Decisión

Opción 2. Las cookies de sesión y los tokens de API se buscan por el SHA-256 de su secreto, así que el secreto mismo
nunca se compara; las contraseñas las compara su codificador, y los tokens CSRF, el framework, ambos en tiempo
constante.

## Consecuencias

- Las huellas de los sellos se comparan en tiempo constante.
- La prueba no detecta un secreto comparado como texto (`String.equals`): los secretos se guardan y se comparan como
  bytes.
