# 33. Una captura saca el dinero de la cuenta de la reserva por el lado que la disminuye

[English](../../adr/0033-capture-by-the-side-that-lowers.md) <!-- source: sha256 221750bed64e23a6 -->

- Estado: aceptada; modifica [ADR 29](0029-single-partial-capture.md)
- Fecha: 26 de noviembre de 2026

## Contexto

El ADR 29 hizo que una captura debitara la cuenta de la reserva y acreditara sus destinos, y la migración V005
comprueba exactamente eso: las líneas de la captura deben debitar la cuenta de la reserva por el monto capturado. Eso
está bien para una billetera, un pasivo cuyo saldo crece por el lado del crédito. Sin embargo, cualquier cuenta que no
pueda quedar en negativo admite reservas, y una organización puede crear un activo con esa restricción (efectivo que
mantiene aparte, por ejemplo), cuyo saldo crece por el lado del débito. Debitarlo lo aumenta: la captura subiría el
saldo que debería bajar, y los destinos perderían lo que deberían recibir.

## Opciones consideradas

1. Permitir reservas solo en las cuentas cuyo saldo crece por el lado del crédito.
2. Conservar el débito y dejar que quien llama invierta por su cuenta el signo de la captura de un activo.
3. Sacar el monto capturado por el lado que disminuye la cuenta de la reserva (débito cuando su naturaleza es crédito,
   crédito cuando es débito) y ponerlo en los destinos por el otro lado.

## Decisión

La opción 3. `Holds.capture` lee la clase de la cuenta de la reserva, saca el dinero por el lado opuesto a su
naturaleza y acredita o debita los destinos por el otro. La migración V006 reemplaza la comprobación de una captura en
`ledger.resolve_hold_once`: las líneas del asiento de la captura en la cuenta de la reserva deben sacar exactamente el
monto capturado, contando una línea del lado de la naturaleza de la cuenta como una que suma, y una del otro lado como
una que saca. Todo lo demás que decidió el ADR 29 se mantiene.

## Consecuencias

- Una captura disminuye la cuenta de la reserva y su saldo disponible, sea cual sea la clase de la cuenta; las
  billeteras se comportan como antes.
- La base de datos rechaza el asiento de una captura que le sume a la cuenta de la reserva, sea cual sea ese lado.
- El asiento de la captura se lee como cualquier otro asiento: para un activo, un crédito a él y débitos a los destinos.
