# 28. Las reservas apartan dinero en el saldo; no son asientos

[English](../../adr/0028-holds-set-aside-in-the-balance.md) <!-- source: sha256 f72ac75cf006a8b3 -->

- Estado: aceptada; modifica [ADR 22](0022-balances-and-hot-accounts.md) y [ADR 25](0025-money-in-integers.md); modificada por [ADR 57](0057-operations-resolve-their-own-holds-and-entries.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Una billetera necesita dos saldos: lo que tiene (el saldo contable) y lo que puede gastar (el saldo disponible). Un
pago que espera su confirmación, una dispersión que espera la respuesta del banco al día siguiente o las ventas de un
comercio que esperan su fecha de liberación no se deben gastar, y sin embargo ese dinero no se ha movido. Tres cosas
se deben cumplir aun con miles de operaciones concurrentes: nadie gasta dinero reservado, una reserva se resuelve una
vez y solo una vez, y nada rompe el orden de los bloqueos del libro mayor. Los pagos, las dispersiones y el plazo de
liberación crearán reservas, todos desde sus propias transacciones.

## Opciones consideradas

1. Mover el dinero con asientos: una reserva debita la billetera y acredita una cuenta de fondos reservados; una
   liberación lo mueve de vuelta y una captura lo lleva a su destino.
2. Asientos pendientes: un asiento que cuenta contra el saldo disponible hasta que se contabiliza.
3. Una fila por reserva, y lo que cada saldo tiene reservado, materializado junto a sus totales acumulados y cambiado
   en la misma transacción que la reserva; la restricción check de la base de datos pasa del saldo al saldo
   disponible.

## Decisión

Opción 3, en la migración V005.

- **Lo reservado.** `ledger.balances.held`, nunca por debajo de cero y solo en las cuentas que no pueden quedar en
  negativo. La restricción check que impedía que esos saldos quedaran en negativo ahora se lo impide a
  `balance - held` (`balances_available_non_negative`): un asiento que necesita dinero reservado lo rechaza la base
  de datos exactamente como un sobregiro, y sigue respondiendo `insufficient-funds`. Un saldo en cero no tiene nada
  reservado, así que cerrar una cuenta en cero sigue significando que no hay nada reservado.
- **La reserva.** `ledger.holds`: la cuenta, la moneda, el monto (de 1 a 10^15 - 1, ADR 25), la descripción,
  quién la creó, su vencimiento, un origen opcional (como el de los asientos, para los módulos que crearán reservas
  en nombre de un pago, una dispersión o una fecha de liberación) y su resolución. Una clave foránea compuesta hacia
  la fila de saldo, por cuenta, organización, moneda y restricción, con la restricción generada como `non_negative`,
  hace imposible una reserva en cualquier otra cuenta. Su identificador es un UUID versión 7 cuya marca de tiempo es
  el instante en que se creó.
- **Resuelta una vez.** Estados `active`, `captured`, `released`, `expired`. Un trigger solo deja que una reserva
  nazca activa, que cambie una vez de activa a uno de los otros estados sin tocar nada más que sus columnas de
  resolución, y que nunca se borre ni se trunque; unas restricciones check atan cada estado a sus columnas (una
  reserva capturada tiene un monto y un asiento; una vencida, nadie que la haya resuelto).
- **Lecturas.** Cada saldo de las respuestas de cuentas y de billeteras lleva `held` y `available` (cero y el saldo
  entero en las cuentas que no reciben reservas); los totales de las cuentas agrupadoras llevan los dos por moneda.
  Las reservas tienen su propia lista, las más nuevas primero, por cursor, filtrada por cuenta y por estado.
- **Punto de entrada.** `Holds.place`, `capture` y `release`, en el paquete público del módulo, trabajan dentro de la
  transacción de quien los llama (propagación `MANDATORY`), como lo hace `Ledger`.

La opción 1 convierte cada reserva en dos asientos que nunca fueron movimientos de dinero, baja el saldo contable
antes de que se haya movido nada y hace de la cuenta de fondos reservados una fila de alta concurrencia de todas las
reservas. La opción 2 hace que los asientos cambien después de escritos, lo que el ADR 21 descarta.

## Consecuencias

- El dinero reservado lo protege la misma restricción check de la base de datos que el saldo, sea cual sea el módulo
  que registra el asiento.
- Una reserva cuesta una actualización directa de su fila de saldo y una inserción; resolverla, una actualización más
  de cada fila. Las reservas de una misma billetera se esperan entre sí y esperan a sus asientos, como ya lo hacen
  los asientos.
- `held` lo mantiene el código que crea y resuelve las reservas, en su transacción. Que sea igual a la suma de las
  reservas activas de la cuenta no se comprueba en la confirmación: un comercio con un plazo de liberación puede
  tener miles de reservas activas, y sumarlas en cada reserva costaría más de lo que protege.
- El libro diario muestra solo lo que se movió. Los extractos y la conciliación leerán las reservas por separado.
- Las cuentas de sistema nunca reciben reservas: nunca se actualizan directamente (ADR 22).
