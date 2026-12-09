# 238. Kafka por TLS y con un usuario, según la configuración

[English](../../adr/0238-kafka-over-tls-with-a-user-by-configuration.md) <!-- source: sha256 fe33b199a25bd286 -->

- Estado: aceptada; modifica [ADR 190](0190-the-charts-shape-and-what-it-leaves-outside.md); modificada por
  [ADR 265](0265-the-authority-of-kafkas-certificates.md)
- Fecha: 6 de diciembre de 2026

## Contexto

El publicador de la API y los consumidores del worker recibían dónde está Kafka y nada más: cada cliente de Kafka se
conectaba sin cifrar y sin usuario, ya que el bróker de las pilas locales escucha en una red propia. Un Kafka
administrado cifra por defecto lo que le envían sus clientes y les pregunta quiénes son, así que el producto no habría
podido llegar a uno como se debe.

## Opciones consideradas

1. Dejarlo así: habría que abrir un Kafka administrado sin cifrar.
2. Solo TLS, con la red como única cerradura.
3. TLS con un usuario y una contraseña para cada servicio (SASL con SCRAM-SHA-512).
4. Las identidades propias de la nube como usuarios de Kafka, a través de una librería de la nube dentro de los
   servicios.
5. Cualquier parámetro de los clientes de Kafka, pasado tal cual desde el entorno.

## Decisión

La opción 3, encendida por configuración: `LEDGER_KAFKA_PROTOCOL` (`PLAINTEXT`, el valor por defecto, o `SASL_SSL`),
`LEDGER_KAFKA_USER` y `LEDGER_KAFKA_PASSWORD`. Todos los clientes de Kafka del producto los toman: el productor del
publicador y el cliente que declara sus tópicos, los consumidores, el productor que reenvía a los tópicos de
reintentos, el del atraso y el de la comprobación de salud. `SASL_SSL` sin su usuario o su contraseña detiene el
servicio al arrancar. El chart los fija a partir de `kafka.protocol` y de un Secret para cada uno de los dos servicios;
por defecto genera lo mismo que generaba antes.

## Consecuencias

- No cambia nada en las pilas locales, en las pruebas ni en el clúster local.
- Los certificados de los brókeres se comprueban contra las autoridades en las que confía el runtime de Java. Un Kafka
  cuyos certificados firme una autoridad propia también necesitaría esa autoridad, y todavía no hay un valor para ella.
- No se ha probado ningún bróker que pida TLS y un usuario: las pruebas muestran que los propios clientes de Kafka
  arrancan con estos parámetros, no que se conecten.
- Una librería de una nube dentro de los servicios quedó por fuera (opción 4): el producto dependería de una sola nube,
  y de todos modos ninguna contraseña saldría de su Secret.
