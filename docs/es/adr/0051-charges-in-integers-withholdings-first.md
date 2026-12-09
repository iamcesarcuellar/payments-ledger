# 51. Los cargos se calculan en enteros, cada uno redondeado con la mitad hacia arriba, y las retenciones van primero si no caben

[English](../../adr/0051-charges-in-integers-withholdings-first.md) <!-- source: sha256 d1b6835313718824 -->

- Estado: aceptada
- Fecha: 26 de noviembre de 2026

## Contexto

El pago de un comercio paga una comisión (un porcentaje del monto más una parte fija, dentro de un mínimo y un máximo
opcionales), el IVA sobre esa comisión, y un cargo por cada regla de retención encendida, cada uno un
porcentaje del monto. Los montos llegan a 10^15 unidades menores y deben seguir siendo exactos (ADR 25). En los
pagos pequeños, los cargos pueden no caber: una parte fija de COP 300 sobre un pago de COP 100 dejaría la billetera
por debajo de cero.

## Opciones consideradas

1. Aritmética decimal (`BigDecimal`) sobre porcentajes escritos como decimales.
2. Punto flotante.
3. Solo enteros: porcentajes en milésimas de punto porcentual, cada cargo redondeado por sí solo con la mitad hacia
   arriba, y un orden fijo para que los cargos quepan en el monto.

## Decisión

La opción 3.

- **Porcentajes.** Enteros de 0 a 100.000 milésimas de punto porcentual (1,2 % es 1.200, 19 % es 19.000); las reglas
  de retención, desde 1. El porcentaje de un monto divide el monto en un múltiplo de 100.000 y un resto, para
  que ningún producto pase de 10^15: `whole × rate + (rest × rate + 50000) / 100000`, que es el resultado exacto
  redondeado con la mitad hacia arriba.
- **Cada cargo por sí solo.** La comisión es su porcentaje del monto, redondeado, más su parte fija, y luego se
  mantiene dentro de su mínimo y su máximo; su IVA es el porcentaje de IVA de esa comisión redondeada; cada retención
  es su porcentaje del monto.
- **Cuando no caben.** El neto nunca queda por debajo de cero. Las retenciones van primero; la comisión se reduce a la
  mayor comisión que, con su propio IVA, cabe en lo que ellas dejan (una comisión más su IVA nunca disminuye cuando
  la comisión crece, así que una búsqueda binaria la encuentra). Si las retenciones solas no caben, lo que el
  redondeo puede causar por unos pocos centavos, se toman en un orden fijo, el orden en que se crearon sus reglas, y
  cada una se recorta a lo que queda. La anotación guarda lo que dio el porcentaje y lo que se cobró (ADR 50).
- **Cero.** Un cargo de cero se escribe, pero no deja ninguna línea en el asiento; un neto de cero no deja nada que
  apartar (ADR 54) ni que devolver desde la billetera (ADR 55).
- **Límites.** Como mucho, diez reglas de retención están encendidas a la vez: con la comisión y su IVA, el asiento de
  un pago tiene entonces 26 líneas, muy por debajo de las 100 que puede tener un asiento (ADR 21). Los porcentajes
  de las reglas encendidas suman como mucho 100 %. Las dos cosas se comprueban en el código bajo el bloqueo de
  tarifas, y otra vez con un trigger diferido.
- **Porcentajes de ejemplo.** El porcentaje general del IVA en Colombia es 19 % (artículo 468 del Estatuto
  Tributario). El artículo 476 lista los servicios excluidos; su numeral 28 excluye las comisiones recibidas por el
  uso de tarjetas de crédito y débito, que no es el caso de este riel, donde no hay tarjetas. Por eso, el IVA de
  ejemplo sobre la comisión es 19 %; el porcentaje se puede configurar, cero incluido, y si una comisión está gravada,
  excluida o exenta es una decisión tributaria de quien opera el producto. El artículo 1.3.2.1.8 del Decreto 1625
  de 2016 (el Decreto Único Reglamentario en Materia Tributaria) fija una retención en la fuente por renta de 1,5 %
  para las ventas pagadas mediante sistemas de tarjetas de crédito y débito. La regla de retención de ejemplo toma
  ese porcentaje solo para mostrar el mecanismo: no dice que los pagos de este riel estén sujetos a ella. Ninguna
  organización empieza con reglas de retención (solo los datos de demostración encienden una, y su nombre dice que
  es un ejemplo), y cada organización decide, como asunto tributario propio, qué retenciones se le aplican. Normas
  consultadas en noviembre de 2026.
- **Cifras calculadas,** con una comisión de 1,20 % más COP 300, un IVA de 19 % y una retención de 1,5 %, en
  centavos: 1 234 567 paga una comisión de 44 815, un IVA de 8 515 y una retención de 18 519, neto 1 162 718;
  1 000 100 paga 42 001, 7 980 y 15 002, neto 935 117; 10 000 paga primero la retención de 150, y luego la comisión
  se reduce de 30 120 a 8 277, con un IVA de 1 573, neto 0.

## Consecuencias

- Cada cifra es exacta y se puede reproducir a partir de la base, el porcentaje y la versión de la anotación.
- Redondear cada cargo por sí solo puede dar un centavo de diferencia frente a redondear su suma; esa es la regla, no
  un error.
- Una comisión se puede recortar por debajo de su mínimo cuando un pago no la soporta; los pagos en los que pasó se
  cuentan (`ledger.pricing.fee.reduced`).
