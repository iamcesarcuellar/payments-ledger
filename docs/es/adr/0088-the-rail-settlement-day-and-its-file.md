# 88. El día de liquidación del riel se cierra a mano, y cada cierre le deja a cada participante el archivo de su posición

[English](../../adr/0088-the-rail-settlement-day-and-its-file.md) <!-- source: sha256 764d452f4ac83e10 -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

Nada comparaba lo que el libro mayor dice que tiene en el riel (la cuenta de compensación del riel, 1100) con lo que
dice el riel. El riel simulado liquida cada transferencia y cada devolución una por una y de inmediato (ADR 34);
necesita una fecha de liquidación y, al final de cada fecha, un archivo por participante que diga lo que liquidó, y que
el libro mayor pueda comparar con su cuenta. La demostración, las comprobaciones y una persona en el panel deben poder
hacer que un día termine cuando quieran, como con el día hábil del banco simulado (ADR 63).

## Opciones consideradas

1. Una fecha de liquidación que sigue el reloj y cierra a una hora fija.
2. Una fecha de liquidación que solo avanza cuando alguien cierra el día, un día calendario por cierre; cada cierre
   escribe el archivo de esa fecha de cada participante.
3. Sin fechas: un archivo armado a pedido, de cualquier periodo que se pida.

## Decisión

Opción 2, en el simulador (V004 de su propio historial), independiente del día hábil del banco simulado.

- **La fecha.** Una fila la guarda; empieza en el día de la migración en Colombia, y avanza un día calendario cada vez
  que se cierra el día, desde la API del simulador o desde el panel. No modela horas ni festivos.
- **Cada liquidación conserva su fecha.** Una transferencia o una devolución que liquida un participante del libro
  mayor escribe una fila de `rail.settlements` con la fecha vigente, en la transacción que la liquida, y lee la fecha
  bajo un bloqueo compartido que el cierre toma en modo exclusivo: lo que se liquida mientras el día se cierra cae en
  ese día o en el siguiente, nunca en los dos y nunca en ninguno. Las tablas de transferencias y de devoluciones
  conservan sus triggers intactos; lo que se liquidó antes de la migración recibió allí la primera fecha.
- **El cierre**, en una transacción: para cada participante del libro mayor, el archivo de la fecha se arma y se
  publica en su buzón, aun cuando no liquidó nada, para que su numeración no tenga huecos; luego la fecha avanza. El
  corte es un instante en milisegundos, como el que llevan los asientos del libro mayor.
- **El archivo** es un camt.053.001.08 (BankToCustomerStatement) que escribe el código de este repositorio a partir de
  las definiciones públicas, sin validarlo contra los esquemas oficiales: dice la posición del participante en esa
  fecha, y lleva su identificador de mensaje, su número (desde 1, sin huecos), la fecha, su periodo en instantes (desde
  el final de su archivo anterior, o desde su inscripción, hasta este cierre), su saldo inicial (el saldo final de su
  archivo anterior, cero para el primero) y su saldo final (el inicial más sus créditos menos sus débitos), el conteo y
  las sumas de sus líneas, y una línea por cada transferencia que recibió (un crédito: el identificador de transacción
  del riel y el identificador de extremo a extremo) y por cada devolución que envió (un débito: el identificador que le
  dio el participante y el de la transferencia devuelta), cada una con su monto, su fecha de liquidación y cuándo se
  contabilizó. No lleva ningún nombre, documento, llave ni número de cuenta. Solo COP. Se escribe una sola vez, con su
  SHA-256: descargarlo da los mismos bytes cada vez.
- **Lo que no es.** El riel sigue liquidando en bruto y de inmediato; el archivo dice la posición del día de un
  participante, y no es una liquidación neta diferida.

## Consecuencias

- La demostración y las comprobaciones deciden cuándo termina un día; a los archivos no les pasa nada hasta que alguien
  cierra el día.
- Lo que cuesta: cada liquidación toma una fila más y un bloqueo compartido sobre una fila, y las liquidaciones esperan
  el rato corto que dura un cierre. La opción 1 haría que cada comprobación esperara a un reloj; la opción 3 dejaría que
  dos archivos cubrieran la misma liquidación.
- El formato y las reglas son de este simulador; nada de aquí describe cómo reporta o liquida ningún sistema real.
