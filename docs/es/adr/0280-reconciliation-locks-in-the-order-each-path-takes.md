# 280. Las filas de la conciliación se bloquean en el orden que toma cada camino, detrás de la fila de la organización

[English](../../adr/0280-reconciliation-locks-in-the-order-each-path-takes.md) <!-- source: sha256 151a4a528357ecb0 -->

- Estado: aceptada; modifica [ADR 99](0099-lock-order-with-reconciliation.md)
- Fecha: 9 de diciembre de 2026

## Contexto

El ADR 99 fijó un solo orden para los bloqueos de la conciliación: primero la fila de conciliación de la
organización, luego la fila de un archivo, la de una diferencia y la de un ajuste, en ese orden, y las filas
nuevas al final. El código no respeta la parte del medio de ese orden, y ningún acta lo decía:

- aprobar un ajuste bloquea el ajuste, y luego su diferencia (`ResolutionService.approve`);
- conciliar un archivo inserta las filas de los elementos de sus líneas y de las líneas del libro mayor, y solo
  entonces bloquea cada diferencia abierta y su propuesta pendiente (`ReconciliationEngine.reconcileNext`, y lo mismo
  para lo que llega después de un corte);
- el buzón inserta un archivo nuevo, sus líneas y su evento, y solo entonces actualiza los archivos que lo esperaban
  (`MailboxService.take`).

Los archivos no muestran cuándo tomó cada camino su orden.

## Opciones consideradas

1. Cambiar los tres caminos al orden escrito del ADR 99.
2. Dejar por escrito el orden que toman los caminos: lo que los libra de un interbloqueo es la fila de la
   organización, que cada uno de ellos toma primero.

## Decisión

La opción 2. Cada transacción que cambia los archivos, los elementos, las diferencias o los ajustes de una
organización toma primero la fila de conciliación de la organización (`reconciliation.participants`, `FOR UPDATE`),
después de la clave de idempotencia que toma la escritura de un miembro (ADR 24). Detrás de esa fila, cada camino
bloquea e inserta en su propio orden: una propuesta bloquea la diferencia, y luego su propuesta pendiente; una
aprobación bloquea el ajuste, y luego su diferencia; una conciliación bloquea el archivo, inserta sus elementos, y
luego bloquea cada diferencia abierta y su propuesta pendiente; el buzón inserta el archivo nuevo, y luego actualiza
los archivos que lo esperaban. El resto del ADR 99 sigue en pie: las líneas del libro mayor de un ajuste están en
cuentas de sistema, cuyos saldos nunca se bloquean; el consumidor del lado del libro mayor no bloquea nada de la
conciliación; el orden del simulador; y ninguna transacción espera al riel ni a Kafka.

## Consecuencias

- Dos transacciones de la conciliación de una misma organización nunca tienen tomadas sus filas a la vez, así que el
  orden detrás de la fila de la organización no puede causar un interbloqueo entre ellas.
- Un camino que cambiara las filas de la conciliación sin tomar primero la fila de la organización necesitaría un
  orden propio.
