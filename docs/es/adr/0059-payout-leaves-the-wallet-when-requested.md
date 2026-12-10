# 59. El dinero de una dispersión sale de la billetera cuando se solicita, con un asiento

[English](../../adr/0059-payout-leaves-the-wallet-when-requested.md) <!-- source: sha256 eb4d593748c8f772 -->

- Estado: aceptada
- Fecha: 26 de noviembre de 2026

## Contexto

Una billetera en COP envía dinero a una cuenta bancaria. El banco responde un día después, cuando cierra su día hábil, y
puede rechazar la dispersión, o devolverla después de pagarla. Mientras tanto, el dinero debe estar en un solo lugar,
nadie puede gastarlo dos veces y el saldo contable de la billetera debe decirle a su titular lo que de verdad es suyo. El
plan ya tiene la 2300, dispersiones en tránsito, un pasivo, y la 1200, banco de dispersiones, un activo.

## Opciones consideradas

1. Dejar el dinero en la billetera con una reserva hasta que el banco responda, y registrar un asiento de la billetera a
   la 1200 cuando pague.
2. Sacarlo de la billetera de inmediato, con un asiento de la billetera a la 2300, y moverlo después con un asiento por
   respuesta.
3. No registrar nada hasta que el banco responda.

## Decisión

La opción 2. Solicitar una dispersión registra, en la transacción de la solicitud y bajo su Idempotency-Key, un asiento
de tipo `payout_request` que viene de la dispersión: se debita la billetera (su saldo baja) y se acredita la 2300 (su
saldo sube). El libro mayor rechaza el asiento cuando la billetera no tiene disponible el monto, así que el dinero
apartado por el plazo de liberación o por cualquier otra reserva nunca sale; no se crea ninguna reserva ni se cobra
ninguna comisión. Mientras la dispersión espera, su dinero está en la 2300; luego la respuesta del banco lo mueve
(ADR 60). Una cancelación antes de que un lote tome la dispersión regresa el dinero.

## Consecuencias

- El dinero de una dispersión siempre está en una sola cuenta: la billetera, la 2300, la 1200 (pagada) o de vuelta
  donde estaba.
- El saldo de la billetera muestra de inmediato lo que su titular ya no puede gastar; la 2300 le muestra a la
  organización lo que debe pero aún no ha pagado.
- Cada paso posterior cuesta un asiento, y un rechazo o una devolución se ven como dinero que regresa, no como una
  reserva liberada.
- La opción 1 dejaría contado en el saldo de la billetera, durante un día o más, dinero que ya va en camino, y
  mantendría miles de reservas en cada billetera con mucho movimiento; la opción 3 deja gastar el dinero mientras el
  banco lo paga.
