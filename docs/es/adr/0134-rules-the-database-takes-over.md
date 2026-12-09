# 134. Reglas que asume la base de datos, y reglas que se quedan en los servicios

[English](../../adr/0134-rules-the-database-takes-over.md) <!-- source: sha256 f35ec406d17ab9be -->

- Estado: aceptada; modifica [ADR 15](0015-wallets-are-ledger-accounts.md) y [ADR 24](0024-idempotency-by-header-and-fingerprint.md)
- Fecha: 28 de noviembre de 2026

## Contexto

Probar una vez cada regla de la base de datos (ADR 128) mostró dos cosas. Algunas reglas de las que depende el dinero
solo las hacían cumplir los servicios. Y algunas reglas de la base de datos dejaban pasar una fila que las rompía,
porque SQL tiene tres valores: un CHECK pasa cuando su expresión es NULL, una clave foránea de varias columnas no se
comprueba cuando una de ellas es NULL, y `uuid_extract_version` y `uuid_extract_timestamp` responden NULL para un
identificador de otra variante o de otra versión.

## Opciones consideradas

1. Dejar a los servicios como los únicos guardianes de sus reglas, y los CHECK como estaban.
2. Llevar a la base de datos cada regla que sus propias tablas pueden decidir, cerrar cada hueco que abrió un NULL, y
   dejar escrito por qué cada regla que se queda en un servicio se queda allí.

## Decisión

Opción 2, solo con migraciones hacia adelante (de V026 a V037, y la V005 del simulador), que dejaron los datos
existentes como estaban: la base de datos de desarrollo no tenía ninguna fila que las reglas nuevas rechacen.

Lo que asume la base de datos:

- Cada organización conserva al menos un propietario, comprobado en la confirmación (V027).
- Una cuenta de billetera tiene su billetera, comprobado en la confirmación; y la cuenta de una billetera está en la
  cuenta agrupadora del tipo de su titular (V028).
- Una clave de idempotencia se confirma con su respuesta, comprobado en la confirmación (V029): el ADR 24 lo hacía
  cumplir solo con código.
- Una cuenta que se mueve por deltas no pasa el límite de sus totales acumulados (V026, ADR 132).
- Los asientos manuales y las reversiones no nombran ningún origen (V031).
- Lo que fijó un paso, una vez fijado, nunca cambia: la activación y el rechazo de una llave (V032), el rechazo, la
  devolución y la cancelación de una dispersión (V034), la foto de un archivo conciliado (V036).
- Una respuesta del banco nombra una dispersión que existe (V034), y una línea de un archivo de liquidación va en un
  sentido o en el otro (V005 del simulador).

Los huecos que abrió un NULL, cerrados: las reglas de la forma `(state) = (a IS NOT NULL AND b IS NOT NULL)`, que
dejaban que una fila fuera de ese estado llevara uno de los dos, se parten en dos igualdades; las condiciones
compuestas que un NULL volvía NULL se escriben para que un NULL no las cumpla; las reglas sobre identificadores
comparan con `IS NOT DISTINCT FROM`. Entre ellos: un ajuste aprobado sin nadie que lo aprobara, que se saltaba las dos
personas del ADR 95; un sello por encima del número 1 que no nombraba ningún sello anterior; un archivo de liquidación
no rechazado al que le faltaban sus cifras; un pago aceptado sin monto (de V030 a V037, V005 del simulador).

Lo que se queda en los servicios, y por qué:

- **Lo que un saldo tiene reservado es la suma de sus reservas activas** (ADR 28): una comprobación en la confirmación
  leería cada reserva activa de la cuenta en cada reserva, el costo que el ADR 28 evitó. Las invariantes lo comprueban
  (ADR 115) y una prueba de propiedades lo explora.
- **El asiento de una operación lleva sus montos y sus cuentas**: el de un pago entrante y el de su devolución
  (ADR 35), los cargos del asiento de un pago, la reserva de su plazo de liberación y los cargos de su devolución
  (ADR 50), cada paso de una dispersión (ADR 60), el de un reembolso. El asiento está en el esquema del libro mayor y la
  operación en otro, y las reglas de ningún módulo leen las tablas de otro módulo (ADR 2). Las invariantes comprueban
  que cada operación tenga su asiento; las pruebas de propiedades los comparan.
- **El archivo de un lote lleva sus dispersiones** en sus posiciones, con sus montos y sus cuentas de destino: la base
  de datos comprueba el conteo y la suma (`payouts.check_batch`); el contenido del archivo lo arma y lo lee el código, y
  se guarda su SHA-256.
- **La cuenta del banco de dispersiones es igual a la cuenta en el banco simulado**: dos servicios y dos esquemas;
  conciliarlas es trabajo de la conciliación.
- **Qué permisos solo tiene una persona, los códigos de los alcances, un token acotado por el rol de su creador, y que
  quien aprueba la propuesta de un token no sea su creador** (ADR 101 a 103): los permisos son una tabla del código, no
  de la base de datos, y la última regla necesita los tokens del módulo identity dentro del esquema de la conciliación
  (ADR 2).
- **La forma canónica de un sello** (ADR 107): la calcula y la verifica el código; la base de datos guarda las huellas,
  su cadena y los asientos que pertenecen a cada sello.
- **Las cuentas y el monto de un ajuste siguen a su diferencia, el monto de una diferencia es lo que le falta a su
  elemento, y la foto de un archivo es el cuadre de la conciliación en el momento en que se concilió** (ADR 92 a 96):
  los calcula el motor a partir de la copia del libro mayor; la base de datos guarda la forma de cada uno, y la foto una
  vez tomada.

## Consecuencias

- Un cambio que pasa por fuera de los servicios (un script, una sentencia manual) lo rechaza la base de datos en cada
  regla de arriba que ella asume.
- Las pruebas de las garantías muestran que la base de datos rechaza cada violación que se intentó; el inventario ahora
  incluye las reglas nuevas y sus casos.
- Las reglas que se quedan en los servicios las comprueban las invariantes, en los casos que enumera el ADR 115, y las
  pruebas.
