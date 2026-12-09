# 127. El punto de falla de las pruebas: una conexión cortada en un paso elegido

[English](../../adr/0127-the-tests-point-of-failure.md) <!-- source: sha256 ff0bbf344c9706df -->

- Estado: aceptada
- Fecha: 28 de noviembre de 2026

## Contexto

Un proceso que muere en medio de una escritura no debe dejar nada a medias. Para mostrarlo, una prueba debe detener
una escritura en un punto preciso, una y otra vez, sin matar la JVM que corre las pruebas.

## Opciones consideradas

1. Matar el proceso de un servicio bajo carga y mirar el resultado.
2. Solo dentro de la aplicación de pruebas, cortar la conexión a la base de datos de una solicitud elegida
   en un paso elegido.

## Decisión

La opción 2. La aplicación de pruebas envuelve sus conexiones con un proxy que cuenta las sentencias y la
confirmación de cada solicitud que lo pide con el encabezado `Test-Fault-Step`. En ese paso, la propia conexión de
la prueba termina el proceso servidor de la solicitud (`pg_terminate_backend`), así que la sentencia o la
confirmación falla como fallaría si el proceso hubiera muerto ahí. El producto no lleva ninguna parte de esto: el
proxy y el encabezado existen solo en el módulo de pruebas.

## Consecuencias

- Una prueba puede recorrer cada paso de una escritura y comprobar, después de cada conexión cortada, que la
  escritura está completa o ausente, que un reintento con la misma clave la termina una vez, y que las invariantes
  se cumplen.
- Lo que no muestra: un proceso al que matan fuera de una llamada a la base de datos (una solicitud ya confirmada
  cuya respuesta se pierde la muestran, en cambio, las pruebas de la respuesta perdida), y el lado del sistema
  operativo de una caída.
