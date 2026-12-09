# 122. El indicador de fondos de los clientes: lo que se les debe frente al dinero en el riel y en el banco

[English](../../adr/0122-the-customer-funds-indicator.md) <!-- source: sha256 3c381fee6e8bf472 -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

Una billetera digital o un marketplace guarda dinero que pertenece a sus clientes. Quien lo opera quiere ver,
de un vistazo, si el dinero que tiene en los lugares desde los que puede pagar cubre lo que les debe.

## Opciones consideradas

1. Dejárselo al balance de prueba.
2. Un indicador en el tablero, a partir de los mismos saldos, con sus partes.

## Decisión

La opción 2, por moneda. Lo que se les debe a los clientes: los saldos de las billeteras de los clientes y de los
comercios, las dispersiones en tránsito, los pagos entrantes y las dispersiones por devolver, y los fondos del riel
por identificar (dinero de alguien, que se debe hasta que se identifica). Lo que hay para pagarlo: los saldos de la
cuenta de compensación del riel y de la cuenta del banco de dispersiones. La diferencia es lo que hay menos
lo que se debe. Cada parte es una línea de la posición, el saldo contable de su función de sistema (ADR 117). Los
impuestos y las retenciones por pagar se le deben a la autoridad tributaria, no a los clientes, y quedan por fuera.

## Consecuencias

- Una cifra dice si el dinero en el riel y en el banco cubre lo que se les debe a los clientes, con sus partes.
- Lo que cuesta: es un indicador de este producto. No dice si se cumple alguna norma de salvaguarda de los fondos,
  de encaje o de cualquier autoridad, y el panel lo dice a su lado.
