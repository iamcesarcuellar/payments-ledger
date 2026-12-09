# 22. Saldos: actualizados directamente donde no pueden quedar en negativo, formados incorporando deltas en lo demás

[English](../../adr/0022-balances-and-hot-accounts.md) <!-- source: sha256 2fe9f744a8a7b776 -->

- Estado: aceptada; modificada por [ADR 28](0028-holds-set-aside-in-the-balance.md) y [ADR 132](0132-the-turnover-limit-of-accounts-moved-by-deltas.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Leer un saldo nunca debe recorrer la historia. En los saldos que no pueden quedar en negativo (las billeteras), la
base de datos debe rechazar un asiento en el momento en que los rompería, con los asientos de una misma billetera
en orden y los de billeteras distintas, independientes. Las cuentas de sistema, como la cuenta de compensación del
riel o la de ingresos por comisiones, participan en casi todos los asientos: si cada asiento actualizara su fila de
saldo, cada asiento de una organización esperaría al anterior.

## Opciones consideradas

1. Cada saldo actualizado en la transacción de cada asiento.
2. Ningún saldo guardado: sumar las líneas en cada lectura.
3. Los saldos con restricción, actualizados directamente; cada uno de los demás, como totales incorporados más deltas
   pendientes, que incorpora un trabajo de fondo.
4. Los saldos de alta concurrencia, repartidos en varias filas (shards) elegidas al azar, cada una actualizada
   directamente.

## Decisión

Opción 3. Una fila de `ledger.balances` por cuenta auxiliar guarda sus totales acumulados de débitos y de créditos,
más lo que el libro mayor debe saber de la cuenta (moneda, naturaleza, cuenta superior, restricción, copiados cuando
se abre la cuenta y fijos para siempre).

- **No pueden quedar en negativo.** El asiento actualiza la fila en su propia transacción, y una restricción check
  sobre la fila rechaza un saldo negativo del lado de su naturaleza: la base de datos, no Java, rechaza el asiento.
  El bloqueo de la fila ordena los asientos de una misma cuenta, y nada más.
- **Todo lo demás.** El asiento nunca toca la fila: cada línea deja un delta en `ledger.balance_deltas`, donde los
  asientos solo insertan. El worker incorpora los deltas por tandas, los más antiguos primero, con
  `FOR UPDATE SKIP LOCKED`: borra una tanda, la suma a las filas en el orden de las cuentas y confirma las dos cosas
  juntas, así que varios workers pueden incorporar a la vez. Una lectura suma los totales incorporados y los deltas
  pendientes en una sola sentencia: es exacta, corra o no el worker, y nunca va por delante de lo confirmado.
- **Lecturas.** El saldo de cada cuenta auxiliar y de cada billetera (débitos, créditos y saldo, en unidades menores)
  viene con las respuestas de las cuentas y de las billeteras. Los totales por moneda de las cuentas agrupadoras
  reúnen lo que tienen las cuentas auxiliares de cada una, billeteras incluidas, y llevan solo el saldo.
- **Telemetría.** El worker reporta los deltas en espera y la edad del más antiguo.

La opción 4 todavía hace que los asientos de la cuenta de alta concurrencia compitan por unas pocas filas, y complica
cada lectura; la opción 2 hace que las lecturas crezcan con la historia.

## Consecuencias

- Los asientos nunca se esperan entre sí por una cuenta de sistema, por mucho que se use.
- Los saldos de las billeteras son exactos y se comprueban de inmediato; los demás saldos son exactos al leerlos y
  llegan a su fila dentro del intervalo de incorporación.
- Un worker detenido solo deja crecer los deltas pendientes (y las lecturas leen más de ellos); el medidor de la edad
  lo muestra.
- Los totales de las cuentas agrupadoras leen cada saldo de la organización; con cientos de miles de billeteras
  necesitan un total materializado propio.
