# 27. El worker corre los trabajos de fondo de los módulos y no ofrece ninguna API

[English](../../adr/0027-worker-runs-module-jobs.md) <!-- source: sha256 a00948e49fba7f75 -->

- Estado: reemplazada por [ADR 45](0045-worker-assembles-modules.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Incorporar los deltas de saldo y borrar las claves de idempotencia vencidas deben correr fuera de la API, en
`ledger-worker`. Los trabajos viven en sus módulos, que traen consigo al classpath la maquinaria de la API
(controladores, seguridad web, JPA), y el worker no debe exponer nada de eso.

## Opciones consideradas

1. Correr los trabajos dentro de la API.
2. Mover el código de los trabajos al servicio del worker.
3. Dejar cada trabajo en su módulo, en un paquete `jobs`, encendido por un parámetro que solo fija el worker; el
   worker escanea solo esos paquetes y deja apagadas la seguridad web y JPA.

## Decisión

Opción 3. El paquete de primer nivel de un módulo es su API pública; `internal`, su implementación; `web`, sus
adaptadores HTTP; y `jobs`, sus trabajos de fondo, autónomos (no entran en `internal`). La configuración de los
trabajos del libro mayor solo está activa con `ledger.balances.folding.enabled`; la purga de las claves vencidas,
solo con `ledger.idempotency.purge.enabled`. El worker escanea `common`, su propio paquete y `ledger.jobs`, habilita
la programación de tareas y excluye las autoconfiguraciones de Spring Security y de JPA que, si no, encenderían las
dependencias de los módulos.

## Consecuencias

- La API nunca incorpora ni purga, y el worker solo responde en sus endpoints de salud.
- El SQL de un trabajo vive con las tablas que toca, en el módulo al que pertenecen.
- Cada paquete de trabajos nuevo se agrega de forma explícita al escaneo del worker.
