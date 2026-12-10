# 208. Ninguna señal por organización

[English](../../adr/0208-no-signal-by-organization.md) <!-- source: sha256 5d37fba1edafce4c -->

- Estado: aceptada
- Fecha: 4 de diciembre de 2026

## Contexto

El libro mayor atiende a muchas organizaciones desde un solo despliegue. Quien opera el producto y ve una falla quiere
saber a quién afecta: la invariante de qué organización no se cumple, la conciliación de quién tiene diferencias, los
eventos de quién esperan. Una métrica etiquetada con la organización lo responde de inmediato en un tablero.

Una etiqueta así crece con cada cliente: cada organización multiplica cada serie que la lleva, y el contenedor de
observabilidad, dimensionado para el producto, guardaría tantas series como clientes tenga el negocio (ADR 207). El
identificador de una organización es además un dato de un cliente, del que la telemetría se mantiene libre (ADR 215), y
viajaría a todo lo que guarde y reenvíe las métricas.

## Opciones consideradas

1. Etiquetar con su identificador las métricas que tienen que ver con una organización.
2. Etiquetar solo las organizaciones con más actividad, y las demás como «other».
3. Ninguna métrica lleva una organización: las métricas cuentan cuántas organizaciones están en un estado, y a quién
   afecta una falla se lee donde ya están los datos.

## Decisión

La opción 3. Ninguna métrica, ni ninguna etiqueta de una, nombra una organización, un usuario, una billetera, una
cuenta, un pago, un asiento o una llave. Donde una falla es por organización, la métrica cuenta las organizaciones en
ese estado, etiquetada por la regla o la parte que falla: `ledger.invariants.failing` por invariante,
`ledger.reconciliation.unexplained.organizations`, los eventos fallidos de los consumidores por consumidor. A quién
afecta se lee en los lugares propios del producto, con el acceso que el producto ya controla:

- el panel, que le muestra a cada organización su propia conciliación, sus extractos y su salud;
- `make invariants ORGANIZATION=<id>`, los comandos de los sellos y los de los eventos, que nombran las organizaciones
  que tienen la falla;
- los registros y las trazas del momento, que llevan los identificadores de los eventos que manejan y se quedan dentro
  de la propia observabilidad de quien opera el producto, con su conservación de los datos (ADR 216).

El catálogo de señales (docs/operations/signals.md) lista lo que nunca es una etiqueta, y la comprobación de las series
falla ante una etiqueta fuera del catálogo o por encima de su límite (ADR 207).

La opción 1 hace del número de series una función del número de clientes y mete identificadores de clientes en las
métricas. La opción 2 todavía nombra a los clientes más grandes, y su «top» cambia las series a medida que cambia su
actividad.

## Consecuencias

- El número de series no crece con el número de organizaciones: la comprobación de las series lo mide contra un tope
  que se cumple para cualquier número de ellas.
- Un tablero dice que una invariante no se cumple en dos organizaciones, no en cuáles; las guías de respuesta dicen qué
  comando las nombra.
- Una vista por organización para quienes operan el producto, si alguna vez hace falta, va en el producto (el panel y
  su API, con sus roles), no en las métricas.
