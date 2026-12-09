# 79. La proyección de movimientos: filas con clave, saldos sumados al leerlos, frescura comprobada contra el libro mayor, y una huella

[English](../../adr/0079-the-movements-projection.md) <!-- source: sha256 3174a1bd425ce689 -->

- Estado: aceptada
- Fecha: 27 de noviembre de 2026

## Contexto

Los movimientos de una cuenta, cada uno con el saldo que deja, y el resumen de un periodo se leen de una proyección que
un consumidor construye a partir del tópico de movimientos. Los eventos pueden llegar dos veces, tarde (desde un tópico
de reintentos) o en desorden entre particiones; la proyección debe terminar igual, debe quedar idéntica byte por byte
cuando se reconstruye, y sus respuestas deben decir qué tan al día están.

## Opciones consideradas

1. Guardar cada movimiento con su saldo acumulado, calculado a medida que llega.
2. Guardar cada movimiento tal como lo dijo el evento, con el asiento y la línea como clave, y sumar los saldos cuando
   se leen.

## Decisión

La opción 2, en `ledger.movements` (el esquema del módulo del libro mayor; datos derivados, sin clave foránea hacia las
tablas del libro mayor).

- **Filas.** Asiento, línea, organización, cuenta, lado, monto, moneda, tipo de asiento, origen, asiento reversado,
  instante y el identificador del evento: nada que calcule el consumidor, así que las filas son una función del
  conjunto de eventos.
- **Lecturas.** Primero lo más nuevo, por asiento y línea, en páginas por cursor; el saldo después del movimiento más
  nuevo de la página es la suma de todos los movimientos hasta él, y cada uno de los que siguen abajo resta el suyo. El
  resumen de un periodo suma los movimientos anteriores al periodo y los que caen dentro de él. Quien puede ver los
  asientos puede ver los movimientos.
- **Frescura.** Cada respuesta lee, en una sola instantánea, los débitos y los créditos de la cuenta en la proyección y
  las sumas de la cuenta en el libro mayor: la proyección solo tiene movimientos de asientos confirmados, así que,
  cuando son iguales, muestra todos los movimientos que tenía el libro mayor (`complete`, en `checkedAt`); si no,
  muestra todos los movimientos registrados antes de la línea más antigua que le falta (`upToDate`). También dice si se
  está reconstruyendo.
- **Datos iniciales.** La migración que trajo los eventos escribió en la bandeja de salida los movimientos de cada
  asiento registrado hasta entonces, en orden, así que la proyección está completa desde el primer día.
- **Huella.** Una línea de texto por movimiento, en el orden de los asientos y las líneas y con formatos fijos, unidas
  por saltos de línea, y el SHA-256 de eso; de forma opcional, solo los movimientos de los asientos registrados antes de
  un instante, para que una reconstrucción mientras llegan pagos se pueda comparar en su pasado.

## Consecuencias

- Los eventos repetidos, los que llegan tarde y los que llegan en desorden dejan la proyección como si cada uno hubiera
  llegado una vez, en orden; una reconstrucción da la misma huella.
- Lo que cuesta: cada página y cada resumen suman la historia de la cuenta (un escaneo del índice de sus movimientos), y
  la frescura lee el saldo contable de la cuenta; para cuentas con muchísimos movimientos hará falta un saldo acumulado
  con puntos de control. El worker mide, cada pocos segundos, cuántas líneas del libro mayor le faltan a la proyección,
  en todo el libro mayor.
