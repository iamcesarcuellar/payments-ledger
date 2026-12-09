# 78. Los tópicos de hechos nunca vencen, y las proyecciones se reconstruyen leyéndolos otra vez

[English](../../adr/0078-fact-topics-never-expire-projections-rebuilt-by-replay.md) <!-- source: sha256 262cab1976b9c368 -->

- Estado: aceptada; modificada por [ADR 108](0108-the-seal-as-an-event.md)
- Fecha: 27 de noviembre de 2026

## Contexto

Una proyección son datos derivados: un error en ella, o una proyección nueva, se debe corregir o construir a partir de
los hechos mismos. El bróker no crea ningún tópico por sí solo (`auto.create.topics.enable` está apagado), así que los
tópicos los declara el código.

## Opciones consideradas

1. Hacer vencer los tópicos después de algunos días y reconstruir las proyecciones a partir de las tablas del libro
   mayor.
2. Compactar los tópicos por clave.
3. Guardar para siempre los tópicos de hechos, y reconstruir una proyección leyendo su tópico desde el principio.

## Decisión

La opción 3. El publicador declara los tópicos de hechos antes de publicar (seis particiones, una réplica en la pila
local, `min.insync.replicas` según la configuración) con `retention.ms` y `retention.bytes` en -1 y
`cleanup.policy=delete`: nada se borra por tiempo ni por tamaño, y la compactación descartaría todos los eventos de una
cuenta menos el último. El worker declara sus tópicos de reintentos (se guardan una semana) y sus tópicos de fallidos
(se guardan para siempre). La reconstrucción de la proyección de movimientos (`make projection-rebuild`, ADR 83) corre
en el hilo propio de su consumidor una vez que este tiene todas las particiones: confirma el principio del tópico, luego
borra la proyección y olvida su bandeja de entrada en una sola transacción, y luego lee el tópico otra vez; la
proyección aparece como en reconstrucción hasta que el consumidor llega a los offsets finales que tenía el tópico cuando
volvió atrás, que se guardan en el estado de la proyección para que un reinicio siga con ellos. Mientras tanto, las
respuestas siguen llegando, y dicen que la proyección se está reconstruyendo y qué tan al día está (ADR 79).

## Consecuencias

- Una proyección se puede borrar y reconstruir en cualquier momento, con el mismo resultado (su huella, ADR 79).
- Lo que cuesta: el disco crece con cada hecho, para siempre (cerca de un mensaje de 0,5 a 1 KB por movimiento, cambio
  de reserva o paso, en cada réplica), y una reconstrucción lo lee todo; durante una reconstrucción, la proyección
  muestra solo una parte del pasado.
- Una reconstrucción necesita todas las particiones en un solo worker; con varios workers, espera hasta que uno las
  tenga todas.
