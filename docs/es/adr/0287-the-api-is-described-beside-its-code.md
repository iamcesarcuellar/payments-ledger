# 287. La API se describe junto a su código, y cada operación termina con los mismos cuatro párrafos

[English](../../adr/0287-the-api-is-described-beside-its-code.md) <!-- source: sha256 e3fa3e970e31fae4 -->

- Estado: aceptada
- Fecha: 9 de diciembre de 2026

## Contexto

El documento OpenAPI se genera a partir de los controladores
([ADR 142](0142-contracts-live-in-the-repository-and-are-compared-with-main.md)). Nombraba cada ruta, cada campo y cada
permiso, pero ninguna operación tenía un resumen ni una descripción propia, ningún campo decía qué es y ninguna operación
decía qué errores responde: quien escribía un programa cliente tenía que leer el código, o probar. Una referencia que
diga, de cada operación, qué hace, quién puede llamarla, qué lee y qué responde, y con qué errores, necesita esos textos
en algún lugar, y no deben separarse del código que describen. Algunos de esos datos ya están en el código, en una forma
que un programa lee: el permiso que pide una operación, si lee un `Idempotency-Key`, si pagina.

## Opciones consideradas

1. Un archivo de textos junto al documento, que se mezcla con él cuando se escribe el documento, con la ruta y el campo
   como clave.
2. Los textos en el código, en las anotaciones de springdoc junto a lo que describen (`@Operation`, `@Parameter`,
   `@Schema`); los datos que el código ya tiene, escritos por la propia API, con las mismas palabras en cada operación; y
   los tipos de problema de cada operación en una anotación propia.
3. El Javadoc de los controladores y de los records, leído cuando se escribe el documento, con una biblioteca que lo
   guarda en tiempo de ejecución.

## Decisión

La opción 2. Cada operación tiene un resumen de una línea, que dice con un verbo lo que hace, y una descripción, que dice
lo que hace y lo que responde; cada parámetro y cada componente de un record que la API lee o responde tiene su
descripción, y cada valor de una lista cerrada, su significado. El personalizador propio de la API termina la
descripción de cada operación con cuatro párrafos, siempre con las mismas palabras, y les dice lo mismo a los programas
en extensiones:

- **Permission:** el permiso que pide, si solo una persona puede llamarla, o que no necesita ninguno
  (`x-permission`, `x-person-only`).
- **Idempotency-Key:** obligatorio, opcional o no se lee (`x-idempotency`).
- **Pages:** por cursor, por número, o ninguna (`x-pages`).
- **Errors:** los tipos de problema propios, y los comunes (`x-problems`).

Los tipos de problema propios son los que su código puede responder, nombrados en una anotación nueva, `@ApiProblems`,
que documenta y no hace nada más. Los tipos que responde toda operación de una clase (los límites de solicitudes, un
cuerpo que no se puede leer o no es válido, una credencial que falta o no se conoce, CSRF, un permiso, la organización y
la clave de idempotencia) se dicen una vez, en el índice de la referencia, y cada operación nombra sus clases. Dos
personas leen cada texto contra el código: una lo escribió y otra, que no lo escribió, lo comprobó, y lo que ninguna pudo
confirmar no se escribió. Las dos operaciones de la liquidación del comercio se muestran con los demás informes.
`make lint` falla cuando una operación no tiene resumen o lista de errores, cuando un parámetro o un campo no tiene
descripción, cuando una operación nombra un tipo que el catálogo no tiene, o cuando uno de los cuatro párrafos no es el
que dan sus extensiones.

## Consecuencias

- El documento dice lo que hace y lo que responde cada operación, y el contrato no cambió: ninguna ruta, campo,
  respuesta ni comportamiento; la comparación con main
  ([ADR 142](0142-contracts-live-in-the-repository-and-are-compared-with-main.md)) no encuentra ningún cambio del
  contrato.
- Una operación o un campo que se agregue sin su texto hace fallar `make lint`.
- Una lista de errores es tan cierta como la lectura del código: un tipo que el código puede responder pero que la lista
  no nombra se pierde hasta que alguien lo lee; un tipo que ya no existe hace fallar `make lint`.
- Los textos del código están en inglés; su español se guarda aparte
  ([ADR 289](0289-the-api-reference-is-written-from-the-document.md)), y la API sirve solo el inglés.
- El documento todavía declara 200 para todo éxito; la referencia muestra el estado de cada ejemplo grabado
  ([ADR 288](0288-the-reference-examples-are-recorded-calls.md)).
