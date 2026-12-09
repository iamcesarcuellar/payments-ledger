# 151. Los documentos y los números de celular de ejemplo se mantienen en rangos separados de los de las personas

[English](../../adr/0151-example-documents-and-mobiles-in-ranges-set-apart.md) <!-- source: sha256 3c46a7c3878e0f38 -->

- Estado: aceptada; modificada por [ADR 272](0272-a-short-front-page-that-leads-to-its-proofs.md)
- Fecha: 2 de diciembre de 2026

## Contexto

La demostración, las pruebas y las guías necesitan documentos de identidad y números de celular que parezcan lo
bastante reales para pasar las reglas del producto: un número de cédula de ciudadanía (CC) de hasta diez dígitos, un
número de celular de diez dígitos que empieza por 3. Los primeros ejemplos eran números de diez dígitos que empezaban
por 1000000, un bloque de números ya expedidos a personas, y números de celular con un prefijo de líneas en uso. El
repositorio es público, así que un ejemplo que coincide con una persona muestra el número de esa persona al lado de
nombres y montos sintéticos.

## Opciones consideradas

1. Conservar los ejemplos y decir que son sintéticos.
2. Mover cada ejemplo, fijo o generado al azar, a rangos separados: números de identidad de diez dígitos que empiezan
   por 999, muy por encima de los números expedidos hasta ahora; números de celular con el prefijo 399, que el plan de
   numeración de Colombia destina a pruebas.

## Decisión

La opción 2, con una regla para cada ejemplo que ya existía: un número de identidad conserva sus últimos dígitos
detrás de 999 (1000000123 se vuelve 9990000123), un número de celular conserva sus últimos siete dígitos detrás de 399
(300 555 0201 se vuelve 399 555 0201). Los valores que las pruebas generan al azar vienen de una fuente aleatoria
fuerte y de bloques que ningún ejemplo fijo usa (números de identidad de 9992000000 a 9999999999, números de celular
de 3992000000 a 3994999999), nunca dos veces en una corrida. Las reglas propias del producto ya aceptan cualquier
prefijo de celular de 300 a 399; nada en ellas cambia.

## Consecuencias

- Una coincidencia con una persona real se vuelve improbable, no imposible: el README lo dice, y no dice nada más.
- Una base de datos de desarrollo cargada antes de este cambio conserva sus ejemplos viejos: el cargador de la
  demostración conserva las llaves y los documentos que ya tiene una billetera, y encuentra cada pago que envió antes
  por su identificador de extremo a extremo en lugar de enviarlo otra vez, así que corre otra vez sin error y no
  agrega nada dos veces.
- Los números de identificación tributaria (NIT) de las organizaciones de los ejemplos no son números de identidad de
  personas y se dejan como están.
