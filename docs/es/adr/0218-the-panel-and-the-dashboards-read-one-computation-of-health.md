# 218. El panel y los tableros leen un solo cálculo de la salud

[English](../../adr/0218-the-panel-and-the-dashboards-read-one-computation-of-health.md) <!-- source: sha256 ffa09893740d7c87 -->

- Estado: aceptada
- Fecha: 4 de diciembre de 2026

## Contexto

La pantalla de salud del panel muestra el estado de la bandeja de salida, de cada consumidor, de la proyección de
movimientos y de cada trabajo de fondo: ok, attention o bad, según umbrales (ADR 116, 186). El controlador del endpoint
de salud calculaba él mismo esos estados, a partir de lo que el worker y el publicador guardan en la base de datos.

Los tableros y dos de los objetivos (ADR 209) necesitan los mismos estados. Escritos otra vez en PromQL, a partir de
los medidores en bruto, los umbrales vivirían en dos lugares, y la pantalla y los tableros dirían cosas distintas
apenas uno cambiara, o en el borde de un umbral, o con un valor medido con unos segundos de diferencia.

## Opciones consideradas

1. Calcular otra vez los estados en las reglas de Prometheus a partir de los medidores en bruto.
2. Sacar el cálculo del controlador a un solo componente, `SystemHealth`, que el endpoint lee para el panel y un
   medidor lee para los tableros.

## Decisión

La opción 2. `SystemHealth.measure(now)` calcula el estado de cada parte con los umbrales de la configuración; el
endpoint de salud responde a partir de él, y `HealthMetrics`, solo mientras se exporta la telemetría, publica el estado
de cada parte como `ledger.health.state{part, name}` (0 ok, 1 attention, 2 bad) cada 15 segundos. Los estados de los
tableros, los objetivos `event-backlog` y `background-work`, y las alertas `SealsNotAdvancing` y
`ReconciliationNotRunning` leen ese medidor. `HealthMetricsTest` exige que las filas del medidor sean exactamente las
partes de la pantalla, cada una en el estado de la pantalla.

El que manda es el cálculo de la API. Las cifras en bruto que los tableros muestran al lado de los estados (el atraso
de un consumidor, los eventos que esperan en la bandeja de salida) vienen de las mismas mediciones que guarda la base
de datos (el monitor de atraso del worker escribe su tabla y sus medidores a la vez; el publicador mide la bandeja de
salida que lee), tomadas en sus propios momentos: un tablero puede mostrarlas con unos segundos de diferencia respecto
de la pantalla, nunca con otro juicio.

El panel nunca lee una métrica: con la observabilidad apagada, su pantalla de salud es la misma.

La opción 1 mantiene dos copias de cada umbral.

## Consecuencias

- Un umbral cambia en un solo lugar, la configuración que lee el cálculo, y la pantalla, los tableros, los objetivos y
  las alertas lo siguen.
- El medidor lo mide la API, que lee la base de datos; cuando la API está caída, los estados se detienen, y los
  objetivos no juzgan los momentos que nadie midió (ADR 209).
