# 54. El plazo de liberación mantiene aparte el neto de un pago con una reserva que vence en su fecha de liberación

[English](../../adr/0054-release-schedule-with-holds.md) <!-- source: sha256 fbb2819c2bfa040d -->

- Estado: aceptada; modifica [ADR 35](0035-accept-then-credit-on-settlement.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Una organización puede mantener aparte el dinero de un comercio por un tiempo después de cada pago (un día, una
semana) antes de que el comercio pueda gastarlo, con un valor general para sus comercios y una excepción por comercio.
El dinero ya llegó y su lugar es el saldo de la billetera; solo su disponibilidad espera. Las reservas ya apartan
dinero en un saldo y terminan solas en su vencimiento (ADR 28, 30).

## Opciones consideradas

1. Acreditar una cuenta de dinero pendiente de liberación, y pasarlo a la billetera en la fecha con otro asiento.
2. Registrar el asiento del pago solo en la fecha de liberación.
3. Acreditar la billetera de inmediato y apartar el neto con una reserva que sale del pago y vence en su fecha.

## Decisión

La opción 3.

- **El plazo.** Una versión (ADR 49): el valor general de la organización para los comercios, y la excepción de un
  comercio, que lo reemplaza mientras está encendida. Cero (disponible de inmediato) o de 1 minuto a 30 días, la vida
  más corta y la más larga de una reserva; cualquier otro valor es 422 `release-delay-out-of-range`. Los clientes no
  tienen ninguno.
- **La reserva.** En la transacción que acredita el pago, después de su asiento: una reserva del neto sobre la
  billetera, que sale del pago (origen `incoming_payment`) y vence en el instante del crédito más el plazo. El pago
  guarda el identificador de la reserva (una clave foránea compuesta comprueba que sale de este pago) y el instante en
  que el neto queda disponible: el vencimiento de la reserva, o el instante del crédito cuando no se aparta nada. Un
  neto de cero no aparta nada: las reservas de cero no existen.
- **La liberación.** El trabajo de vencimiento del worker la libera en su fecha, como a cualquier reserva; sus
  vencimientos se cuentan con el origen de la reserva. Solo el módulo payments, o el vencimiento, la resuelve
  (ADR 57): una devolución la libera antes de tiempo (ADR 55).

## Consecuencias

- El saldo contable muestra el dinero de inmediato, y el saldo disponible, en su fecha, sin ningún asiento para la
  liberación.
- Un comercio con muchos pagos tiene muchas reservas activas; el ADR 28 ya contaba con eso.
- Un plazo de más de 30 días necesita una decisión nueva, como lo previó el ADR 30.
- Una billetera cuyo dinero está apartado no se puede cerrar hasta que las reservas terminen y su saldo se traslade,
  como con cualquier reserva.
