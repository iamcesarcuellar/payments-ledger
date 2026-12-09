# 71. Un tópico por tipo de hecho, con la cuenta como clave, y qué orden se cumple

[English](../../adr/0071-event-catalogue-topics-and-keys.md) <!-- source: sha256 5b81a1f947c12e0d -->

- Estado: aceptada; modificada por [ADR 108](0108-the-seal-as-an-event.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Los consumidores necesitan cada hecho una vez, con lo suficiente para actuar sobre él y nada que nombre a una persona.
Kafka mantiene el orden solo dentro de una partición, y la partición se elige por la clave del mensaje. En qué orden
puede confiar un consumidor debe quedar escrito, y no se puede afirmar nada más.

## Opciones consideradas

1. Un tópico para todos los eventos, con la organización como clave.
2. Un tópico por tipo de evento.
3. Un tópico por tipo de hecho (movimientos, reservas, pagos con sus devoluciones y reembolsos, dispersiones), cada uno
   con un nombre y una versión, con la cuenta como clave.

## Decisión

La opción 3. Los tópicos `ledger.movements.v1`, `ledger.holds.v1`, `ledger.payments.v1` y `ledger.payouts.v1`, con seis
particiones cada uno. Cada tipo de evento tiene un nombre (`movement.recorded`, `hold.captured`, `payment.completed`,
`payout.paid`, ...) y una versión de esquema; `docs/events` los describe todos.

- **Sobre.** Identificador (un UUID versión 7 del instante en que se escribió), tipo, versión de esquema, instante,
  organización, clave y el contexto de traza de quien lo produjo; el cuerpo lleva identificadores, estados, motivos y
  montos en unidades menores, nunca el nombre de una persona, un documento de identidad ni un número de cuenta bancaria
  (las descripciones se dejan por fuera, porque pueden nombrar personas).
- **Clave.** Los movimientos y las reservas llevan como clave la cuenta que tocan; los pagos, las devoluciones, los
  reembolsos y las dispersiones, la cuenta de su billetera; un pago rechazado antes de que se encontrara una billetera,
  su propio identificador.
- **Orden.** El orden se garantiza por clave (la cuenta) dentro de un tópico. No se garantiza entre tópicos ni entre
  cuentas. En las cuentas de sistema que los asientos no bloquean, tampoco se garantiza entre asientos simultáneos; ni
  en las cuentas propias de la organización que pueden quedar por debajo de cero, que los asientos tampoco bloquean de
  forma exclusiva. Los eventos de una clave salen en el orden en que los escribieron sus transacciones cuando un bloqueo
  ordena esas transacciones: cada asiento y cada reserva de una cuenta que no puede quedar por debajo de cero bloquea su
  saldo (ADR 66), y cada paso de un pago, una devolución, un reembolso o una dispersión bloquea la fila de esa
  operación. Dos operaciones distintas de la misma billetera al mismo tiempo no tienen orden entre ellas.

## Consecuencias

- Un consumidor de los movimientos o las reservas de una cuenta los ve en el orden de los asientos y las reservas de esa
  cuenta, y los pasos de cada operación, en orden.
- Las cuentas de alta concurrencia siguen sin bloqueo (ADR 22), así que sus movimientos no llevan orden entre asientos
  simultáneos; los consumidores no deben necesitarlo (el ADR 76 los hace independientes del orden).
- Lo que cuesta: un cambio de la clave o de lo que significa el orden necesita una versión nueva del tópico, y seis
  particiones limitan a seis los consumidores de un grupo; cambiar la cantidad después mueve claves entre particiones.
- Las reservas, los pagos y las dispersiones que ocurrieron antes de que existieran los eventos no se publicaron; los
  movimientos de cada asiento sí (ADR 79).
