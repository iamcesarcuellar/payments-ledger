# 26. El módulo de cuentas y el libro mayor se encuentran a través de lo que declara el de cuentas

[English](../../adr/0026-accounts-and-ledger-seams.md) <!-- source: sha256 b8848aab4cbe6f05 -->

- Estado: aceptada
- Fecha: 26 de noviembre de 2026

## Contexto

El libro mayor depende de los módulos de cuentas y de identidad; el de cuentas no debe depender del libro mayor.
Sin embargo, el módulo de cuentas necesita los saldos del libro mayor (para mostrarlos, y para negarse a cerrar una
cuenta que tiene dinero), y el libro mayor necesita una fila de saldo para cada cuenta auxiliar desde el momento en
que existe. Cada módulo lee y escribe solo las tablas de su propio esquema; se permite una clave foránea hacia otro
esquema.

## Opciones consideradas

1. El módulo de cuentas depende del libro mayor, o los dos módulos leen las tablas del otro.
2. Copias que se mantienen sincronizadas después de la confirmación (eventos atendidos en sus propias transacciones).
3. Interfaces y un hecho que declara el módulo de cuentas, y que el libro mayor implementa y responde dentro de la
   misma transacción, como en el ADR 16.

## Decisión

Opción 3.

- `AccountDirectory` (lo implementa el módulo de cuentas): el libro mayor lee el estado, el tipo y la moneda de las
  cuentas que nombra un asiento, y sus nombres para sus respuestas.
- `AccountBalances` (lo implementa el libro mayor): los saldos de las cuentas auxiliares, los totales por cuenta
  agrupadora y `lockForClosing`, que el módulo de cuentas llama después de bloquear una cuenta y antes de cerrarla.
- `PostingAccountOpened` (lo publica el módulo de cuentas en la transacción que escribe cualquier cuenta auxiliar: del
  plan de cuentas inicial, propia de la organización o de una billetera): el libro mayor abre ahí la fila de saldo de
  la cuenta. Las cuentas se escriben en un solo lugar, `AccountOpener`. La migración V003 abrió las filas de las
  cuentas que existían antes de ella.
- La fila de saldo se refiere a su cuenta con una clave foránea compuesta por organización, cuenta, moneda y origen,
  así que su copia de esos datos nunca puede discrepar.

## Consecuencias

- Ningún módulo lee las tablas de otro, y la dependencia entre ellos va en un solo sentido.
- El módulo de cuentas compila sin el libro mayor, pero solo corre donde existe un `AccountBalances` (la API).
- La naturaleza, la cuenta superior y la restricción copiadas en la fila de saldo las comprueba el código cuando se
  escribe la fila, no una clave foránea.
