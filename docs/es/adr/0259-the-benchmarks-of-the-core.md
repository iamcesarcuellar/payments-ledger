# 259. Los benchmarks del núcleo

[English](../../adr/0259-the-benchmarks-of-the-core.md) <!-- source: sha256 3ee5dddf94547038 -->

- Estado: aceptada; modifica [ADR 148](0148-static-analysis-every-warning-is-an-error.md); modificada por
  [ADR 275](0275-the-code-analysis-compiles-the-java-it-reads.md)
- Fecha: 7 de diciembre de 2026

## Contexto

La mayor parte de lo que cuesta una operación que mueve dinero está fuera del proceso: la red, la base de
datos y su disco, Kafka. Lo que está dentro corre de todos modos en cada solicitud, y un cambio que hiciera diez
veces más costoso uno de esos pasos pasaría todas las pruebas.

## Opciones consideradas

1. Benchmarks de operaciones completas, con la base de datos incluida: esas ya las mide la carga,
   de punta a punta.
2. Benchmarks de los pasos que se quedan en el proceso y que la carga más repite.
3. Benchmarks de todo lo que se puede llamar.

## Decisión

La opción 2, en un módulo propio, `backend/benchmarks`, que solo compilan `make benchmarks` y `make lint`, y que
ninguna imagen lleva:

| Qué | Con qué frecuencia | Por qué ese |
| --- | --- | --- |
| La huella de un token de API | cada solicitud | cada solicitud la paga |
| La huella de una escritura | cada escritura con una clave | lee y ordena todo el cuerpo |
| Un identificador nuevo, con un hilo y con ocho | cada asiento y cada evento | cada hilo le pide a la misma fuente de aleatoriedad |
| El evento de un movimiento, escrito y leído | escrito, dos veces por cada transferencia; leído, una vez por cada consumidor | todo el JSON del camino de los eventos |
| Los cargos de un pago | cada pago | la aritmética del dinero del producto |
| Los cargos de un pago que no los cubre | rara vez | busca la comisión que cabe |
| La firma de un mensaje del riel, y su XML | dos veces por cada pago entrante | criptografía y XML |
| La huella con la que se sella un asiento | cada asiento, y otra vez cuando se verifica | el sello del libro mayor |

- Cada uno es el tiempo medio de una llamada, con el error de JMH (la mitad de un intervalo de confianza
  del 99,9 %) y la memoria que asigna una llamada: tres procesos, cada uno con cinco segundos de calentamiento y
  cinco mediciones de un segundo, en JVM con las opciones y el heap de los servicios, dentro del contenedor de las
  pruebas y sus 3 GB.
- Un benchmark de algo que no es público vive en el paquete de lo que mide: el producto no abre nada para él.

## Consecuencias

- JMH llega a la máquina de quien desarrolla y al lint del CI, nunca a una imagen. El lint juzga los benchmarks
  como juzga el resto del código; el código que JMH escribe para medirlos, que no es de este proyecto, lo deja por
  fuera.
- Las cifras son las del portátil: dicen cómo se comparan los pasos, y cómo cambia uno con el código,
  no qué tan rápida sería otra máquina.
- Nada falla por ellas: un umbral fallaría en los malos minutos de la máquina.
