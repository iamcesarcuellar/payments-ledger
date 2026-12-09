# 270. Un consumidor que muere cede sus particiones a los 15 segundos

[English](../../adr/0270-a-consumer-that-dies-gives-up-its-partitions-after-15-seconds.md) <!-- source: sha256 fd43e02eeb70a66b -->

- Estado: aceptada; modifica [ADR 76](0076-consumers-with-an-inbox-and-manual-commits.md)
- Fecha: 7 de diciembre de 2026

## Contexto

El experimento que mata el worker (ADR 266) encontró que el worker corría otra vez cinco segundos después de que lo
mataran, y que sus eventos esperaron cuarenta y siete. Un consumidor que se detiene de forma ordenada le avisa a su
grupo que se va; uno al que matan no lo hace, y el grupo le guarda sus particiones hasta que vence su sesión:
45 segundos, el valor por defecto de Kafka. El worker que volvió es un miembro nuevo, y espera eso como cualquier
otro. El objetivo de la entrega de los eventos les da treinta (`event-delivery`, ADR 209).

## Opciones consideradas

1. Dejarlo así: una muerte en 28 días gasta poco del presupuesto de errores del objetivo.
2. Una sesión más corta: un worker que solo perdiera el contacto durante ese tiempo perdería sus particiones
   sin haber muerto.
3. Membresía estática: un worker que vuelve con el mismo nombre toma sus particiones de inmediato. Cada réplica
   necesitaría un nombre que sobreviva a su pod, y un Deployment no lo da.

## Decisión

La opción 2: sesiones de 15 segundos (`session.timeout.ms`), con los latidos que Kafka envía por defecto cada tres
segundos: el grupo da por muerto a un consumidor cuando le faltan cinco de ellos. La pausa más larga que vio la carga
en el recolector de basura de un worker es una centésima de eso.

## Consecuencias

- Los eventos de un worker al que matan esperan unos 15 segundos, o lo que tarde en volver, si eso es más.
- Un worker sin contacto con Kafka durante más de 15 segundos pierde sus particiones, y las toma otra vez cuando
  vuelve: sus eventos se leen otra vez desde su última confirmación, y la bandeja de entrada deja por fuera los que
  ya había aplicado.
