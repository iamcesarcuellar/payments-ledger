# 60. Un asiento por cada paso de una dispersión, y la cuenta 2700 para lo que una billetera cerrada ya no recibe

[English](../../adr/0060-one-entry-per-payout-step.md) <!-- source: sha256 7430c0c9c212009e -->

- Estado: aceptada
- Fecha: 26 de noviembre de 2026

## Contexto

Una dispersión mueve dinero en hasta tres pasos después de su solicitud: el banco la paga, la rechaza o la devuelve
después de pagarla. Cada paso debe mover el dinero una sola vez, sin importar lo que repita el banco, y cualquiera debe
ver, desde la dispersión, qué asiento hizo qué. Una billetera puede cerrarse mientras su dispersión viaja, y una
billetera cerrada no recibe asientos (ADR 14); aun así, el dinero debe ir a alguna parte y quedar como una deuda con su
titular.

## Opciones consideradas

1. Un asiento por paso, cada uno de un tipo propio y que viene de la dispersión; lo que una billetera cerrada ya no
   recibe va a una cuenta de sistema nueva.
2. Un asiento para la solicitud, y una reversión de él para un rechazo o una devolución.
3. Reabrir la billetera cerrada para que reciba el dinero de vuelta.

## Decisión

La opción 1.

- **Tipos** (V012): `payout_request` (de la billetera a la 2300), `payout_cancellation` (de la 2300 a la billetera,
  antes de cualquier lote), `payout_settlement` (de la 2300 a la 1200: el banco pagó), `payout_rejection` (de la 2300 a
  la billetera: el banco rechazó) y `payout_return` (de la 1200 a la billetera: el banco la devolvió después de
  pagarla). Estos cinco tipos, y solo ellos, vienen de un origen de tipo `payout`; un índice único deja un solo asiento
  por dispersión y tipo, y la API de asientos nunca los reversa a mano (ADR 57).
- **2700.** El plan de cuentas inicial pasa a la versión 3 con la 2700, «Dispersiones por devolver a los titulares», un
  pasivo en COP con la función de sistema `payouts_to_return`. Cuando la billetera ya no recibe asientos, una
  cancelación, un rechazo o una devolución acreditan la 2700 en su lugar, y la dispersión lo dice (`creditedTo`). Qué
  hacer con el dinero de la 2700 queda por fuera de esta decisión.
- **En la base de datos** (V013): el asiento de cada paso se nombra mediante una clave foránea compuesta sobre su
  identificador, su organización, su tipo y su origen, así que una dispersión solo puede nombrar un asiento de ese mismo
  paso que venga de ella misma; una restricción sobre el estado ata cada paso a su asiento, a su instante y, en un
  rechazo o una devolución, al motivo del banco.

## Consecuencias

- Cada peso de una dispersión se puede rastrear paso a paso, y ningún paso puede moverlo dos veces.
- Un rechazo no es una reversión: la solicitud se queda, y el dinero regresa como lo que es, un rechazo.
- La 2700 solo crece con las dispersiones de billeteras cerradas; el worker mide lo que tiene.
- El libro mayor no comprueba que cada dispersión nombre cada uno de sus asientos: el módulo de dispersiones escribe
  los dos en una sola transacción, y una comprobación SQL sobre los datos lo confirma.
