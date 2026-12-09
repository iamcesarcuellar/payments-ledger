# 108. Cada sello sale como un evento, con su organización como clave, en un tópico que nunca vence

[English](../../adr/0108-the-seal-as-an-event.md) <!-- source: sha256 63af0682610fb40b -->

- Estado: aceptada; modifica [ADR 71](0071-event-catalogue-topics-and-keys.md) y [ADR 78](0078-fact-topics-never-expire-projections-rebuilt-by-replay.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Quien controle la base de datos puede reescribir entera una cadena de huellas que solo se guarda en ella. Una copia de
la última huella fuera de la base de datos es lo que hace visible esa reescritura.

## Opciones consideradas

1. Nada fuera de la base de datos.
2. Una firma o una marca de tiempo de un tercero.
3. El sello como un evento de la bandeja de salida, en un tópico propio que nunca vence.

## Decisión

La opción 3. Cada sello escribe `seal.created`, versión 1, a través de la bandeja de salida en la transacción que lo
hace (ADR 70), en `ledger.seals.v1` (3 particiones; nunca vence, como todo tópico de hechos, ADR 78), con la
organización como clave: la única clave que no es una cuenta, para que los sellos de una organización queden en una
sola partición, en el orden de sus números. El cuerpo lleva el número, el número anterior, la versión del formato,
cuándo y quién, los conteos, el primer y el último asiento, los totales, `entriesSha256`, `previousSha256` y `sha256`.
Ningún consumidor de la pila lo lee y ningún webhook lo toma; su esquema está en docs/events.

## Consecuencias

- La última huella de cada cadena se guarda dos veces, en la base de datos y en Kafka; un sello, un evento.
- Lo que cuesta: una copia solo sirve si alguien la compara; la verificación de esta versión vuelve a calcular
  la cadena desde la base de datos y no lee el tópico.
