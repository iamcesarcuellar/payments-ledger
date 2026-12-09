# 140. Los eventos dicen «adjustment» antes de que se congelen sus contratos

[English](../../adr/0140-the-events-say-adjustment.md) <!-- source: sha256 6199bbfdbcce7d40 -->

- Estado: aceptada; modifica [ADR 80](0080-event-schemas-in-the-repository.md) y [ADR 114](0114-the-names-of-the-api.md)
- Fecha: 1 de diciembre de 2026

## Contexto

El ADR 114 le dio a la API una sola palabra para los asientos de ajuste de la conciliación, «adjustment», y dejó como
estaba el campo `resolutionId` de los eventos porque un evento lo llevaba. Los eventos de la conciliación todavía
llamaban `resolutionId` a un ajuste, y una diferencia cerrada llamaba `cancelledResolutionId` a la propuesta que
canceló, mientras que sus tipos, la API, el panel y la guía decían «adjustment». Los contratos de la API y de los
eventos están a punto de comprobarse contra lo publicado: una vez que lo estén, cambiarle el nombre a un campo de la
versión 1 sería un cambio incompatible y necesitaría una versión 2. Nadie consume todavía los eventos fuera de este
repositorio. Una pila local puede tener eventos escritos con los nombres anteriores, en su tópico y en su bandeja de
salida, y la regla de los eventos de las invariantes lee la bandeja de salida por esos nombres de campo.

Otros dos nombres llevan la palabra anterior o una más vieja y están escritos donde no pueden cambiar: el tipo de origen
`reconciliation_resolution`, dentro de los asientos sellados y sus huellas, y los códigos de permiso `keys.view`,
`keys.manage` y `events.view`, dentro de los alcances de los tokens de API.

## Opciones consideradas

1. Conservar `resolutionId` en la versión 1 para siempre, y explicarlo en el catálogo.
2. Cambiar ahora el nombre de los campos, en la versión 1, antes de que se congelen los contratos; los lectores aceptan
   los dos nombres.
3. Publicar la versión 2 de los cinco tipos con los nombres nuevos, al lado de la versión 1.

## Decisión

Opción 2. En los cuerpos de `reconciliation_difference.closed` y de los cuatro tipos `reconciliation_adjustment`,
`resolutionId` pasa a ser `adjustmentId` y `cancelledResolutionId` pasa a ser `cancelledAdjustmentId`: en el
productor, en el esquema de la versión 1 y en el catálogo. Los lectores de este repositorio aceptan los dos nombres: la
regla de los eventos cuenta un evento con cualquiera de los dos (los campos de los hechos en la bandeja de salida
aceptan un nombre y el anterior, y se toma el primero presente), y el consumidor de los webhooks nunca lee el cuerpo:
lo reenvía tal como se escribió. La opción 3 publicaría una segunda versión de tipos que nadie ha consumido, para
conservar un nombre que nunca estuvo en una versión publicada.

El tipo de origen `reconciliation_resolution` y los tres códigos de permiso se quedan; la guía y el catálogo dicen por
qué, en una línea cada uno.

## Consecuencias

- Una sola palabra para un ajuste en la API, el panel, los eventos y sus esquemas, desde la primera versión publicada.
- Los eventos que escribió una pila local antes del cambio de nombre siguen los nombres anteriores y no pasan la
  validación contra el esquema de la versión 1 tal como es ahora; la regla de los eventos los sigue contando y los
  webhooks los siguen entregando.
- De aquí en adelante, las comprobaciones de los contratos (ADR 142) tratan como incompatible cualquier cambio de nombre
  de un campo publicado.
