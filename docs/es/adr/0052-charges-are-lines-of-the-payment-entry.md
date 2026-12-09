# 52. Los cargos de un pago son líneas de su único asiento

[English](../../adr/0052-charges-are-lines-of-the-payment-entry.md) <!-- source: sha256 267f799648df30c8 -->

- Estado: aceptada; modifica [ADR 35](0035-accept-then-credit-on-settlement.md)
- Fecha: 26 de noviembre de 2026

## Contexto

El pago de un comercio ahora paga cargos. El libro mayor guarda un asiento por pago (un índice único sobre su origen,
ADR 35), y el módulo payments lo nombra. El extracto de la billetera debería mostrar lo que llegó y lo que se le
quitó, y el dinero nunca debe acreditarse sin sus cargos, ni los cargos sin el dinero.

## Opciones consideradas

1. El asiento del pago como antes (de la 1100 a la billetera), y un asiento más, o uno por cargo, que toma los
   cargos de la billetera.
2. Un asiento que le acredita a la billetera solo el neto, y a las cuentas de los cargos, cada cargo.
3. Un asiento, en bruto: a la billetera se le acredita todo el monto y se le debita cada cargo, y cada cargo se
   acredita a su cuenta.

## Decisión

La opción 3. El asiento de tipo `incoming_payment`, que sale del pago, debita la cuenta de compensación del riel
(1100) y le acredita el monto a la billetera; luego, por cada cargo, en el orden comisión, IVA, retenciones, debita la
billetera y acredita la cuenta del cargo: la comisión a la 4100 (ingresos por comisiones), su IVA a la 2400 (IVA por
pagar), cada retención a la 2500 (retenciones por pagar, ADR 53). Un cargo de cero no tiene línea, porque el libro
mayor no acepta líneas de cero. Un pago sin cargos conserva las dos líneas que siempre tuvo; un pago sin aplicar
(a la 2600) no paga nada.

## Consecuencias

- Sigue habiendo un asiento por pago: el dinero y sus cargos se confirman juntos o no se confirman, y el índice único
  sigue protegiendo contra las repeticiones del riel.
- El historial de la billetera muestra el monto recibido y cada cargo en su propia línea; su saldo se mueve una sola
  vez, por el neto.
- Un asiento tiene hasta 26 líneas (ADR 51). Las cuentas de sistema reciben deltas y nunca se bloquean (ADR 22).
- La opción 1 convierte cada pago en varios asientos que el código debe mantener juntos; la opción 2 le esconde a la
  billetera lo que se le cobró.
