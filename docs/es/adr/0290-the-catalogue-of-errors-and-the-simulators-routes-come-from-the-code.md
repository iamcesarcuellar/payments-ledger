# 290. El catálogo de errores y las rutas de los simuladores salen del código

[English](../../adr/0290-the-catalogue-of-errors-and-the-simulators-routes-come-from-the-code.md) <!-- source: sha256 a1d2b7a967469bc3 -->

- Estado: aceptada
- Fecha: 9 de diciembre de 2026

## Contexto

Cada error de la API es un problema con un tipo documentado ([ADR 7](0007-api-errors-problem-types.md)), y
[el catálogo](../../api/problems.md) los lista: identificador, estado, título y significado en una tabla escrita a mano, y
una sección para cada tipo. Una prueba unitaria compara los tipos que arma el código con los del catálogo, en los dos
sentidos ([ADR 142](0142-contracts-live-in-the-repository-and-are-compared-with-main.md)), pero corre con las pruebas,
minutos después de empezar el CI, y no comparaba estados ni títulos. El panel muestra el título de cada error en su
idioma, desde sus propios textos, y el catálogo en español tiene que mostrar los mismos títulos. Y la API propia de los
simuladores, que usan la sección Simulador del panel y una persona que maneja a mano el riel y el banco, no tenía ningún
documento.

## Opciones consideradas

1. Mantener a mano la tabla del catálogo, ya que la prueba unitaria la comprueba.
2. Escribir la tabla entre las marcas de una lista, como `make reference` escribe las demás listas de los documentos
   ([ADR 278](0278-lists-that-come-from-the-code.md)): identificador, estado y título desde el código, el significado a
   mano; en español, el título desde los textos en español del panel.
3. Escribir todo el catálogo, con sus secciones, desde los comentarios del código.

## Decisión

La opción 2. `make reference` lee cada tipo de problema que arma el código, con su estado y su título, y escribe la tabla
del catálogo en los dos idiomas; el significado, y la sección de cada tipo, siguen escritos a mano. El título en español
de cada tipo es el que muestra el panel, desde `problemTitles` en sus textos en español: un solo lugar para los dos.
`make lint` falla cuando el código responde un tipo que el catálogo no tiene, cuando el catálogo lista uno que el código
ya no responde, cuando un tipo tiene más de un estado o de un título, cuando el título en inglés del panel no es el del
código, cuando un tipo no tiene título en español, significado o sección propia, y cuando una sección no es de un tipo.

Las rutas propias de los simuladores son una lista de la misma clase en
[el documento de los simuladores](../simulators.md#su-propia-api): se leen de sus controladores, por método y ruta, con lo
que hace cada una escrito a mano en los dos idiomas. No tienen documento OpenAPI: no son la API del producto, y un
generador en el simulador cambiaría su código por un documento contra el que nadie integra.

## Consecuencias

- Un tipo que se agregue al código, o que se quite, hace fallar `make lint` en segundos, antes de que corran las pruebas;
  la prueba unitaria se queda, y comprueba lo mismo desde el otro lado.
- Los títulos se dicen una vez: el código los dice en inglés, los textos en inglés del panel deben decir lo mismo, y el
  catálogo en español muestra el español del panel.
- Una ruta que se agregue al simulador sin lo que hace hace fallar `make lint`.
