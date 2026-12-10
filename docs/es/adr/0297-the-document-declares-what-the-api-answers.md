# 297. El documento de la API declara lo que la API responde y lo que rechaza

[English](../../adr/0297-the-document-declares-what-the-api-answers.md) <!-- source: sha256 82607556e51456ef -->

- Estado: aceptada; modifica [ADR 289](0289-the-api-reference-is-written-from-the-document.md)
- Fecha: 10 de diciembre de 2026

## Contexto

El documento OpenAPI decía `200` y `*/*` en cada una de sus 123 operaciones, mientras que 31 de ellas responden otro
código (`201`, `202` o `204`), los archivos de los informes son CSV, el archivo de un lote y un archivo de liquidación
son XML, y cada error es `application/problem+json`. Sus listas de valores eran textos que solo las descripciones
cerraban, y los límites que el código aplica (tamaños de página, largos, montos, el vencimiento de una reserva, un plazo
de liberación) eran solo palabras. Un programa cliente generado a partir del documento esperaba respuestas que la API
nunca da, y enviaba lo que la API rechaza. Dos creaciones, la de una llave y la de una cuenta de destino, respondían un
`Location` que ninguna ruta lee.

## Opciones consideradas

1. Dejar el documento como está, y decir las diferencias en las descripciones.
2. Declarar cada respuesta junto a su manejador (`@ApiResponse`), con JSON como tipo por defecto, y dejar que los
   personalizadores del documento agreguen lo que es igual en todas partes: los errores, los encabezados de las
   descargas y del riel, los límites tomados de las propias constantes del código, e identificadores que dicen el
   recurso de cada operación.

## Decisión

La opción 2.

- Una operación declara los códigos con los que responde, y solo esos. Un `201` lleva un `Location` solo donde una ruta
  lee lo creado; la creación de una llave y la de una cuenta de destino ya no responden uno, porque cada una se lee en
  las listas de su billetera.
- Cada respuesta declara su tipo: `application/json` salvo que diga otro; `text/csv` para los archivos de los informes;
  `application/xml` para el archivo de un lote, el contenido de un archivo de liquidación y la respuesta del riel;
  ninguno para un `204`. Los errores se declaran como `4XX` y `5XX`, `application/problem+json`, con el esquema
  `Problem`: los miembros del RFC 9457, y los que agrega un tipo, que dice [el catálogo](../api/problems.md).
- Una lista cerrada es un enum con sus valores, en una respuesta y en un parámetro. El tipo de un origen sigue siendo
  una lista abierta, con su patrón.
- Un límite sale de la constante que el código aplica: el tamaño de página de cada lista, las líneas y los montos de un
  asiento, el vencimiento de una reserva, un plazo de liberación, los alcances de un token tomados de los permisos, los
  tipos de evento de un webhook tomados del catálogo de eventos. El documento no puede decir otro número que el código.
  Un límite que configura cada despliegue (el mínimo y el máximo de una dispersión, el máximo de un código QR, la
  política de contraseñas, la vida más larga de un token, el periodo más largo de un informe) se queda en la
  descripción, porque el documento es el mismo para cada despliegue.
- Donde dos manejadores comparten nombre, el identificador de la operación agrega su recurso (`listWallets`,
  `cancelPayout`) en lugar de un número que cambiaba con el orden de las clases.
- Las páginas de la referencia dicen cada respuesta declarada, y su comprobación falla cuando a un ejemplo grabado se le
  responde con un código o un tipo que su operación no declara.
- `access-denied` se queda en el catálogo como el último recurso de los filtros de seguridad, como ya dice: hoy no lo
  responde ninguna regla, y sin él un rechazo de los filtros que ningún otro tipo explica no tendría tipo.
- Si un campo puede ser `null` no se declara campo por campo. La referencia dice una vez que una respuesta escribe
  `null` en lugar de omitir un miembro, y las descripciones dicen cuándo; declararlo en cada esquema está en
  [la hoja de ruta](../roadmap.md).

## Consecuencias

- El documento cambió de 249 maneras que oasdiff cuenta como incompatibles, cada una declarada en
  [los cambios declarados](../api/declared-changes.md): la API ya respondía y rechazaba lo mismo.
- Un manejador que responde otro código u otro tipo lo dice en su `@ApiResponse`; la prueba de los contratos de la pila
  falla cuando lo que sirve la API no es el documento del repositorio.
- Un programa cliente generado a partir del documento espera lo que de verdad se le responde, y rechaza antes de
  enviarlo un valor que la API rechazaría.
