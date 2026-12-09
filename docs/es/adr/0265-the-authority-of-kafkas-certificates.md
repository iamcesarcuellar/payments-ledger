# 265. La autoridad de los certificados de Kafka, por configuración

[English](../../adr/0265-the-authority-of-kafkas-certificates.md) <!-- source: sha256 2839a57dfea1beea -->

- Estado: aceptada; modifica [ADR 238](0238-kafka-over-tls-with-a-user-by-configuration.md)
- Fecha: 7 de diciembre de 2026

## Contexto

Sobre TLS, los clientes de Kafka del producto comprobaban los certificados de los brókeres contra las
autoridades en las que confía el entorno de ejecución de Java (ADR 238), sin ningún valor para otra. Un operador
de Kubernetes como Strimzi firma los certificados de sus brókeres con una autoridad propia de ese clúster, en la
que nada confía hasta que se le dice.

## Opciones consideradas

1. Confiar en la autoridad del operador de Kubernetes dentro de las imágenes: la de cada clúster es
   distinta, y una imagen sería de un solo clúster.
2. Un almacén de confianza en un archivo, montado en los pods: un Secret, un volumen y un montaje que
   el chart no tiene.
3. El certificado de la autoridad, en PEM, como un valor: una variable de entorno, como cualquier otro parámetro.

## Decisión

La opción 3: `LEDGER_KAFKA_AUTHORITY`, vacía por defecto. Cuando tiene un certificado, cada cliente de Kafka del
servicio confía solo en esa autoridad para Kafka, y en ninguna otra; cuando está vacía, como antes.
Un valor que no es un certificado detiene el worker al arrancar; la API arranca, y su publicador no envía nada, y
dice por qué en su registro, hasta que el valor esté bien. El chart no cambia de forma: la variable llega por los
valores propios del entorno para la API y el worker.

## Consecuencias

- El producto entró por primera vez a un Kafka con TLS y un usuario: el de tres brókeres (ADR 262).
- Un certificado es público: es un parámetro, no un secreto. Una autoridad que se reemplaza es un cambio
  de ese valor, y un nuevo arranque de los servicios.
- El Kafka de la nube conserva sus propios certificados, firmados por una autoridad pública:
  no necesita ningún valor aquí.
