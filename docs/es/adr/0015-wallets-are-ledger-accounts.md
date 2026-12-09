# 15. Las billeteras son cuentas del libro mayor: una por titular y moneda, numeradas con un contador por organización

[English](../../adr/0015-wallets-are-ledger-accounts.md) <!-- source: sha256 205746e04e73978f -->

- Estado: aceptada; modificada por [ADR 134](0134-rules-the-database-takes-over.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Los clientes y los comercios de una organización tienen dinero en billeteras. Sus saldos deben cumplir las mismas
reglas que cualquier otro saldo (nunca por debajo de cero, cada asiento cuadrado) y aparecer en el mismo balance
de prueba. Puede haber cientos de miles de billeteras por organización, creadas de forma concurrente por los
propios sistemas de la organización, que identifican a cada titular con una referencia propia.

## Opciones consideradas

1. Las billeteras como un almacén de saldos aparte, reflejado en el libro mayor por una cuenta resumen.
2. Una cuenta del libro mayor por billetera, codificada con una secuencia global o con caracteres aleatorios.
3. Una cuenta del libro mayor por billetera, codificada a partir de un contador que pertenece al plan de cuentas
   de la organización.

## Decisión

La opción 3. Un titular es un cliente o un comercio con un nombre y una referencia externa que es única dentro
de la organización. Una billetera une a un titular con una cuenta auxiliar de pasivo en una moneda (como mucho una
por titular y moneda), ubicada en la cuenta agrupadora de billeteras de clientes o de comercios, con la
restricción `non_negative`. El estado de la billetera es el estado de su cuenta: cerrar la billetera cierra la
cuenta, y las cuentas de billetera solo se cambian a través de su billetera. La billetera, el titular y la cuenta
se escriben en una sola transacción; unas claves foráneas compuestas hacen que la cuenta de la billetera sea una
cuenta de billetera de la misma organización y la misma moneda.

El código de la cuenta es el código de la cuenta agrupadora y el siguiente número del contador del plan de la
organización (`2100.0000001`). La fila del contador se toma primero, así que las creaciones de billeteras de una
organización corren una tras otra: nunca chocan en un código, y una solicitud repetida para el mismo titular y la
misma moneda siempre encuentra la primera y responde 409 `wallet-already-exists` con su identificador. El
encabezado de idempotencia de la API también cubrirá estas escrituras.

## Consecuencias

- Los saldos de las billeteras son saldos del libro mayor: nunca hace falta una conciliación entre dos almacenes.
- Una secuencia global habría revelado cuántas billeteras tienen todas las organizaciones juntas; el contador por
  organización no revela nada fuera de la organización, y no deja huecos en un rollback.
- La creación de billeteras se serializa por organización durante lo que dura una transacción corta. Eso acota la
  vinculación masiva de una organización; los pagos nunca toman el contador.
- Cada cuenta de billetera tiene una billetera solo porque las dos se crean juntas; la base de datos todavía no
  comprueba que ninguna cuenta de billetera esté sin su billetera.
