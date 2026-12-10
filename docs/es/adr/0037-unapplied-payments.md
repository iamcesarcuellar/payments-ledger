# 37. Los pagos sin aplicar esperan en la cuenta 2600 hasta que se devuelven

[English](../../adr/0037-unapplied-payments.md) <!-- source: sha256 922f0715f200bdc0 -->

- Estado: aceptada
- Fecha: 26 de noviembre de 2026

## Contexto

Entre la aceptación del libro mayor y la liquidación del riel, la billetera se puede cerrar. Cuando llega la
confirmación, el dinero ya se liquidó: es de la organización, el banco del pagador ya no lo tiene y la billetera
rechaza asientos. Rechazar la confirmación dejaría dinero liquidado sin asiento; acreditar una billetera cerrada es
imposible por diseño.

## Opciones consideradas

1. Reabrir la billetera, acreditarla y dejar que alguien lo resuelva.
2. Acreditar una cuenta transitoria de la organización y devolverle el dinero al pagador por el riel.
3. Mantener el pago aceptado hasta que la billetera se reabra.

## Decisión

La opción 2. Una cuenta de sistema nueva, la 2600 «Pagos entrantes por devolver» (un pasivo en COP dentro de la 2000,
con la función de sistema `incoming_payments_to_return`), entra al plan de cuentas inicial; la versión de su catálogo
sube a 2, así que la API la agrega a cada organización existente cuando arranca (ADR 16). Cuando la confirmación
encuentra la billetera cerrada, el asiento del pago debita la 1100 y acredita la 2600, y el pago queda sin aplicar. El
estado de la billetera se lee antes de que el libro mayor bloquee su saldo; si se cierra entre tanto, el libro mayor
rechaza el asiento, la transacción se deshace y el worker vuelve a aplicar la confirmación más tarde, en la 2600. Un
pago sin aplicar se devuelve entero (ADR 38): cuando el riel liquida la devolución, un asiento de tipo
`payment_return`, con la devolución como origen, debita la 2600 y acredita la 1100.

## Consecuencias

- El dinero liquidado siempre tiene su asiento, aun cuando su billetera ya no está.
- La 2600 está en cero cuando cada pago sin aplicar ya se devolvió; lo que quede ahí es dinero que se les debe a los
  pagadores.
- Como toda cuenta de sistema, la 2600 no tiene restricción de saldo y los asientos nunca la bloquean (ADR 22).
