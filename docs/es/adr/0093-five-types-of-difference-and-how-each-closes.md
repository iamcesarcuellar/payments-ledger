# 93. Cinco tipos de diferencia, y cómo se cierra cada uno

[English](../../adr/0093-five-types-of-difference-and-how-each-closes.md) <!-- source: sha256 9b104aa4f2bdd7e6 -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

Lo que le falta a un elemento (ADR 92) se debe distinguir según lo que salió mal, para que una persona sepa qué
revisar y qué significa el asiento de ajuste; y una diferencia se debe cerrar sola cuando llega lo que le faltaba,
sin que nadie registre un asiento por algo que solo llegó tarde.

## Opciones consideradas

1. Un solo tipo de diferencia, con su monto.
2. Cinco tipos, una clasificación de este producto, cada uno con su regla y su forma de cerrarse.

## Decisión

Opción 2. Cada diferencia tiene su tipo, la línea del archivo y las líneas del libro mayor que la formaron (las que
haya), y su monto con su signo: lo que dice el archivo menos lo que dice el libro mayor de ese elemento,
como efecto en la posición (un crédito del archivo y un débito de 1100 suman; un débito del archivo y un crédito de
1100 restan). Positivo: el riel dice que la organización tiene más de lo que dice el libro mayor.

- **missing_in_ledger**: una línea de un archivo a la que no corresponde ninguna línea del libro mayor.
- **missing_in_rail**: una línea del libro mayor registrada antes del corte del archivo que ningún archivo trae
  y que su reversión no explica.
- **amount_mismatch**: la misma referencia y el mismo sentido en los dos lados, con otro monto;
  los dos lados siguen emparejados.
- **duplicate**: una línea de un archivo cuya referencia y cuyo sentido trae una línea anterior,
  de ese archivo o de uno anterior.
- **late**: lo que faltaba aparece después de que se aprobó su ajuste, en un archivo posterior,
  registrado por el libro mayor después del corte o como la reversión de la línea: su asiento deshace
  ese ajuste (ADR 94).

Cómo se cierra cada una:

- **Ajustada**, cuando otro miembro aprueba su asiento de ajuste (ADR 95).
- **Tardía**, por sí sola y sin asiento, cuando lo que le faltaba aparece en un archivo posterior
  o el libro mayor lo registra después del corte, mientras no tiene un ajuste aprobado; dice cuánto tardó la parte
  que faltaba. Una propuesta pendiente se cancela con ese motivo.
- **Reversada**, por sí sola y sin asiento, cuando llega la reversión de su línea.
- Cuando lo que llega encuentra un ajuste aprobado, se abre una diferencia **late**
  cuyo asiento deshace ese ajuste; cuando con lo que llega sigue faltando otra cosa, la diferencia se cierra y el
  resto se abre como una nueva (por ejemplo, una línea que llega tarde con otro monto cierra como tardía y abre
  una diferencia de monto distinto).

En la base de datos: un elemento tiene como mucho una diferencia abierta;
las diferencias y cada uno de sus cambios se conservan (una fila de historial por cambio); una diferencia nace
abierta y se cierra una vez.

## Consecuencias

- Una diferencia que solo fue una demora nunca cuesta un asiento; una que se ajustó y luego llega
  se deshace con un asiento, con las mismas dos cuentas.
- Lo que cuesta: el tipo de una diferencia lo deciden unas reglas,
  y las combinaciones raras (una llegada tardía con otro monto después de un ajuste) aparecen como dos diferencias
  seguidas, la segunda con un asiento según su signo y no con el inverso del asiento de la primera.
- Los cinco tipos son una clasificación de este producto, no de ningún estándar.
