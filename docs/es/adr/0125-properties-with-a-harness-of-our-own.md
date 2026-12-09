# 125. Pruebas de propiedades con un pequeño arnés propio

[English](../../adr/0125-properties-with-a-harness-of-our-own.md) <!-- source: sha256 47163dc37c8299f1 -->

- Estado: aceptada
- Fecha: 28 de noviembre de 2026

## Contexto

Las pruebas de propiedades necesitan operaciones generadas al azar, una semilla que reproduzca una falla,
generadores que se inclinen hacia los bordes (cero, uno, el monto más grande, el límite), un contraejemplo que se
quede en el repositorio como un caso fijo, y un conteo de lo que se intentó.

## Opciones consideradas

1. Una librería de pruebas de propiedades con su propio motor de pruebas.
2. Un arnés de unas pocas clases sobre JUnit, el motor que ya usan las pruebas.

## Decisión

La opción 2. Solo se usan JUnit y AssertJ, en las versiones que maneja el parent de Spring Boot; no entra ninguna
otra dependencia. La corrida tiene una semilla (impresa en su resumen, y que se vuelve a pasar con `SEED=` o
`-Dledger.tests.seed=`); cada propiedad deriva la suya de la semilla de la corrida y de su nombre, y cada caso,
de la de la propiedad, así que un caso se puede correr otra vez por sí solo. Los generadores eligen un valor de
borde en una parte fija de los sorteos. Una falla imprime la propiedad, el caso, su semilla y las operaciones que
fallaron; ese contraejemplo se agrega luego a los casos fijos de la propiedad, que corren antes que los aleatorios
en cada corrida.

## Consecuencias

- Nada que aprender ni que actualizar aparte de JUnit, y el mismo resumen para cada conjunto.
- Sin reducción automática: un contraejemplo se reduce a mano antes de volverse un caso fijo.
- Las pruebas de propiedades exploran casos generados al azar y no son exhaustivas.
