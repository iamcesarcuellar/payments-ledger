# 269. Qué se hace cuando la base de datos vuelve atrás

[English](../../adr/0269-after-the-database-goes-back.md) <!-- source: sha256 09cca8a8abaf7dde -->

- Estado: aceptada; modifica [ADR 250](0250-the-copies-and-the-goals-of-a-recovery.md)
- Fecha: 7 de diciembre de 2026

## Contexto

Una base de datos restaurada a un momento anterior deja a Kafka por delante de ella, y el ADR 250 dejó abierto qué
hacer entonces. Puesto en práctica en la pila de la prueba de carga, esto es lo que pasa:

- **A los consumidores les faltan eventos**: los que habían tomado de Kafka después de la copia, cuyos efectos se
  fueron con la base de datos. Sus offsets, que guarda Kafka, están más allá de ellos.
- **Kafka conserva los eventos de lo que el libro mayor perdió**, que una reconstrucción por relectura (ADR 78)
  aplicaría.
- **Otros conservan lo que hicieron**: el riel, lo que liquidó; el banco, lo que se le pidió pagar;
  y los receptores de los webhooks, lo que se les dijo.

La bandeja de salida no puede decirlo todo otra vez: conserva un evento durante una semana
después de que se publica (ADR 70).

## Opciones consideradas

1. Un procedimiento con lo que hay: los eventos que perdió el libro mayor, marcados como aplicados
   en las bandejas de entrada, y los consumidores movidos hacia atrás en Kafka.
2. Reconstruir las proyecciones por relectura: las marcas se van con la bandeja de entrada que una reconstrucción
   vacía, así que trae de vuelta los movimientos de lo que el libro mayor perdió.
3. Los eventos perdidos, anotados fuera de lo que vacía una reconstrucción, en una tabla que lee cada bandeja de
   entrada.
4. Consumidores que le preguntan al libro mayor, por cada evento, si todavía es suyo, antes de aplicarlo.

## Decisión

La opción 1, escrita como [un procedimiento](../operations/restore.md) y puesta en práctica por un comando
(`make chaos-restore`). Le pone carga al producto, toma una copia de la base de datos a mitad de la carga,
vuelve a ella, envía otra vez lo que los programas cliente habían enviado, y aplica el procedimiento.
Falla cuando ninguna invariante nota lo que falta, cuando una transferencia no ha vuelto, o cuando
el procedimiento deja algo que no concuerda. Termina con la reconstrucción que no se debe hacer,
para mostrar por qué.

## Consecuencias

- Después de una restauración, las invariantes dicen que falta algo (`projection-matches-ledger`),
  y hay una forma de repararlo que se probó, aunque solo una vez, a pequeña escala y en un portátil.
- **Ninguna reconstrucción por relectura después de una restauración**: eso sigue siendo un límite.
  La opción 3 es la que lo levantaría, y toca cada consumidor y la reconstrucción.
- **Al banco se le puede pedir lo mismo dos veces.** Un lote que el libro mayor perdió se corta otra vez
  con otro nombre, así que el procedimiento no deja que los lotes vayan al banco hasta que alguien haya comparado.
  Nada en el producto lo hace por sí solo.
- Un webhook se puede recibir otra vez, con el identificador del mismo evento, como en cualquier otro momento.
