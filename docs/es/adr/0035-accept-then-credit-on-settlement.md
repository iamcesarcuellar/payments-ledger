# 35. Pagos entrantes: aceptar de inmediato, acreditar solo cuando el riel liquida

[English](../../adr/0035-accept-then-credit-on-settlement.md) <!-- source: sha256 9d3ec1b350f94560 -->

- Estado: aceptada; modificada por [ADR 50](0050-charges-written-for-good.md), [ADR 52](0052-charges-are-lines-of-the-payment-entry.md) y [ADR 54](0054-release-schedule-with-holds.md)
- Fecha: 26 de noviembre de 2026

## Contexto

El riel le entrega al libro mayor la orden del pagador y espera su respuesta; el riel liquida solo si el libro mayor
acepta, y solo entonces el dinero está de verdad ahí. Entre la respuesta y la liquidación puede pasar cualquier cosa: el
riel puede rechazar por sus propias razones, se puede acabar el plazo, la confirmación se puede perder. El libro mayor
nunca debe acreditar un peso que el riel no liquidó, ni dejar sin asiento un peso que sí liquidó. Ninguna transacción
de la base de datos puede quedar abierta mientras se espera al riel (ADR 3).

## Opciones consideradas

1. Acreditar la billetera cuando el libro mayor acepta, y reversar el asiento si el riel rechaza después.
2. Aceptar sin mover dinero, y acreditar en un solo asiento cuando el riel confirma la liquidación.
3. Aceptar con una reserva o con un asiento pendiente, que se vuelve real en la liquidación.

## Decisión

La opción 2.

- **Respuesta.** Una orden (pacs.008) se recibe, se decide y se responde (pacs.002 ACCP o RJCT) en una sola transacción
  corta, sin asiento: se rechaza cuando la moneda no es COP (AM03), cuando el monto no es positivo o pasa del límite
  (AM02), cuando la llave no es una llave activa de una de las billeteras de la organización (AC03) o cuando la
  billetera está cerrada (AC04); en cualquier otro caso, se acepta. El pago nace recibido y sale de ese estado en la
  misma transacción.
- **Crédito.** Solo acredita el mensaje con el que el riel dice que liquidó (pacs.002 ACSC): un asiento del nuevo tipo
  `incoming_payment`, con el pago como origen, debita la cuenta de compensación del riel (1100) y acredita la billetera
  por el monto completo, en la transacción que deja el pago completado. El mensaje con el que el riel dice que no
  liquidó (RJCT: su propio rechazo, AB05, AB06) deja el pago fallido, sin asiento.
- **Confirmación perdida.** Por un pago aceptado sin respuesta después de 30 segundos (más que el plazo del riel), un
  trabajo del worker pregunta (pacs.028) cada 5 segundos, y aplica la respuesta como lo habría hecho el aviso.
- **Estados.** recibido → aceptado | rechazado; aceptado → completado | sin aplicar (ADR 37) | fallido; completado |
  sin aplicar → devuelto (ADR 38). Un trigger deja que cada paso pase una sola vez, escribe una sola vez las columnas de
  cada paso, mantiene fija cada una de las demás columnas y rechaza los borrados.
- **Pago y asiento.** El pago nombra su asiento con una clave foránea compuesta sobre el identificador del asiento, su
  organización, su tipo de origen y su identificador de origen, así que la base de datos comprueba que el asiento
  existe, es de la organización y viene de este mismo pago. El libro mayor mantiene un asiento por pago (un índice
  único sobre el origen de los asientos de este tipo). Lo que la base de datos no puede comprobar sin leer entre
  esquemas, y que por eso mantiene el código, es lo recíproco (que cada asiento de este tipo tenga un pago que lo
  nombre) y que el monto y las cuentas del asiento sean los del pago.
- **Tiempos.** Las métricas miden desde que el riel acepta la orden del pagador hasta la respuesta del libro mayor y
  hasta el asiento.

La opción 1 mueve dinero que puede no llegar nunca y convierte cada rechazo en dos asientos. La opción 3 no reserva
nada real: el dinero no está en la billetera hasta que se liquida.

## Consecuencias

- Los saldos solo muestran dinero liquidado; un pago aceptado se ve como tal, sin nada acreditado.
- Un pago que el riel liquidó y cuyo aviso se pierde lo acredita el worker un poco después, nunca dos veces.
- Aceptar cuesta una inserción y una actualización; acreditar, un asiento y una actualización.
