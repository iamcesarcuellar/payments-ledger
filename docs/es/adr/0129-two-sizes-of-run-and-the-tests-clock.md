# 129. Dos tamaños de corrida, y el reloj del producto en manos de las pruebas

[English](../../adr/0129-two-sizes-of-run-and-the-tests-clock.md) <!-- source: sha256 118ba421993aa908 -->

- Estado: aceptada
- Fecha: 28 de noviembre de 2026

## Contexto

Una corrida que espera un desarrollador debe seguir siendo corta; encontrar carreras raras necesita muchos más
casos y rondas. Y las pruebas de vencimientos, cortes y fines de mes no deben esperar a que pase el tiempo real.

## Opciones consideradas

1. Un solo tamaño, y el tiempo real.
2. Dos tamaños (normal y largo) elegidos por un parámetro, y un reloj del producto que las pruebas pueden mover.

## Decisión

La opción 2. `make test` corre el tamaño normal; `make test-soak`, el tamaño largo, con más casos generados por
propiedad y más rondas por escenario de concurrencia. El tamaño, como la semilla, se imprime en el resumen.

El producto toma cada instante de un solo `Clock` (ADR 135). En la aplicación de pruebas, ese reloj es el de las
pruebas: corre con el tiempo real, y una prueba lo puede adelantar, congelar o poner en un instante exacto (un
milisegundo antes de un vencimiento, el primer instante de un mes en Colombia), y luego dejarlo correr otra vez.
Nunca va hacia atrás, así que los identificadores y los instantes conservan su orden.

## Consecuencias

- Ninguna prueba duerme para dejar pasar el tiempo.
- El tamaño largo es para una corrida aparte, no para cada cambio.
