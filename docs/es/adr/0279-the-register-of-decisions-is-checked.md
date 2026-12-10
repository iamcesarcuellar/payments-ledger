# 279. El libro de las actas de decisión se comprueba, y se indexa por tema

[English](../../adr/0279-the-register-of-decisions-is-checked.md) <!-- source: sha256 cd687d1f6492ec28 -->

- Estado: aceptada; modifica [ADR 148](0148-static-analysis-every-warning-is-an-error.md)
- Fecha: 8 de diciembre de 2026

## Contexto

Las actas son historia: lo que decidió cada una no se reescribe, y una decisión que cambia recibe un acta nueva. A lo
largo de 277 actas, los enlaces entre ellas se habían desviado: la modificación de un acta por otra no siempre constaba
en ambas, dos actas nombraban otra sin un enlace, una decía «it superseded» donde las demás dicen «supersedes», y los
títulos y los estados del índice ya no decían lo que dicen las actas. El índice listaba las actas solo por número,
así que un lector que buscaba un asunto leía 277 títulos.

## Opciones consideradas

1. Una revisión a mano antes de cada versión.
2. Un campo de tema en cada acta, y un índice generado a partir de ellos: un acta cambiaría por causa del índice.
3. Las actas guardan solo lo que dicen de sí mismas; los temas del índice se escriben a mano en el índice, y un
   script escribe el resto del índice a partir de las actas y comprueba el conjunto.

## Decisión

La opción 3. Cada línea de estado tiene una sola forma: `accepted`, o `superseded by` un acta; luego, en este orden,
`supersedes`, `amends` y `amended by`, cada acta enlazada a su archivo, en una lista escrita «A, B and C».
`make reference` escribe el índice por número (el título y el estado de cada acta) y pone el título y el enlace de
cada acta bajo el tema que se escribió para ella (`deploy/docs/decisions.mjs`). `make lint` (`decisions`) falla
cuando falta un número o está tomado dos veces, cuando un encabezado no lleva el número de su archivo, cuando una
línea de estado no tiene esa forma o enlaza un acta al archivo de otra, cuando una relación no tiene su contraparte en
la otra acta, cuando un acta modifica o reemplaza una que a su vez la cambia, cuando el índice no dice lo que dicen
las actas, cuando un acta no está bajo ningún tema o está bajo dos, y cuando la página de las veinte decisiones para
leer primero no nombra veinte actas, cada una solo una vez, por su encabezado, con lo que estaba en juego.

El nombre de un archivo se fija cuando se escribe el acta, a partir del título que tenía entonces, y no se renombra:
los enlaces desde fuera del repositorio siguen funcionando. La comprobación compara el número de un archivo con su
encabezado, no sus palabras.

## Consecuencias

- Un acta nueva, o un cambio en una línea de estado, no pasa `make lint` hasta que las dos actas y el índice
  coincidan.
- Los temas se eligen a mano, y un acta que cabe en dos va bajo uno.
- Si un acta todavía describe el código no es algo que un script pueda ver: cuando el código cambia lo que decidió un
  acta, un acta nueva lo dice, y el estado de la anterior la nombra.
