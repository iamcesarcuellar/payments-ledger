# 50. Lo que se le cobró a un pago se escribe una sola vez, con su base, su porcentaje y su versión, y nunca cambia

[English](../../adr/0050-charges-written-for-good.md) <!-- source: sha256 8e0cefd6b3eeee2d -->

- Estado: aceptada; modifica [ADR 35](0035-accept-then-credit-on-settlement.md)
- Fecha: 26 de noviembre de 2026

## Contexto

Las tarifas cambian (ADR 49), pero lo que se le cobró a un pago no debe cambiar: un extracto, un resumen de
retenciones o una conciliación que se lean meses después deben encontrar las mismas cifras, y cualquiera debe poder
ver cómo se obtuvo cada una. El monto de un pago debe dividirse exactamente en lo que conservó la billetera y lo que
se cobró, haga lo que haga el código que está por encima de la base de datos.

## Opciones consideradas

1. Calcular otra vez los cargos a partir de las tarifas cada vez que se muestran.
2. Guardar solo las líneas del asiento del pago.
3. Una anotación de los cargos de cada pago, escrita en la transacción que lo acredita, que solo crece, y comprobada
   por la base de datos.

## Decisión

La opción 3, en `pricing.payment_charges` y `pricing.payment_charge_lines`.

- **La anotación.** Un encabezado por cada pago acreditado a una billetera: el identificador del pago (pricing no lee
  ninguna tabla del módulo payments), la billetera y el tipo de su titular, el riel, el monto, el neto que conserva la
  billetera, el plazo de liberación y la versión de la que salió, el instante en que se acreditó, y el número de
  cargos. Una línea por cargo, numeradas de 1 hasta ese número: el concepto (comisión, IVA, retención), la base, el
  porcentaje, lo que dio el porcentaje (`calculated_amount`), lo que se cobró (`amount`), y la versión de la que
  salió, mediante una clave foránea de su propia organización (una retención también nombra su regla).
- **Comprobada al confirmar.** Un trigger de restricción diferido comprueba que cada línea esté ahí, que haya como
  mucho una comisión, y un IVA solo con ella, y que el monto sea igual al neto más los cargos. Los números de línea
  terminan en el número de cargos, así que ningún cargo se puede agregar después.
- **Nunca cambia.** Unos triggers rechazan todo UPDATE y DELETE, salvo lo que deshace una devolución, escrito una
  sola vez (ADR 55).
- **Qué pagos.** Cada pago acreditado a una billetera desde que existe esta anotación, también los de los clientes
  (sin ningún cargo y con todo el monto como neto). Los pagos sin aplicar (cuenta 2600) no tienen ninguna; los pagos
  acreditados antes conservan lo que tenían. Un cargo de cero se escribe (un porcentaje de IVA de 0 %, una comisión
  recortada a nada) aunque el asiento no tenga una línea para él.
- **Punto de entrada.** `Charges.charge` calcula y escribe la anotación dentro de la transacción de quien llama, y la
  devuelve; `Charges.undo` y `Charges.find` lo completan. El módulo pricing no depende de payments.

## Consecuencias

- Las cifras nunca se mueven cuando se mueven las tarifas, y cada cargo dice de dónde salió.
- La regla monto = neto + cargos se cumple en la base de datos; que las líneas del asiento lleven los mismos cargos lo
  mantiene el código en la misma transacción, y lo comprueba una consulta SQL sobre los datos, como con los pagos
  (ADR 35).
- Cada pago acreditado cuesta una inserción más, y una más por cada cargo.
