# 105. La liquidación del comercio: armada con las líneas de la billetera, atada al libro mayor

[English](../../adr/0105-the-merchant-settlement.md) <!-- source: sha256 7dc8123c297ecf7b -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

La liquidación de un comercio para un periodo reúne lo que se le pagó y lo que se le cobró, lo que se devolvió y lo que
se reembolsó, lo que se le pagó en dispersiones, lo que el plazo de liberación todavía aparta, y los saldos de su
billetera. Sus cifras viven en cuatro módulos (payments, pricing, payouts y el libro mayor), y ningún módulo lee el
esquema de otro. Debe cuadrar con el libro mayor, y decirlo.

## Opciones consideradas

1. Un módulo nuevo para los reportes, que dependa de todos los demás.
2. Armarla en payments, con las tablas de payments.
3. Armarla en payouts, con las líneas de la billetera en el libro mayor, clasificadas según el origen de cada asiento,
   y enriquecerlas con las cifras de payments a través del punto de entrada de payments.

## Decisión

La opción 3. Payouts ya depende de payments, del libro mayor y de accounts, así que no aparece ninguna dependencia ni
ningún módulo nuevo.

- El libro mayor da, a través de su nuevo punto de entrada `AccountActivity`, el saldo de la billetera antes del
  periodo, cada línea del periodo con el origen de su asiento (y, para la captura de una reserva, el origen de esa
  reserva) y el saldo al final, y lo que las reservas del plazo de liberación (de un pago entrante) todavía apartan al
  final.
- Cada línea toma su lugar: el crédito de un pago (con su monto, su comisión, su IVA y sus retenciones, del nuevo
  punto de entrada de payments, `PaymentFigures`, que lee los cargos de pricing a través del punto de entrada de
  pricing), la captura de una devolución o de un reembolso, una dispersión solicitada, cancelada, rechazada o devuelta
  a la billetera; todo lo demás (un asiento manual, una reversión) se muestra como otros movimientos, y nunca se
  descarta. Las dispersiones pagadas, y las que se devolvieron a la 2700 porque la billetera estaba cerrada, salen de
  la tabla propia de payouts: no mueven la billetera.
- **Lo que la ata al libro mayor**: el saldo inicial, más todo lo que subió la billetera, menos todo lo que la bajó,
  es igual al saldo final, que es el saldo de la billetera en el libro mayor al final; si el periodo llega hasta
  ahora, también es igual al saldo materializado de la billetera en la misma instantánea. Una tercera igualdad
  comprueba que el neto de cada pago es su monto menos sus cargos, tal como se escribieron. El reporte muestra las tres
  con sus números.
- Es de la billetera de un comercio (si no, 422 `wallet-not-a-merchant`), en JSON y CSV, con cada operación y sus
  identificadores, y sin el nombre ni el documento de ningún pagador.

## Consecuencias

- La liquidación del comercio no puede diferir del libro mayor sin decirlo: sus sumas son las líneas del libro mayor.
- Lo que cuesta: lee en una sola instantánea las líneas de la billetera del periodo y las cifras de sus pagos,
  devoluciones y reembolsos, lo que la acota a los límites de los reportes (ADR 110); las operaciones se clasifican
  por los tipos que existen hoy, y un tipo nuevo de asiento en una billetera aparecería como otro movimiento hasta que
  tenga su lugar.
