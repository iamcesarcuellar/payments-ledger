# 19. Los códigos del plan de cuentas inicial no siguen ningún catálogo oficial

[English](../../adr/0019-starter-chart-codes-follow-no-official-catalogue.md) <!-- source: sha256 e4a371e91e63bf5a -->

- Estado: aceptada
- Fecha: 26 de noviembre de 2026

## Contexto

El plan de cuentas inicial (ADR 16) numeraba sus cuentas de sistema 1105, 1110, 2105, 2205, 2305, 3105, 4105, 5105 y
así sucesivamente. Esos códigos tienen la forma de las cuentas del PUC de Colombia, y allí casi todos significan otra
cosa: en el PUC, 1105 es caja y 2205 es proveedores nacionales. El plan ya decía que no es el PUC, pero quien conozca
el PUC leería los códigos como errores. Todavía no existe ningún asiento, así que los códigos aún pueden cambiar sin
costo.

## Opciones consideradas

1. Los códigos propios del PUC para cada cuenta de sistema.
2. Códigos con la forma de los del PUC, con significados propios del producto (el plan tal como estaba).
3. Una numeración propia del producto que no se parece a ningún catálogo.

## Decisión

Opción 3. Cada clase conserva su millar redondo (de 1000 a 5000), cada cuenta de sistema toma una centena redonda
dentro de su clase, y la segunda moneda de la misma cuenta toma el número siguiente: 1100, compensación del riel; 1200
y 1201, banco de dispersiones en COP y en USD; 2100 y 2200, las cuentas agrupadoras de billeteras; 2300 y 2301,
dispersiones en tránsito; 2400, IVA por pagar; 2500, retenciones por pagar; 3100, capital; 4100, ingresos por
comisiones; 5100, gastos del riel; 5200 y 5201, gastos bancarios; 5300, ajustes de conciliación. Los nombres, las
clases, las funciones de sistema y las monedas quedan como estaban, y también la versión del catálogo (1).

Ninguna migración lleva el cambio: el catálogo vive en el código y se escribe cuando se crea cada organización,
no se ha desplegado ninguna base de datos, y la local se crea de nuevo una vez.

## Consecuencias

- Nadie puede confundir una cuenta de sistema con una cuenta del PUC que significa otra cosa.
- Las cuentas de las billeteras toman los nuevos códigos de sus cuentas agrupadoras (`2100.0000001`, `2200.0000001`);
  las cuentas que crea una organización conservan el código de su cuenta superior, un punto y un segmento.
- Hacer corresponder el plan con un catálogo oficial, si algún reporte llega a necesitarlo, es una tabla aparte, no
  los códigos.
