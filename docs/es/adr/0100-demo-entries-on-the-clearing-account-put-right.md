# 100. Los asientos manuales de la demostración en la cuenta de compensación del riel se corrigen antes de su primer archivo de liquidación

[English](../../adr/0100-demo-entries-on-the-clearing-account-put-right.md) <!-- source: sha256 7ce096421cd27a5c -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

Antes de que existiera el riel simulado, los datos de demostración registraron las recargas de Demo Wallet SAS
y las ventas de Demo Marketplace SAS como asientos manuales en la cuenta de compensación del riel (1100). El riel
nunca los liquidó: los primeros archivos de las organizaciones mostrarían cada uno como falta en el riel. La
demostración debe mostrar un primer día conciliado sin ninguna diferencia, y los asientos nunca se cambian ni se
borran.

## Opciones consideradas

1. Dejarlos, y que el primer archivo los muestre como diferencias.
2. Aprobar ajustes para ellos en la demostración.
3. Corregirlos como lo haría un contador: registrar cada uno otra vez por donde de verdad entró el dinero,
   y reversar el asiento en 1100, para que el asiento y su reversión se expliquen entre sí (ADR 89).

## Decisión

Opción 3, en los datos de demostración, antes del primer cierre del día del riel: cada recarga y cada venta se
registra otra vez como una transferencia bancaria (un débito a 1200, con la misma consignación, con una referencia
fija, en el banco simulado, así que 1200 sigue siendo igual a esa cuenta) y el asiento en 1100 se reversa.
Cada paso se busca antes de volver a hacerlo, así que repetir la demostración no cambia nada.

## Consecuencias

- Los primeros archivos de la demostración se concilian sin ninguna diferencia,
  y las billeteras conservan sus saldos.
- Lo que cuesta: la demostración lleva seis correcciones que cuentan cómo se formaron los datos; una base de datos
  creada desde cero también pasa por ellas.
