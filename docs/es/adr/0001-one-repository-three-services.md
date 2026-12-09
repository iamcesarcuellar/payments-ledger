# 1. Un repositorio, tres servicios de Java y un panel aparte

[English](../../adr/0001-one-repository-three-services.md) <!-- source: sha256 820124d7a5fac078 -->

- Estado: aceptada
- Fecha: 26 de noviembre de 2026

## Contexto

El producto necesita un núcleo de escritura y lectura, consumidores de fondo, un riel de pagos simulado y un panel
de operaciones. Las piezas evolucionan juntas: un contrato de eventos, una migración y la pantalla que lo muestra
suelen cambiar en el mismo commit. Todo el sistema tiene que correr en un solo portátil.

## Opciones consideradas

1. Un repositorio con un backend de Maven de varios módulos (tres servicios desplegables) y un panel en React.
2. Un microservicio por dominio (cuentas, libro mayor, pagos, dispersiones, tarifas, conciliación, webhooks), cada
   uno con su propio repositorio o carpeta, su base de datos y su flujo del CI.
3. Una sola unidad desplegable que lo hace todo, incluidos los consumidores y el simulador.

## Decisión

La opción 1. `ledger-api` contiene el núcleo de escritura y lectura (y, más adelante, el publicador de la bandeja de
salida); `ledger-worker` ejecuta los consumidores; `rail-simulator` hace de riel y de banco. El código de dominio
vive en módulos de Maven simples que los servicios ensamblan. El panel es una aplicación aparte, en `web/`, con su
propio Dockerfile, y habla con el backend solo a través de la API HTTP.

## Consecuencias

- Una compilación, una versión y una revisión para un cambio que cruza módulos.
- Los servicios escalan y fallan por separado donde importa: los consumidores y el simulador se pueden matar sin que
  la API se caiga.
- Los módulos de dominio siguen siendo separables: llevar uno a su propio servicio más adelante significa mover un
  módulo, no desenredar un monolito. Sus fronteras se deben hacer cumplir de forma explícita (ver el ADR 2).
- Los tres servicios de Java comparten un Dockerfile, así que sus imágenes se construyen con las mismas capas.
