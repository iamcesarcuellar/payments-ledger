# 21. Los asientos: líneas numeradas que cuadran, que la base de datos comprueba y nunca deja cambiar

[English](../../adr/0021-journal-entry-model.md) <!-- source: sha256 0da5c179a922c79c -->

- Estado: aceptada; modificada por [ADR 57](0057-operations-resolve-their-own-holds-and-entries.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Cada movimiento de dinero se vuelve un asiento. Un asiento que no cuadra, que tiene una sola línea, que pone una línea
en una moneda distinta de la de su cuenta o que cambia después de registrado no debe ser posible, ni siquiera por un
error en el código que está por encima de la base de datos. Los pagos, las dispersiones, las comisiones y la
conciliación registrarán asientos desde sus propias transacciones, y nada de lo que implica registrar uno puede
serializar una organización entera.

## Opciones consideradas

1. Asientos y líneas como tablas simples, con cada regla comprobada en Java.
2. Un asiento guardado como una fila, con sus líneas en una columna JSON, comprobado por un trigger.
3. Una fila por asiento y una fila por línea, con restricciones, claves foráneas compuestas y una comprobación
   diferida hasta la confirmación, y sin UPDATE, DELETE ni TRUNCATE.

## Decisión

Opción 3, en el esquema `ledger`.

- **Asiento.** La organización, el tipo (`manual`, `reversal`; los módulos posteriores agregan los suyos), la
  descripción, quién lo registró, un origen opcional (el tipo y el identificador de la operación de la que viene, para
  los módulos que registrarán en nombre de un pago, una dispersión o un ajuste) y el conteo de sus líneas, de 2 a 100.
  Su identificador es un UUID versión 7 cuya marca de tiempo es el instante en que el servidor lo registró, su única
  fecha (una restricción check ata los dos): los asientos se ordenan por identificador, y un rango de fechas es un
  rango de identificadores. No hay contador, secuencia ni fila compartida por organización.
- **Líneas.** Numeradas de 1 al conteo del asiento; el número de la línea es parte de la clave y no puede pasar del
  conteo. Una clave foránea compuesta ata cada línea a la organización y al conteo de su asiento, y otra a la fila de
  saldo de la cuenta, por cuenta, organización y moneda: una línea solo puede nombrar una cuenta auxiliar de su
  organización, en la moneda de esa cuenta. Los montos son enteros positivos dentro de los límites del ADR 25.
- **Comprobado en la confirmación.** Un trigger de restricción diferido comprueba cada asiento cuando su transacción
  se confirma: que estén todas sus líneas, que los débitos sean iguales a los créditos en cada moneda, que cada total
  esté dentro del límite y que una reversión refleje su original línea por línea. Una vez que el asiento se confirma
  con todas sus líneas, cada número está tomado, así que no se puede agregar ninguna línea después.
- **Solo crece.** Unos triggers rechazan UPDATE y DELETE en los asientos y las líneas, y TRUNCATE en cada tabla del
  libro mayor.
- **Reversión.** Un asiento nuevo de tipo `reversal`, con las mismas líneas en los lados opuestos, enlazado con el
  original. Un índice único hace que haya una sola por asiento; una reversión nunca se reversa; cumple cada regla de
  un asiento, así que se rechaza una reversión que dejaría una cuenta por debajo de cero.
- **Punto de entrada.** `Ledger.record` y `Ledger.reverse`, en el paquete público del módulo, registran dentro de la
  transacción de quien los llama (propagación `MANDATORY`). Los asientos manuales usan el mismo punto de entrada.

## Consecuencias

- Ningún camino del código puede confirmar un asiento roto o alterado; las comprobaciones de Java solo dan mejores
  errores.
- Cada asiento cuesta una comprobación diferida en la confirmación (una lectura de sus líneas por un índice).
- Los errores se deshacen, nunca se editan; la historia queda exactamente como se registró.
- El rol de la base de datos todavía puede desactivar los triggers; unos roles separados por servicio, con el mínimo
  privilegio, cerrarían eso.
