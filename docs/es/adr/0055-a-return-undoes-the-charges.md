# 55. Una devolución le da al pagador el monto completo y deshace los cargos del pago

[English](../../adr/0055-a-return-undoes-the-charges.md) <!-- source: sha256 67f51abe93493d10 -->

- Estado: aceptada; modifica [ADR 38](0038-returns-with-a-hold.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Una devolución envía el pago completo de vuelta a su pagador por el riel, una sola vez (ADR 38). Con cargos, la
billetera tiene solo el neto: el resto fue a ingresos por comisiones, IVA por pagar y retenciones por pagar. El riel se
lleva de vuelta el monto completo, así que la 1100 debe devolver el monto completo. Mientras tanto, el plazo de
liberación puede tener todavía apartado el neto, y el neto puede ser cero. V009 exigía una reserva en cada devolución de
un pago completado.

## Opciones consideradas

1. Devolver solo el neto, así que el pagador pierde los cargos.
2. Devolver el monto completo y registrar lo que se cobró como un gasto de la organización.
3. Devolver el monto completo deshaciendo los cargos: la billetera devuelve su neto, y la organización, lo que cobró.

## Decisión

La opción 3.

- **Cuando se pide.** Con la fila del pago bloqueada: si el plazo de liberación todavía mantiene aparte el neto, su
  reserva se libera y luego se crea una reserva del neto para la devolución, las dos en la misma transacción (ninguna
  cuando el neto es cero). La devolución escribe lo que devuelve la organización (`charges_amount`, el monto menos el
  neto).
- **Cuando el riel la liquida.** En una sola transacción: los cargos se marcan como deshechos (una sola vez, ADR 50); la
  reserva de la devolución se captura hacia la 1100; y un asiento de tipo `payment_return`, que viene de la devolución,
  debita la 4100, la 2400 y la 2500 con lo que tomó cada cargo y acredita la 1100 con su suma. Entre los dos, la 1100
  devuelve el monto completo. Con un neto de cero, solo existe ese último asiento. La devolución nombra los dos
  asientos; el pago queda devuelto.
- **Cuando el riel la rechaza.** La reserva se libera, los cargos se quedan y el dinero queda disponible: el plazo de
  liberación no se vuelve a aplicar.
- **En la base de datos** (V011): la devolución de un pago completado tiene una reserva cuando su neto no es cero, y
  solo entonces; nombra su captura cuando tiene una reserva (o, si el pago está sin aplicar, su asiento desde la 2600), y
  el asiento que devuelve los cargos, cuando los hubo, cada uno mediante una clave foránea compuesta sobre su origen; el
  libro mayor guarda un asiento `payment_return` por devolución.

## Consecuencias

- Después de una devolución, la billetera, la 4100, la 2400 y la 2500 quedan como estaban antes del pago, y el pago
  sale de todo resumen de retenciones.
- Deshacer cargos ya pagados a las autoridades, cuando exista la forma de pagarlos, necesitará una decisión propia.
- La opción 1 contradice una devolución completa; la opción 2 deja al comercio con el pago de una venta que no ocurrió.
