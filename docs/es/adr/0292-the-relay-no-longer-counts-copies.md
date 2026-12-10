# 292. El publicador ya no cuenta las copias que envía

[English](../../adr/0292-the-relay-no-longer-counts-copies.md) <!-- source: sha256 2386f83a5024c6b7 -->

- Estado: aceptada; modifica [ADR 74](0074-the-relay-keeps-the-order-of-each-key.md) y [ADR 84](0084-lock-order-with-events-and-webhooks.md)
- Fecha: 10 de diciembre de 2026

## Contexto

Antes de enviar una ronda, el publicador anotaba, en una transacción propia, la última posición del carril que iba a
enviar (`common.outbox_sent`); un evento sin publicar en esa marca o por debajo de ella contaba en
`ledger.events.outbox.republished` como una copia enviada otra vez
([ADR 74](0074-the-relay-keeps-the-order-of-each-key.md)).

La marca dice hasta dónde se envió un carril, no cuáles eventos se enviaron. Las posiciones se toman cuando un evento se
escribe y se vuelven visibles cuando su transacción se confirma, así que un evento puede confirmarse después de que otro
posterior de su carril ya se envió: nunca se había enviado, y el publicador lo contaba como copia. Ningún tablero, alerta
ni experimento leía el contador; los experimentos que muestran que cada evento tiene un solo efecto cuentan los
registros de los temas.

## Opciones consideradas

1. Contar las copias con exactitud: una columna en cada evento con las veces que se envió, escrita antes de cada envío.
2. Dejar la marca y decir en el catálogo que el contador cuenta de más.
3. Quitar el contador y, con él, la marca que el publicador escribía para él.

## Decisión

La opción 3. El publicador cuenta lo que Kafka confirmó (`ledger.events.outbox.published`) y ya no escribe
`common.outbox_sent`. La tabla se queda, sin que nadie la lea: la versión anterior la escribe mientras un cambio de
versión tiene las dos corriendo, y una migración no le quita una tabla a una versión que todavía corre
([ADR 227](0227-every-migration-leaves-the-version-before-working.md)). La opción 1 sumaría una escritura a cada evento
del camino del dinero por una cifra que nadie lee.

## Consecuencias

- Una escritura menos, en su propia transacción, antes de cada ronda del publicador.
- Una copia enviada otra vez sigue absorbida por las bandejas de entrada de los consumidores, y sigue apareciendo en los
  temas, donde los experimentos la cuentan.
- El catálogo de señales ya no lista el contador.
