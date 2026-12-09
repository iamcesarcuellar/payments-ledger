# 72. Un corte arma un lote con las dispersiones que ve cuando empieza

[English](../../adr/0072-a-cut-batches-what-it-sees.md) <!-- source: sha256 8e2847d5cecd0d52 -->

- Estado: aceptada; modifica [ADR 61](0061-batches-with-a-fixed-file-and-a-cutoff.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Un corte tomaba, ronda tras ronda, las dispersiones solicitadas antes de su instante cuya solicitud ya estaba
confirmada en ese momento. Mientras se solicitaban dispersiones al mismo tiempo, cada ronda encontraba las pocas que se
habían confirmado desde la ronda anterior, y un corte manual armó lotes de 49, 9, 2, 1, 1 y 1.

## Opciones consideradas

1. Mantener las rondas, y tomar solo las dispersiones solicitadas algún tiempo antes del corte.
2. Leer una vez, cuando empieza el corte, qué dispersiones están solicitadas, y agrupar en lotes exactamente esas.

## Decisión

La opción 2. Un corte lee las dispersiones solicitadas de la organización en una sola sentencia (aquellas cuya solicitud
ya está confirmada en ese momento), la más antigua primero, y arma un lote con ellas; solo cuando son más que el tamaño
de un lote arma más, cada uno de ese tamaño como mucho. Cada lote sigue siendo una transacción que bloquea el contador y
luego esas dispersiones (ADR 66); una dispersión cancelada mientras tanto queda por fuera, y un lote que se queda sin
ninguna no se arma. Una dispersión cuya solicitud se confirma después de que empezó el corte espera al corte siguiente.

## Consecuencias

- Un corte arma el menor número de lotes que necesitan sus dispersiones.
- Lo que cuesta: una dispersión solicitada un momento antes de un corte, cuya transacción no se había confirmado, espera
  al corte siguiente (o al «cerrar ahora» de un miembro).
