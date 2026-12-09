# 236. La actualización de los planes de cuentas corre cada minuto, no solo cuando arranca la API

[English](../../adr/0236-the-chart-upgrader-runs-every-minute.md) <!-- source: sha256 ae389bf0c4ef4ac3 -->

- Estado: aceptada; modifica [ADR 16](0016-starter-chart-with-the-organization.md)
- Fecha: 5 de diciembre de 2026

## Contexto

Cada plan de cuentas guarda la versión del catálogo inicial con la que se escribió, y la API llevaba cada plan a la
versión actual cuando arrancaba ([ADR 16](0016-starter-chart-with-the-organization.md)). Durante un cambio de versión,
las dos versiones corren a la vez: la versión anterior sigue creando organizaciones, con su catálogo más viejo, después
de que arrancó la API de la versión nueva. Sus planes se quedarían una versión atrás hasta el siguiente arranque de una
API, que en la forma azul-verde es el siguiente cambio de versión.

## Opciones consideradas

1. Dejarlos para el siguiente arranque.
2. Una migración de la base de datos que agregue las cuentas nuevas: el catálogo existe en el código, una sola vez, y
   una migración lo repetiría en SQL.
3. La API corre otra vez la misma actualización, con una espera fija, mientras está en marcha.

## Decisión

La opción 3. Después de su actualización al arrancar, la API la corre otra vez cada minuto
(`ledger.accounts.upgrade-charts-every`). Toma en tandas los planes que van por detrás del catálogo, con
`FOR UPDATE SKIP LOCKED`, así que las API de las dos versiones pueden correrla a la vez; una API de la versión
anterior, cuyo catálogo es más viejo, no encuentra nada que hacer.

## Consecuencias

- Una organización creada por la versión anterior durante un cambio tiene el plan de la versión nueva en un minuto como
  mucho.
- Cada ronda lee los planes que van por detrás del catálogo; cuando no hay ninguno, cuesta solo esa lectura.
- `ChartCaughtUpTest`, uno de los casos límite del backend, deja un plan una versión atrás y exige que la API que está
  corriendo lo ponga al día sin reiniciarse.
