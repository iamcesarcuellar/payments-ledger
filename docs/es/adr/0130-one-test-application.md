# 130. Una sola aplicación de pruebas: la API y los trabajos del worker, con dobles en los puertos

[English](../../adr/0130-one-test-application.md) <!-- source: sha256 df328048a32234c3 -->

- Estado: aceptada
- Fecha: 28 de noviembre de 2026

## Contexto

Las pruebas manejan el producto a través de su API HTTP, necesitan que los trabajos del worker corran cuando una
prueba lo diga, y deben decidir qué responden el riel, el banco y Kafka, incluidas las respuestas lentas,
perdidas o repetidas.

## Opciones consideradas

1. Arrancar los tres servicios y Kafka para cada corrida.
2. Un contexto de Spring por corrida de pruebas, con la API y los trabajos del worker como beans, y dobles en los
   puertos.

## Decisión

La opción 2. El contexto arranca una vez por corrida, en un puerto libre, contra la base de datos de pruebas. Los
trabajos del worker están ahí, pero no corren según su horario: una prueba corre uno a mano (`Jobs`). El riel, el
banco y los archivos de liquidación son dobles en los propios puertos del libro mayor, con el guion que les da cada
prueba (liquidar, rechazar, responder tarde, perder la respuesta, responder dos veces); arman y leen sus archivos
con los propios lectores y escritores del producto. Las órdenes del riel llegan a la API como mensajes firmados,
como los envía el riel. Kafka se reemplaza por un emisor que le entrega cada evento de la bandeja de salida a los
propios procesadores y bandejas de entrada del worker. Las clases de aplicación de los servicios, los consumidores
de Kafka del worker y el simulador quedan por fuera.

## Consecuencias

- Cada respuesta del mundo exterior se puede producir cuando se pida, y una prueba ve la operación entera
  a través de la API.
- Lo que no muestra: los servicios como procesos separados, un Kafka real y la propia API del simulador. Eso se
  prueba después en contenedores reales (ADR 123).
