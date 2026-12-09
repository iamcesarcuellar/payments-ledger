# 273. Diagramas como texto, generados donde se puede

[English](../../adr/0273-diagrams-as-text-generated-where-they-can-be.md) <!-- source: sha256 fe584ca0e3e32320 -->

- Estado: aceptada; modifica [ADR 148](0148-static-analysis-every-warning-is-an-error.md)
- Fecha: 8 de diciembre de 2026

## Contexto

Los documentos no tenían ningún diagrama de la arquitectura. Uno dibujado a mano está bien el día en que se dibuja;
desde ese día nadie lo sabe, y un lector que lo encuentra mal una vez deja de creerle al resto.

## Opciones consideradas

1. Imágenes exportadas de una herramienta de dibujo: nada las puede comprobar.
2. Un lenguaje de diagramas con un programa propio (PlantUML, Graphviz), y sus imágenes guardadas al lado: un
   programa más que correr, e imágenes que pueden diferir de su fuente.
3. Mermaid en el propio Markdown, que GitHub dibuja, todo a mano.
4. Mermaid, generado a partir del código donde el código tiene la respuesta, y a mano, con sus nombres comprobados,
   donde no la tiene.

## Decisión

La opción 4. `make diagrams` escribe estos, entre sus marcas, en cualquier documento que los tenga:

| Diagrama | De dónde sale |
| --- | --- |
| `pieces`: qué se despliega y quién habla con quién | los servicios y los parámetros de `compose.yaml`, y el servidor web del panel; las palabras son del script |
| `modules`: qué módulo usa a cuál | el `pom.xml` de cada módulo, sin las flechas que ya implican otras |
| `topics`: quién escribe cada tópico y quién lo lee | el catálogo de eventos, las clases que llaman a la bandeja de salida, y los consumidores del worker |
| `payment-states`, `payout-states` | los triggers de la base de datos que dejan que ocurra cada paso |

`make lint` (`diagrams`) falla cuando uno de ellos no es lo que da el código, o no está en ningún documento.

Los demás cuentan una idea: lo que rodea al sistema, el camino de un pago, un cambio de versión, la nube. Justo encima
de cada uno, un comentario nombra los archivos de donde salen sus nombres (`<!-- names: ... -->`); la comprobación
falla cuando un nombre no está en su archivo, y cuando el diagrama dice algo que parece un nombre del código y no está
listado.

En ellos no se escribe ningún color: GitHub les da el tema del lector.

## Consecuencias

- Un cambio de los módulos, los tópicos, los estados o la pila que deja atrás un diagrama no pasa `make lint`.
- El script lee el código por patrones, no como lo hace un compilador. Un tópico, un evento, un consumidor o un paso
  entre estados que no puede leer lo hace fallar. Una dirección de la pila escrita de una forma nueva quedaría por
  fuera, y solo lo vería quien lee el diagrama.
- Un diagrama a mano todavía puede contar una historia equivocada con los nombres correctos.
