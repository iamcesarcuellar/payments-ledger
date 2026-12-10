# 132. El límite de los totales acumulados de las cuentas que se mueven por deltas

[English](../../adr/0132-the-turnover-limit-of-accounts-moved-by-deltas.md) <!-- source: sha256 45c89eed12f69abd -->

- Estado: aceptada; modifica [ADR 22](0022-balances-and-hot-accounts.md) y [ADR 25](0025-money-in-integers.md)
- Fecha: 28 de noviembre de 2026

## Contexto

El ADR 25 limita a 2^53 - 1 unidades menores los totales acumulados de débitos y de créditos de una cuenta, para que
cada total que devuelve la API sea exacto en JavaScript. A una cuenta que puede quedar en negativo (cada cuenta de
sistema, incluida la más usada, y las cuentas propias sin restricción de saldo) nunca la bloquean los asientos que la
mueven: cada asiento deja un delta y el trabajo de incorporación suma los deltas después (ADR 22). Por eso sus totales
solo llegaban al límite en el trabajo de incorporación. Un asiento podía llevar una de esas cuentas más allá del límite,
el asiento se aceptaba, y luego el trabajo de incorporación fallaba una y otra vez en esa tanda: ya no se incorporaba el
saldo de ninguna cuenta.

## Opciones consideradas

1. Bloquear el saldo de la cuenta en cada asiento, como en las cuentas que no pueden quedar en negativo.
2. Convertir los totales en totales de un periodo, que el trabajo de incorporación empieza de nuevo (un cierre de
   periodo).
3. Comprobar cada delta en la base de datos cuando llega, y mantener andando el trabajo de incorporación cuando una
   cuenta no se puede incorporar.

## Decisión

Opción 3 (migración V026).

- Un trigger en `ledger.balance_deltas` rechaza un delta que lleva su lado de la cuenta más allá del límite: compara el
  total incorporado más el delta y, cuando eso pasa de la mitad del rango, suma cada delta todavía pendiente de ese
  lado. Al asiento se le responde `amount-out-of-range`, con el nombre de la cuenta, igual que en una cuenta que se
  actualiza directamente.
- Los deltas pendientes solo se suman pasada la mitad del rango, así que las cuentas más usadas pagan una lectura
  indexada por delta mientras están lejos del límite. Los asientos que compiten entre sí en el límite, o que llegan
  mientras nada se incorpora y suman más de la mitad del rango, todavía pueden dejar deltas que no caben.
- El trabajo de incorporación nunca se detiene por una cuenta. Cuando el total de una tanda llevaría una cuenta más allá
  del límite, deja pendientes los deltas de esa cuenta, marca la cuenta (`folding_stopped_at`, una sola vez y para
  siempre) e incorpora todas las demás. Las lecturas siguen sumando los deltas pendientes, así que los saldos siguen
  exactos; una cuenta marcada no recibe más asientos; el medidor `ledger.balances.folding.stopped` cuenta las cuentas
  marcadas, y el delta pendiente más antiguo sigue envejeciendo.

## Consecuencias

- Una cuenta en su límite ya no puede detener la incorporación de las demás, y un asiento que pasa el límite se rechaza
  con la misma respuesta, sea cual sea la cuenta.
- En las carreras de arriba, los totales de una cuenta marcada pueden pasar de 2^53 - 1 en lo que estaba en curso: la
  base de datos los mantiene exactos, pero un programa cliente que los lee como números de JavaScript ya no (la única
  excepción a la consecuencia del ADR 25).
- Una cuenta que llega a su límite deja de recibir asientos para siempre. En la cuenta de compensación del riel eso
  detendría los pagos; el cierre de periodo de la hoja de ruta (opción 2) es el remedio, y una alerta mucho antes del
  límite les corresponde a los tableros.
