# 289. La referencia de la API se escribe desde el documento, en cada idioma

[English](../../adr/0289-the-api-reference-is-written-from-the-document.md) <!-- source: sha256 2ab8331ad6d53f26 -->

- Estado: aceptada; modificada por [ADR 297](0297-the-document-declares-what-the-api-answers.md)
- Fecha: 9 de diciembre de 2026

## Contexto

El documento OpenAPI dice todo lo que necesita un cliente ([ADR 287](0287-the-api-is-described-beside-its-code.md)),
pero GitHub no lo dibuja: sin una herramienta, nadie lo lee. La referencia tiene que leerse en GitHub, sin un sitio ni un
servicio; en inglés y en español
([ADR 282](0282-every-document-has-its-spanish-pair-and-make-lint-keeps-them-together.md)); y desde una sola fuente, para
que no pueda decir otra cosa que el documento. La API sirve su documento solo en inglés.

## Opciones consideradas

1. Una página que dibuja el documento con un visor, alojada o servida por la pila.
2. Páginas escritas a mano desde el documento.
3. Páginas en Markdown escritas por una orden desde el documento, los ejemplos grabados
   ([ADR 288](0288-the-reference-examples-are-recorded-calls.md)) y el español de cada texto, guardado en un archivo
   propio; y una comprobación de que son las que la orden escribe hoy.

## Decisión

La opción 3. `make api-reference` (Node sin paquetes, en el contenedor de las comprobaciones de los documentos) escribe
`docs/api/reference`: un índice, con los grupos, cómo leer una página y los errores que puede responder toda operación de
un tipo, dichos una vez; y una página por cada grupo del documento. Cada operación tiene su propia sección, cuya ancla es
su método y su ruta: su resumen, lo que hace, quién puede llamarla (su permiso, y si puede un token, una sesión o la firma
del riel), si lee un `Idempotency-Key`, si pagina, sus parámetros, los campos que lee y los que responde (cada uno con su
tipo, si es obligatorio y su descripción), los tipos de problema que puede responder, con enlaces al catálogo, y su
ejemplo: la llamada como un `curl` que se puede copiar, y la respuesta, con cada lista cortada a sus primeros elementos y
un enlace al archivo entero.

El español de cada texto vive en `docs/es/api/translations`: un archivo por cada grupo, por operación y por campo, cada
texto con su inglés junto a su español, y uno para lo que comparte todo el documento. Desde ellos y el documento, la misma
orden escribe `docs/es/api/reference` con la misma estructura, y `docs/es/api/openapi.json`, el documento en español,
para quien lo quiera en una herramienta; la API sigue sirviendo el inglés. Cuando cambia un texto en inglés, su español
queda marcado como el de un inglés anterior hasta que alguien lo revisa. Los títulos en español de los errores son los
del panel.

`make lint` falla cuando una página, o el documento en español, no es la que escribe hoy la orden; cuando un texto en
inglés no tiene español, tiene uno desactualizado o uno que dice otro código, otros números u otros enlaces; y cuando las
páginas de un idioma no son pares de las del otro.

## Consecuencias

- La referencia dice lo que dice el documento, en los dos idiomas, y cambia con él: un cambio de la API sin sus páginas
  hace fallar `make lint`.
- Quien cambia una descripción en el código corre `make api-reference` y escribe su español en las traducciones.
- Las páginas son largas, tanto como las operaciones que muestran; cada tabla se limita a los campos de una operación.
- No hay más búsqueda que la de GitHub, ni manera de probar una llamada desde la página: el ejemplo es una orden para
  copiar.
