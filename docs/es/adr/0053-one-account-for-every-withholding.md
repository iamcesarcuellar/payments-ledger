# 53. Cada retención se acredita a una sola cuenta, la 2500; su impuesto lo dice el cargo

[English](../../adr/0053-one-account-for-every-withholding.md) <!-- source: sha256 555dd86765f9ecf0 -->

- Estado: aceptada
- Fecha: 26 de noviembre de 2026

## Contexto

Las reglas de retención llevan un impuesto (renta, IVA o ICA) como la etiqueta que muestran en el resumen de
retenciones, y una organización puede tener hasta diez de ellas encendidas. Su dinero se les debe a las autoridades
tributarias hasta que se paga, cosa que este producto no hace. El plan de cuentas inicial tiene una cuenta de sistema
para las retenciones por pagar (2500) y agrega cuentas de sistema solo a través de su catálogo (ADR 16).

## Opciones consideradas

1. Una cuenta de sistema por impuesto (renta, IVA, ICA), agregada al plan de cuentas inicial.
2. Una cuenta por regla, creada cuando se crea la regla.
3. Una cuenta para todas las retenciones, la 2500, con el impuesto y la regla de cada una escritos en los cargos del
   pago.

## Decisión

La opción 3. Cada retención es una línea que acredita la 2500; el cargo que la produjo dice su impuesto, su regla, su
porcentaje y su base (ADR 50), y de ahí leen los resúmenes de retenciones y cualquier reporte por impuesto.

## Consecuencias

- Ninguna cuenta de sistema nueva y ninguna actualización del plan de cuentas; el saldo de la 2500 es todo lo retenido
  y no devuelto.
- Lo que se debe por impuesto sale de los cargos, no de un saldo.
- Dividir la 2500 por impuesto más adelante es una actualización del catálogo y un asiento de traslado, si algún día
  hace falta para pagarles a las autoridades.
