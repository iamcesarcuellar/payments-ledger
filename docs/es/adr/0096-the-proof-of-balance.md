# 96. El cuadre de la conciliación, la foto de cada archivo y lo que nada explica

[English](../../adr/0096-the-proof-of-balance.md) <!-- source: sha256 4e1f266f3ff553ec -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

Las diferencias dicen en qué no coinciden los archivos y el libro mayor. Para saber si cada peso de la cuenta de
compensación está explicado hace falta una igualdad que se cumpla en todo momento, y una forma de distinguir un
defecto del producto de una diferencia más.

## Opciones consideradas

1. Confiar en las diferencias: si cada una está bien, la cuenta está bien.
2. Una igualdad sobre el saldo de la cuenta, comprobada en todo momento, cuyo residuo se muestra como un defecto.

## Decisión

Opción 2. Para cada organización y en todo momento: el saldo de 1100 en el libro mayor es igual al saldo final del
último archivo conciliado, más lo que está en tránsito, menos lo que suman las diferencias abiertas
(cada una con su signo). En tránsito está lo que el libro mayor registró en 1100 después del corte de ese archivo
y todavía no está emparejado: las líneas del libro mayor posteriores al corte, menos los ajustes registrados desde
entonces y las líneas que se unieron a un elemento desde entonces.

- **No es una diferencia.** Lo que sobra de la igualdad se muestra como `unexplained`, con su monto:
  debe ser cero, y cualquier otra cosa es un defecto del producto. El worker lo mide cada 10 s para cada
  organización, lo deja en el registro como un error y lo guarda en el medidor
  `ledger.reconciliation.unexplained`.
- **Un solo momento.** Las cifras del libro mayor (el saldo con sus deltas pendientes
  y las líneas a los dos lados del corte) salen de una sola sentencia de su punto de entrada público de lectura,
  `LedgerTurnover`; las cifras propias de la conciliación se leen bajo el bloqueo de la organización (en una
  conciliación) o en la misma instantánea repeatable-read (`GET /api/v1/reconciliation/proof`).
- **La foto.** Cada archivo, cuando se concilia, guarda su foto: el saldo del libro mayor,
  lo que estaba en tránsito, las diferencias abiertas, lo que nada explicaba, las líneas emparejadas y las
  diferencias que se abrieron, por tipo.

## Consecuencias

- Un defecto que pierde una línea o que la cuenta dos veces aparece como sin explicar,
  no como una diferencia que alguien haría desaparecer con un ajuste.
- Lo que cuesta: cada cuadre lee las líneas de la cuenta desde el corte; una línea confirmada tarde
  con un instante anterior al corte aparece como sin explicar hasta que la siguiente corrida del worker la asocia,
  unos segundos después.
