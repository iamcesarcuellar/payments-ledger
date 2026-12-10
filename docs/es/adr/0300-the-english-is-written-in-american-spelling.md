# 300. El inglés se escribe con la ortografía de Estados Unidos, con un solo nombre para cada cosa

[English](../../adr/0300-the-english-is-written-in-american-spelling.md) <!-- source: sha256 abec23468bf72664 -->

- Estado: aceptada
- Fecha: 10 de diciembre de 2026

## Contexto

El inglés del repositorio mezclaba dos ortografías: `catalogue` junto a `catalog`, `licence` junto a `license`, y
`behaviour`, `analysed`, `labelled`, `defence`, `colour` y `recognise`, entre otras, junto a las formas de Estados
Unidos de casi todo lo demás. Y una cosa tenía dos nombres: el tiempo que espera el pago de un comercio antes de que se
pueda gastar era el `release schedule` en los documentos, el panel y parte de las descripciones de la API, y el
`release delay` en los campos de la API, en el código y en el tipo de problema `release-delay-out-of-range`. Nada
impedía que cualquiera de las dos volviera.

## Opciones consideradas

1. Dejar las dos, palabra por palabra.
2. La ortografía británica en todo. El código, la API y las bibliotecas que usa ya escriben `license`, `catalog` y
   `organization`: los nombres del código tendrían una ortografía y la prosa otra.
3. La ortografía de Estados Unidos en todo, y un solo nombre para cada cosa, cambiados con una lista de palabras y una
   orden, y comprobados por `make lint`.

## Decisión

La opción 3. `deploy/docs/spelling.txt` lista cada forma británica con la de Estados Unidos, y el `release schedule`
como el `release delay`; `make spelling` las escribe en cada archivo que sigue git, y la comprobación `spelling` de
`make lint` falla con cualquiera que vuelva. Una forma cambia solo donde es prosa: no dentro de un nombre de código
(pegada a una letra, un dígito, un guion bajo, un guion, una barra o un punto, o antes del paréntesis de una llamada),
no en mayúsculas, no en el código de Markdown ni en la ruta de un enlace, cuyo fragmento sigue al título que nombra, y
no en una dirección.

Lo que no cambia está en la lista con su razón: los valores de la API, como `cancelled` y `cancelling`, y los textos que
el backend escribe en sus respuestas, que el panel reconoce por su forma (ADR 283); los nombres de archivos, de trabajos
del CI (las reglas de main exigen `Dependencies, licences, secrets and images` con ese nombre), de claves y de
identificadores; las migraciones, cuya suma comprueba Flyway; los datos que escribieron las mediciones; y los nombres de
terceros.

## Consecuencias

- Una corrida cambió unas 770 formas. Los documentos que escriben órdenes, el documento OpenAPI desde lo que sirve la
  API, la referencia de la API y las palabras de los comandos, salieron iguales de sus órdenes, y cada par en español
  cambió solo en el inglés que cita, con su huella escrita de nuevo.
- Las formas británicas se quedan donde son nombres: la comprobación `licences` de `make audit`, las variables de dos
  guiones, los nombres de unas pocas pruebas y la descripción de la reserva `Release schedule of the incoming payment …`
  que responde la API. Cambiarles el nombre cambiaría cómo se llama una orden, una prueba o una respuesta, y eso no es
  ortografía.
- Una forma de la lista que vuelve en la prosa hace fallar `make lint`; una que la lista no nombra no se ve, y se agrega
  a la lista cuando se encuentra.
