# 126. Lo que afirma una prueba de concurrencia

[English](../../adr/0126-what-a-concurrency-test-asserts.md) <!-- source: sha256 cf9be15ea4f03c95 -->

- Estado: aceptada
- Fecha: 28 de noviembre de 2026

## Contexto

Una carrera aparece solo cuando las solicitudes de verdad se solapan, y un solapamiento que ocurrió una vez puede no
volver a ocurrir. Una prueba de concurrencia tiene que hacer probables los solapamientos, repetirlos y comprobar lo
que debe ser cierto, sea cual haya sido el entrelazado.

## Opciones consideradas

1. Contar solo las respuestas (tantos 201, tantos 409).
2. Soltar a la vez todas las solicitudes de una ronda, repetir la ronda y, después de cada ronda, comprobar las
   respuestas, las filas y las invariantes del dinero.

## Decisión

La opción 2. Cada ronda arranca sus hilos detrás de una sola compuerta y la abre cuando todos están esperando. Cada
escenario afirma, después de cada ronda: ninguna respuesta 5xx, salvo que se haya cortado una conexión a propósito
(ADR 127); ningún interbloqueo (PostgreSQL los cuenta para la base de datos de pruebas, y el resumen imprime ese
conteo); el resultado que promete el escenario (un ganador, un saldo exacto, ninguna dispersión en dos lotes, un
efecto por clave); y que las invariantes de la organización (ADR 115) se siguen cumpliendo. El resumen imprime,
por escenario, sus hilos, operaciones y rondas.

## Consecuencias

- Las pruebas de concurrencia muestran que el defecto no apareció en las corridas hechas, no que sea imposible.
- Más rondas encuentran más: el tamaño largo corre más de ellas (ADR 129).
