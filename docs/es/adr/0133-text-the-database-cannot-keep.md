# 133. El texto que la base de datos no puede guardar se rechaza en la puerta

[English](../../adr/0133-text-the-database-cannot-keep.md) <!-- source: sha256 dde211b39853c518 -->

- Estado: aceptada
- Fecha: 28 de noviembre de 2026

## Contexto

PostgreSQL no puede guardar el carácter U+0000 en una columna de texto: responde con un error, no con un rechazo. JSON
puede llevarlo escapado (`\u0000`) y una cadena de consulta, en forma de `%00`, así que una descripción o una búsqueda
que lo llevaba llegaba a la base de datos y se respondía con 500.

## Opciones consideradas

1. Convertir el error de la base de datos en un 400 después de ocurrido.
2. Rechazar ese texto antes de que corra nada, donde se lee la solicitud.

## Decisión

Opción 2, en el módulo common, para cada servicio que atiende HTTP. Cada cadena JSON de una solicitud la lee un
deserializador que rechaza la que lleve U+0000: la respuesta es `invalid-request`, con el JSON Pointer del miembro y el
código `Characters`. Cada parámetro de consulta, nombre y valor, se comprueba antes de que el manejador vincule nada: la
respuesta es `invalid-parameter`, que nombra el parámetro. Cualquier otro carácter se guarda tal como llegó, incluidos
los acentos y los emojis.

## Consecuencias

- Para una solicitud así no corre nada ni se escribe nada, y el programa cliente puede saber qué campo corregir.
- El texto que llega a la base de datos por otros caminos (los archivos del riel y del banco) lo leen analizadores que
  ya lo rechazan: XML no puede llevar U+0000.
