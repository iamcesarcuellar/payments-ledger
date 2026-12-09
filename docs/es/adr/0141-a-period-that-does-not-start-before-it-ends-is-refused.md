# 141. Se rechaza un periodo que no empieza antes de terminar

[English](../../adr/0141-a-period-that-does-not-start-before-it-ends-is-refused.md) <!-- source: sha256 5fc08679ac69f1b2 -->

- Estado: aceptada
- Fecha: 1 de diciembre de 2026

## Contexto

Las listas y los reportes reciben un periodo [from, to). Los reportes, el resumen de los movimientos de una cuenta y la
lista de asientos rechazaban un periodo que no empezaba antes de terminar, cada uno con su propia frase; las listas de
movimientos, de pagos y de dispersiones lo aceptaban y respondían una página vacía. Un programa cliente no podía
distinguir un periodo que escribió al revés de un periodo sin nada adentro.

## Opciones consideradas

1. Responder una página vacía en todas partes: un periodo que termina antes de empezar no contiene nada.
2. Rechazarlo en todas partes, con un solo problema.

## Decisión

Opción 2. Cada lista y cada reporte que recibe un periodo rechaza uno cuyo `from` no es anterior a su `to` con el mismo
problema: `400 invalid-parameter` sobre el parámetro `to`, con una sola frase, mediante una sola comprobación en el
módulo common. Una lista sin `to` no tiene fin y acepta cualquier `from`; un resumen o un reporte sin `to` termina
ahora, así que su `from` debe ser anterior a ahora.

## Consecuencias

- Un periodo escrito al revés se avisa de inmediato, sea cual sea la lista o el reporte que lo lea.
- Un programa cliente que enviaba esos periodos a una lista y esperaba una página vacía ahora recibe 400.
