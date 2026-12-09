# 57. Las reservas y los asientos que vienen de una operación solo los resuelve y los deshace su propio módulo

[English](../../adr/0057-operations-resolve-their-own-holds-and-entries.md) <!-- source: sha256 25e328c14603b9e5 -->

- Estado: aceptada; modifica [ADR 21](0021-journal-entry-model.md), [ADR 28](0028-holds-set-aside-in-the-balance.md),
  [ADR 29](0029-single-partial-capture.md) y [ADR 38](0038-returns-with-a-hold.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Una reserva creada por una operación (la de una devolución, la del plazo de liberación de un pago) se podía capturar o
liberar a mano por la API de reservas. Liberada a mano mientras su devolución espera al riel, la devolución ya no puede
completarse cuando el riel la liquida, y el libro mayor y el riel dejan de coincidir. Del mismo modo, la API de asientos
reversaba el asiento de un pago, de una devolución o de la captura de una reserva así, y sacaba dinero de una billetera
sin avisarle al riel.

## Opciones consideradas

1. Dejar abiertas las dos y documentar el riesgo.
2. Rechazarlas en la API según el origen de la reserva o del asiento, y ocultar las acciones en el panel.
3. Rechazarlas en la base de datos.

## Decisión

La opción 2. La base de datos no puede distinguir la llamada de un módulo de la de una persona: las dos pasan por los
mismos puntos de entrada.

- **Reservas.** Capturar o liberar a mano una reserva que tiene un origen se responde con 409 `hold-from-operation`,
  sea cual sea su estado. El módulo que la creó la resuelve por el punto de entrada `Holds`, y el trabajo de
  vencimiento del worker sigue dando por vencida cada reserva en su fecha.
- **Asientos.** Reversar a mano un asiento de tipo `incoming_payment` o `payment_return`, o la captura de una reserva
  que tiene un origen, se responde con 409 `entry-from-operation`; lo deshace su módulo (un pago, con su devolución). Los
  asientos manuales y las capturas de reservas creadas a mano se reversan como antes, y `Ledger.reverse` sigue abierto a
  los módulos.
- **Cómo se lee el origen.** Los tipos y los orígenes nunca cambian, así que la comprobación los lee sin un bloqueo,
  antes de que el punto de entrada tome el suyo. La respuesta del asiento dice si se puede reversar a mano
  (`reversible`), y el panel ofrece las acciones solo donde la API las acepta.

## Consecuencias

- Ninguna acción manual puede dejar al libro mayor y al riel en desacuerdo sobre un pago o una devolución.
- Un módulo que necesite deshacer sus reservas o sus asientos escribe su propia forma de hacerlo.
