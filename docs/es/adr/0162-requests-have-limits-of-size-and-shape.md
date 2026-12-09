# 162. Las solicitudes tienen límites de tamaño y de forma

[English](../../adr/0162-requests-have-limits-of-size-and-shape.md) <!-- source: sha256 8770613229eafda4 -->

- Estado: aceptada
- Fecha: 2 de diciembre de 2026

## Contexto

Un cuerpo de cualquier tamaño se leía entero en memoria, un documento JSON podía anidarse tan hondo como lo permitiera
el parser, una lista en una solicitud podía tener tantos elementos como cupieran, y el servidor leía lo que le enviaran
siempre que un convertidor lo aceptara.

## Opciones consideradas

1. Dejarle los límites a un proxy que esté delante.
2. Límites en cada servicio, sea quien sea que esté delante de él: de tamaño, de forma y de lo que lee cada operación.

## Decisión

Opción 2.

- Un cuerpo tiene como mucho 1 MiB en la API (`ledger.http.max-body-size`) y 32 MiB en el simulador, cuyo banco recibe
  un archivo de hasta 10.000 dispersiones. Uno que declara una longitud mayor se rechaza con `413 request-too-large`
  antes de leerlo; uno enviado sin su longitud se corta donde pasa el límite y se rechaza igual. El filtro corre antes
  que cualquier otro, así que nada lee más. El servidor web del panel mantiene su propio límite de 1 MiB para `/api`.
- Cada JSON que lee un servicio, ya sean solicitudes, eventos o archivos, anida como mucho 32 niveles, con nombres de
  hasta 256 caracteres, números de hasta 64 dígitos y textos de hasta 16 MiB.
- Cada lista que recibe una solicitud tiene un máximo: 100 líneas en un asiento, 99 destinos en una captura, 64
  alcances en un token, 64 tipos de evento en un webhook. Una cadena de consulta cabe en los 8 KiB de encabezado del
  servidor.
- Cada operación lee solo el tipo de contenido que declara, JSON, o XML en los endpoints del riel: cualquier otro se
  rechaza con 415. Un método que ninguna operación recibe se rechaza con 405, y TRACE lo rechaza el propio servidor.

## Consecuencias

- Nada que envíe un programa cliente hace que los servicios guarden en memoria más que el límite.
- `request-too-large` es un tipo de problema nuevo; un cuerpo que pasa los otros límites es un `malformed-request`
  o un `invalid-request`.
