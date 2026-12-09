# 45. El worker reúne los módulos cuyos puntos de entrada usan sus trabajos

[English](../../adr/0045-worker-assembles-modules.md) <!-- source: sha256 edbce5597d328817 -->

- Estado: aceptada; reemplaza [ADR 27](0027-worker-runs-module-jobs.md)
- Fecha: 26 de noviembre de 2026

## Contexto

El ADR 27 mantenía autónomos los trabajos del worker: cada paquete `jobs` era dueño de su SQL y nunca entraba en
`internal`. Los trabajos de los pagos no pueden serlo: completar un pago cuya confirmación se perdió registra un
asiento a través de `Ledger`, resolver una devolución captura o libera una reserva a través de `Holds`, y los dos leen
las billeteras a través de `WalletDirectory`. Las mismas reglas deben aplicarse, sea la API o el worker quien registre
el asiento.

## Opciones consideradas

1. Copiar en los trabajos la lógica que registra los asientos.
2. Hacer que los trabajos llamen a la API por HTTP.
3. Dejar que el worker reúna los paquetes `internal` de los módulos cuyos puntos de entrada usan sus trabajos, nunca
   sus paquetes `web`.

## Decisión

La opción 3. El worker escanea `common`, su propio paquete, `ledger.jobs`, `payments.jobs` y los paquetes `internal`
de accounts, ledger y payments. La seguridad web y JPA no se encienden, así que nada de lo que reúne puede necesitar
el JPA de identity (el módulo payments lee los nombres de las organizaciones a través de un `OrganizationNames`
opcional). Los trabajos pueden usar los servicios internos de su propio módulo. Cada trabajo se sigue encendiendo
con un parámetro que solo fija el worker (`ledger.payments.jobs.enabled`).

## Consecuencias

- Un solo camino del código registra cada tipo de asiento, igual desde la API que desde el worker.
- El worker carga más beans de los que ejecuta; ninguno de ellos atiende HTTP.
- Un módulo que agregue un bean interno que necesite el JPA de identity detendría el worker al arrancar, y no en
  silencio.
