# 149. La cobertura se mide en cada corrida de las pruebas, y solo el núcleo del dinero tiene umbrales

[English](../../adr/0149-coverage-is-measured-on-every-run-and-gates-the-money-core.md) <!-- source: sha256 c6e3639ad1c5f5e2 -->

- Estado: aceptada; modificada por [ADR 272](0272-a-short-front-page-that-leads-to-its-proofs.md)
- Fecha: 1 de diciembre de 2026

## Contexto

La cobertura se mide en el backend y en el panel, y un comando la escribe en el README, sin ningún servicio externo.
Solo el núcleo del dinero (ledger, payments, payouts, pricing y reconciliation) tiene umbrales, de líneas y de ramas.
Las pruebas del backend viven en un módulo propio (ADR 123) y corren en una sola JVM, así que ningún módulo del
producto tiene pruebas propias que medir.

## Opciones consideradas

1. El reporte de JaCoCo por módulo, a partir de las pruebas propias de cada módulo: vacío, ya que los módulos no
   tienen ninguna.
2. El agente de JaCoCo en la única JVM de las pruebas, y su reporte agregado sobre cada módulo del que depende el
   módulo de las pruebas.
3. Un servicio externo de cobertura: descartado, ya que el repositorio no usa ninguno.

## Decisión

La opción 2, con JaCoCo 0.8.16; y la cobertura V8 de Vitest para el panel.

- `make coverage` corre cada conjunto de `make test` con el agente de JaCoCo (el perfil `coverage` del módulo de las
  pruebas), luego las pruebas unitarias del panel con su cobertura, y luego `deploy/test/coverage.sh`, que escribe la
  tabla en el README entre sus dos marcadores y falla cuando un módulo del núcleo del dinero está por debajo de uno de
  sus umbrales. El CI lo corre en cada cambio (ADR 150).
- El módulo de las pruebas depende de los módulos del producto en el ámbito de compilación, aunque solo contiene
  pruebas: el reporte agregado de JaCoCo cubre los módulos de los que un módulo depende en ese ámbito, nunca en el
  ámbito de pruebas.
- Los umbrales están en `deploy/test/coverage-thresholds.txt`, una línea por módulo del núcleo: líneas y ramas. Cada
  uno es el valor que midió el módulo cuando se fijó el umbral, redondeado hacia abajo a un múltiplo de cinco, y nunca
  por debajo del 80 % de líneas y del 70 % de ramas; el script rechaza un módulo fuera del núcleo, un módulo del
  núcleo que falte, y un umbral por debajo de ese piso o que no sea múltiplo de cinco. Un umbral se sube a mano cuando
  la cobertura crece; nunca se baja para que un cambio pase.
- Lo que se mide: cada conjunto de `make test`, contra la base de datos de pruebas. Lo que no se mide: las pruebas de
  la pila completa y las pruebas del panel en un navegador, que corren los servicios en contenedores propios. La fila
  del panel cuenta solo sus pruebas unitarias.
- Cuando el módulo payouts midió por primera vez por debajo del piso de ramas, se escribieron pruebas para lo que
  ninguna prueba alcanzaba (la liquidación del comercio a lo largo de cada paso de una dispersión, los parámetros de
  las dispersiones), y se quitó un método que nada llamaba.

## Consecuencias

- El código propio del worker y del simulador solo corre en la pila completa (los consumidores de Kafka, el riel y el
  banco simulados como servicios), así que sus cifras son bajas; se publican tal como son, sin umbral.
- La cobertura cuenta las líneas y las ramas que corrieron las pruebas, no si las pruebas las comprobaron: muestra lo
  que las pruebas nunca alcanzan, no que lo que alcanzan esté bien.
- Un cambio que lleva el núcleo por debajo de un umbral trae sus pruebas con él.
- Algunas ramas solo corren en algunas corridas (una carrera se resuelve de una forma o de otra), así que una medida
  se puede mover un poco entre corridas; los umbrales se redondean hacia abajo para dejar ese margen.
