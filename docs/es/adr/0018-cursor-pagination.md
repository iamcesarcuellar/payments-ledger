# 18. Paginación por cursor y búsqueda por trigramas para las listas largas

[English](../../adr/0018-cursor-pagination.md) <!-- source: sha256 aa884c955f324f3c -->

- Estado: aceptada
- Fecha: 26 de noviembre de 2026

## Contexto

Una organización puede tener cientos de miles de billeteras, y más adelante millones de movimientos. El panel y
los programas cliente de la API los recorren página por página mientras siguen llegando filas nuevas, y los buscan
por nombre o por referencia.

## Opciones consideradas

1. Paginación por offset (`page` y `size`), con un conteo total.
2. Paginación por clave sobre el identificador, detrás de un cursor opaco.
3. Paginación por clave con una clave compuesta de una marca de tiempo y el identificador.

## Decisión

La opción 2. Las listas se ordenan por identificador, que sigue el orden del tiempo (UUID versión 7, ADR 5), con
lo más nuevo primero; una página trae hasta `limit` filas (50 por defecto, 200 como máximo) y devuelve
`nextCursor`, el último identificador en Base64 seguro para URL, que la siguiente solicitud pasa como `cursor`. No
hay conteo total. Los filtros son parámetros de consulta simples; la búsqueda de texto (`q`) busca en el nombre
y en la referencia externa del titular sin distinguir mayúsculas de minúsculas, con el respaldo de índices de
trigramas (`pg_trgm`).

## Consecuencias

- Cada página cuesta lo mismo, por profunda que esté: un escaneo de un rango del índice, nunca un offset que
  saltar.
- Ninguna fila se salta ni se repite mientras se crean filas.
- Los programas cliente no pueden saltar a la página N ni mostrar un total; el panel ofrece «Cargar más».
- El cursor es opaco: su codificación puede cambiar sin romper a los programas cliente que solo lo devuelven.
