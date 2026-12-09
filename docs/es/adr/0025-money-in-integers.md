# 25. El dinero en enteros de la unidad menor, con límites que caben en un número JSON

[English](../../adr/0025-money-in-integers.md) <!-- source: sha256 db8c1f0d466a8be7 -->

- Estado: aceptada; modificada por [ADR 28](0028-holds-set-aside-in-the-balance.md) y [ADR 132](0132-the-turnover-limit-of-accounts-moved-by-deltas.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Los montos deben ser exactos: sin redondeos, sin fracciones binarias, sin desbordamientos silenciosos. Viajan hasta
los navegadores, cuyos números JSON son dobles IEEE: los enteros solo son exactos hasta 2^53 - 1.

## Opciones consideradas

1. Números decimales (`numeric` en la base de datos, `BigDecimal` en Java, cadenas decimales en JSON).
2. Punto flotante.
3. Enteros de la unidad menor de cada moneda (centavos para COP), `bigint` en la base de datos, `long` en Java y
   enteros JSON en la API, con límites elegidos para que cada valor quepa en un número JSON.

## Decisión

Opción 3. La tabla de monedas dice cuántos decimales tiene su unidad menor.

- El monto de una línea: de 1 a 999 999 999 999 999 (10^15 - 1). El total de un asiento en cada moneda: el mismo
  límite. El total acumulado de débitos de una cuenta, y el de créditos: como mucho 2^53 - 1. Cada límite es una
  restricción check además de una comprobación en Java; pasarse de uno es el error `amount-out-of-range`.
- Un desbordamiento siempre es un error: la aritmética de `bigint` lanza un error en PostgreSQL, y Java suma con
  `Math.addExact`. Nada da la vuelta.
- Un decimal donde se espera un entero se rechaza (`accept-float-as-int` apagado), nunca se trunca.
- Los totales de las cuentas agrupadoras llevan solo el saldo: los totales acumulados, sumados sobre todas las
  billeteras, saldrían del rango exacto.
- El panel convierte los montos en BigInt antes de cualquier operación aritmética y arma el texto decimal a partir de
  los dígitos.

## Consecuencias

- Aritmética exacta en todas partes, y cada valor que devuelve la API es exacto en JavaScript.
- Una cuenta puede mover unos 90 billones de pesos de cada lado durante su vida; cerrar periodos (un cierre mensual)
  reiniciaría por periodo los totales acumulados mucho antes de eso.
- Los programas cliente hacen ellos mismos la conversión a unidades mayores y desde ellas, con los decimales de la
  moneda.
