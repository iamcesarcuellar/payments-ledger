# 104. El extracto, desde la proyección; el balance de prueba, desde el libro mayor, en una sola instantánea

[English](../../adr/0104-statement-from-the-projection-trial-balance-from-the-ledger.md) <!-- source: sha256 7196bf1579eac482 -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

Dos reportes leen las líneas del libro mayor. El extracto de una cuenta lista cada movimiento de un periodo con el
saldo después de cada uno; puede ser largo, se lee a menudo, y la proyección de movimientos (ADR 79) existe para
responderlo sin tocar las tablas del libro mayor. El balance de prueba suma cada cuenta de una organización en una
moneda, y debe cuadrar siempre, incluso mientras se registran asientos.

## Opciones consideradas

1. Los dos, desde las tablas del libro mayor.
2. Los dos, desde la proyección.
3. El extracto, desde la proyección, diciendo hasta dónde está al día; el balance de prueba,
   desde el libro mayor, en una sola instantánea.

## Decisión

Opción 3.

- **El extracto** lee la proyección en una sola instantánea REPEATABLE READ: el saldo antes de `from`,
  los movimientos de `[from, to)`, el más antiguo primero, con el saldo después de cada uno,
  los débitos, los créditos y el saldo final, del lado de la naturaleza de la cuenta, con la igualdad que los ata.
  Está completo solo cuando el periodo terminó (`ledger.reports.settle-margin`, 5 segundos, después de su fin: un
  asiento se numera por el instante en que tiene sus bloqueos, y se confirma un momento después) y la proyección
  tiene cada línea de la cuenta registrada antes del fin; si no, dice por qué (`period_not_ended`,
  `projection_behind`) y hasta cuándo tiene la proyección cada línea. El JSON se pagina por cursor; el CSV es el
  periodo entero, que la base de datos entrega unos cientos de filas a la vez, y solo lleva lo que nunca cambia
  (identificadores, códigos, montos, instantes; no nombres), así que un periodo completo
  siempre da los mismos bytes. Se pide por cuenta o por billetera.
- **El balance de prueba** lee, en una sola instantánea REPEATABLE READ, el plan de cuentas
  (por el punto de entrada del módulo accounts) y una sola sentencia sobre las líneas del libro mayor: por cuenta
  auxiliar, los débitos y los créditos antes del periodo y dentro de él.
  Muestra el saldo inicial, los débitos, los créditos y el saldo final de cada cuenta del lado de su naturaleza
  (débito para activos y gastos, crédito para pasivos, patrimonio e ingresos),
  en negativo cuando está del otro lado; subtotales para cada cuenta agrupadora hasta las cinco clases; y totales.
  Sus tres igualdades (los débitos del periodo son iguales a los créditos; los saldos del lado débito
  son iguales a los del lado crédito al inicio, y al final) se cumplen porque cada asiento cuadra en cada moneda
  (la base de datos lo comprueba) y el reporte es una sola instantánea; muestra cada una con sus números
  y marca la que no se cumpla en vez de esconderla. Cuando el periodo llega hasta ahora,
  también compara cada saldo final con el saldo materializado (y los deltas pendientes) en la misma instantánea.
  Las monedas nunca se suman entre sí: el reporte es de una.

Los dos son informes gerenciales de este producto, hechos con su plan de cuentas de ejemplo: no son estados
financieros, ni certificados, ni reportes para ninguna autoridad.

## Consecuencias

- El extracto nunca carga las tablas del libro mayor, y dice con honestidad lo que la proyección todavía no ha
  recibido.
- El balance de prueba cuadra con cualquier carga, y lo dice con números.
- Lo que cuesta: el extracto de un periodo que acaba de terminar está incompleto durante unos segundos;
  el balance de prueba recorre las líneas de una organización en una sola sentencia (todavía no hay un índice por
  organización y moneda en las líneas), algo que deben medir los benchmarks.
