# 110. Los límites de los reportes

[English](../../adr/0110-the-limits-of-reports.md) <!-- source: sha256 5f79ebdf0b217d34 -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

Un reporte lee un periodo del libro mayor o de la proyección. Sin límites, una sola solicitud podría leer años
de líneas o armar en memoria una respuesta de millones de filas.

## Opciones consideradas

1. Sin límites.
2. Límites por reporte, en cada módulo.
3. Dos límites que comparten todos los reportes, como parámetros: el periodo más largo y la mayor cantidad de filas de
   una respuesta.

## Decisión

La opción 3, bajo `ledger.reports`: `max-period` (366 días) y `max-rows` (100.000). Un reporte pide su inicio; su fin,
si se omite, es ahora. Un periodo más largo se rechaza con 422 `report-period-too-long`, y una respuesta con más
filas, con 422 `report-too-many-rows`; cada uno nombra el límite, y un CSV se rechaza antes de su primer byte. El
JSON del extracto va por páginas, así que el límite de filas acota su CSV; el balance de prueba cuenta sus cuentas; la
liquidación del comercio, sus operaciones. Cada reporte se cuenta por reporte, formato y resultado, con sus filas, sus
bytes y su tiempo (`ledger.reports.*`).

## Consecuencias

- Ningún reporte puede ocupar por mucho tiempo la memoria de la API ni una conexión de la base de datos.
- Lo que cuesta: un periodo más largo se pide por partes; no hay reportes en segundo plano, programados ni en PDF.
