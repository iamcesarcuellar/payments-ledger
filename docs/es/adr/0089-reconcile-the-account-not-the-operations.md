# 89. Conciliar la cuenta de compensación del riel, no una tabla de operaciones

[English](../../adr/0089-reconcile-the-account-not-the-operations.md) <!-- source: sha256 bfcc7e5c167d97f8 -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

El libro mayor lleva, en la cuenta de compensación del riel (1100, un activo en COP), lo que la organización tiene en
el riel: cada pago liquidado la debita, y cada devolución y cada reembolso la acreditan. Conciliar contra el riel
podría comparar el archivo del riel con las tablas de pagos, devoluciones y reembolsos del módulo payments, o con la
cuenta misma. Los asientos manuales, las reversiones y los errores del propio módulo llegan a la cuenta sin ser
operaciones de ninguna tabla.

## Opciones consideradas

1. Comparar el archivo con las tablas de pagos, devoluciones y reembolsos.
2. Comparar el archivo con las líneas de la cuenta: cada línea de la 1100, la haya registrado lo que sea.

## Decisión

Opción 2. Cada línea de la 1100 se explica por una línea de un archivo, por un ajuste aprobado (ADR 94) o por su
reversión (una línea y su reversión se explican la una a la otra), y cada línea de un archivo, por una línea de la 1100
o por un ajuste. Las líneas de pagos, devoluciones y reembolsos, y también las de asientos manuales y de reversiones,
se concilian todas. Cada línea de la cuenta conoce la referencia del riel de la operación de la que viene, que se le
pide al punto de entrada público de payments (ADR 91); una línea sin una operación así (un asiento manual) no tiene
ninguna, y solo se explica por su reversión o por un ajuste.

## Consecuencias

- Lo que prueba la conciliación es una afirmación sobre el dinero que el libro mayor dice tener, y el cuadre de la
  conciliación (ADR 96) se puede escribir sobre el saldo de la cuenta.
- Un asiento manual en la 1100 aparece como falta en el riel en el archivo siguiente, como debe ser.
- Lo que cuesta: la conciliación necesita cada línea de la cuenta, que guarda un consumidor de los movimientos
  (ADR 91), y la referencia de cada una, que da payments. La opción 1 dejaría los asientos manuales y los defectos del
  módulo por fuera de toda comprobación.
