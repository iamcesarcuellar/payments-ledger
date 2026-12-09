# 92. El emparejamiento es una función de dos conjuntos, por elementos, y espera la copia del libro mayor

[English](../../adr/0092-matching-as-a-function-of-two-sets.md) <!-- source: sha256 7696ef437b5d8a11 -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

El resultado de conciliar debe depender de dos conjuntos, las líneas de los archivos y las líneas de la cuenta de
compensación, no del orden en que llegaron: conciliar primero con el archivo o primero con los movimientos debe dar lo
mismo, y hacerlo otra vez no debe cambiar nada. Un consumidor que se atrasa no debe inventar diferencias; un libro
mayor que registra tarde debe mostrar que lo hizo tarde. Una devolución de un pago con cargos llega a la 1100 en dos
líneas (la captura de su reserva y el asiento que devuelve los cargos, ADR 55), mientras que el riel la liquida como
una sola.

## Opciones consideradas

1. Emparejar cada línea de un archivo con una línea del libro mayor, en el orden en que llegan.
2. Agrupar los dos lados por elemento y mantener, para cada elemento, una diferencia abierta por exactamente lo que les
   falta a los dos lados para decir lo mismo.

## Decisión

Opción 2.

- **Elementos.** Una operación del riel, por su referencia y su sentido (`ref:credit:<reference>` para una
  transferencia recibida, un débito de la 1100; `ref:debit:<reference>` para una devolución enviada, un crédito de
  la 1100), tenga las líneas del libro mayor que tenga; una línea de un archivo cuya referencia y cuyo sentido ya
  lleva una línea anterior de un archivo (`dup:<file>:<line>`); y una línea del libro mayor sin referencia
  (`line:<entry>:<line>`), a la que se une su reversión, para que las dos se expliquen la una a la otra. Las líneas de
  los asientos de ajuste pertenecen a su diferencia, nunca a un elemento. Cada línea pertenece como mucho a un
  elemento, una sola vez (la base de datos lo mantiene así), así que nada se empareja dos veces.
- **Lo que le falta a un elemento**: lo que dicen sus líneas de archivos, menos lo que dicen sus líneas del libro
  mayor, menos lo que sumaron los ajustes aprobados, como efectos sobre la posición de la organización en el riel. Un
  elemento al que le falta algo tiene exactamente una diferencia abierta por ese monto; uno al que no le falta nada no
  tiene ninguna (ADR 93).
- **Cuándo.** Un archivo se concilia una vez que está validado, que el archivo anterior está conciliado y que la copia
  del libro mayor está completa hasta el corte del archivo (ADR 91); mientras tanto, su conciliación espera y lo dice.
  Conciliar, en una transacción con la fila de la organización bloqueada: las líneas del archivo se unen a sus
  elementos, las líneas del libro mayor registradas antes del corte se unen a los suyos, y cada elemento tocado se
  evalúa al corte. Luego, y en cada corrida posterior del worker (cada `ledger.reconciliation.jobs.interval`, 2 s), las
  líneas registradas después del corte cuyo elemento está pendiente se unen a él, hasta el instante en que la copia
  está completa (`watermark-margin`, 5 s antes de ahora): lo que faltaba y llega entonces cierra su diferencia como
  tardía, con lo que tardó. Las líneas cuyo elemento no está pendiente se quedan en tránsito hasta el corte siguiente.
- **Tiempo de los datos.** Si una línea del libro mayor fue tardía se decide por su instante frente al corte, nunca por
  cuándo la guardó el consumidor, así que la historia sale igual, llegue primero lo que llegue.

## Consecuencias

- Los mismos dos conjuntos dan los mismos emparejamientos y las mismas diferencias, haya llegado primero el archivo o
  los movimientos; una segunda corrida no encuentra nada nuevo.
- Lo que cuesta: cada evaluación lee los lados y los ajustes del elemento; la comprobación de que la copia está
  completa lee cada vez las líneas de la cuenta anteriores al corte; y dos asientos de una misma transacción que caen a
  ambos lados de la marca de agua pueden mostrar, por unos segundos, una diferencia que la corrida siguiente cierra. La
  opción 1 haría que el resultado dependiera de la llegada, y fallaría con las dos líneas de una devolución.
