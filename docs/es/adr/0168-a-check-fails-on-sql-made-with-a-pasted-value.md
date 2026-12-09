# 168. Una comprobación falla ante el SQL armado con un valor pegado

[English](../../adr/0168-a-check-fails-on-sql-made-with-a-pasted-value.md) <!-- source: sha256 1d098b3053ae4d3b -->

- Estado: aceptada
- Fecha: 2 de diciembre de 2026

## Contexto

El camino del dinero es SQL explícito (ADR 13), y cada valor entra como un parámetro con nombre. Sin embargo,
algunos textos se arman por partes: una cláusula de bloqueo que se agrega a una consulta, una lista de marcadores
para un `IN`, un filtro que puede faltar, una constante unida a otra. Nada hacía cumplir la regla: un valor pegado
en un texto pasaría la revisión y las pruebas, y solo el análisis de CodeQL de los flujos que vienen de las
solicitudes, que corre en el CI, podría notarlo más tarde.

## Opciones consideradas

1. La revisión.
2. Un analizador estático que conozca SQL: los gratuitos conocen `JdbcTemplate` pero no `JdbcClient`, que es el que
   más usa el producto.
3. Una prueba propia que lee cada archivo fuente principal, encuentra cada lugar que le entrega texto SQL a la base
   de datos (`JdbcClient`, las plantillas de Spring, JDBC y JPA), y falla salvo que el texto esté hecho solo de
   literales, constantes, las ramas de una condición, índices de ciclos, y variables locales, builders o parámetros
   de métodos privados que solo reciben piezas así.

## Decisión

La opción 3, `SqlTextTest`, junto a CodeQL. La comprobación enmascara las cadenas y los comentarios, así que su
contenido nunca cuenta; se prueba a sí misma con muestras de SQL correcto y de SQL con un valor pegado; y otro caso
escribe por la API valores que llevan SQL y los vuelve a leer sin cambios. Los pocos textos armados que encontró se
reescribieron para que la regla se cumpla sin excepciones: el límite de la sesión del publicador se fija con
`set_config` y un parámetro, los conteos de la bandeja de salida nombran sus campos JSON como parámetros, y las
devoluciones y las cuentas solo juntan constantes.

## Consecuencias

- Una forma nueva de armar SQL hace fallar la comprobación hasta que se escribe con constantes y parámetros, o hasta
  que, en el mismo cambio, se le enseña la forma nueva a la comprobación, con una muestra propia.
- La comprobación lee texto, no tipos: ante la duda, falla, y encuentra más de 400 lugares donde el SQL sale del
  código.
