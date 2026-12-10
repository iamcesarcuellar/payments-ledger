# Se detuvo un carril de la bandeja de salida

[English](../../../operations/runbooks/outbox-lane-stopped.md) <!-- source: sha256 55f5362c09345538 -->

Para quien opera el producto: qué significa la alerta de abajo, cómo confirmarla, qué hacer y cómo saber que ya pasó.

Alertas: `OutboxLaneStopped`

Gravedad: critical.

## Qué significa

El publicador publica la bandeja de salida en ocho carriles: cada evento de una clave cae en el mismo carril, y un solo
publicador a la vez publica un carril, el evento más antiguo primero
([ADR 74](../../adr/0074-the-relay-keeps-the-order-of-each-key.md)).
Cuando Kafka rechaza un evento de forma definitiva (`RecordTooLargeException`, `RecordBatchTooLargeException`,
`InvalidRecordException` o `SerializationException`), el publicador detiene ese carril en el evento:
`common.outbox_lanes` guarda cuándo, qué evento y por qué, y el publicador registra la detención una vez, como un error
([ADR 137](../../adr/0137-a-lane-stops-at-an-event-refused-for-good.md)). La alerta se dispara cuando un carril lleva
un minuto detenido.

Hasta que se levante la detención:

- Los otros siete carriles siguen. El evento rechazado y los eventos que vienen después de él en su carril esperan en
  la bandeja de salida, sin publicar: ninguno se pierde y ninguno se salta.
- Los consumidores no ven el evento rechazado, y de los eventos que vienen después de él ven como mucho los que se
  enviaron antes de que el carril se detuviera: la proyección de movimientos, los webhooks y el lado del libro mayor en
  la conciliación se detienen, para las claves de ese carril.
- El evento más antiguo de la bandeja de salida sigue envejeciendo, y [el objetivo de la acumulación](event-backlog.md)
  consume presupuesto.

Los errores que pueden ser pasajeros (los que admiten reintento, los de tiempo límite) y los errores de todo
un tópico o de toda una conexión (la autorización, un tópico desconocido) no detienen un carril: también frenan todos
los eventos posteriores.

## Cómo confirmarlo

1. En Explore, con Prometheus, cuántos carriles están detenidos y lo que espera en la bandeja de salida:

   ```
   max(ledger_events_outbox_lanes_stopped)
   max(ledger_events_outbox_pending)
   max(ledger_events_outbox_oldest_age_seconds)
   ```

2. El error del publicador nombra el evento, su carril y el motivo. En Explore, con Loki,
   `{service_name="ledger-api"} |= "for good"`; o desde el contenedor de la API:

   ```sh
   docker compose logs api | grep "for good"
   ```

3. Grafana en <http://127.0.0.1:8703>, carpeta Payments ledger: Events. La pantalla Salud del sistema del panel
   (<http://127.0.0.1:8701/health>) muestra cómo envejece el evento más antiguo de la bandeja de salida.

## Qué hacer

1. Lee la clase del rechazo en la línea del registro; el mensaje de error de Kafka está en
   `common.outbox_lanes.stopped_reason`.
2. Corrige primero la causa.
   - **Un mensaje demasiado grande** (`RecordTooLargeException`, `RecordBatchTooLargeException`): el evento es más
     grande de lo que aceptan el productor del publicador, el bróker o el tópico del evento. El productor envía
     mensajes de hasta 1 MB. El bróker acepta hasta su `message.max.bytes`, el valor por defecto de Kafka salvo que sus
     parámetros digan otra cosa; un tópico, hasta su propio `max.message.bytes` cuando sobrescribe el del bróker. Los
     parámetros que sobrescribe cada tópico, leídos con la herramienta del propio Kafka con un heap pequeño (comparte
     el contenedor del bróker y su límite de memoria):

     ```sh
     docker compose exec --env KAFKA_HEAP_OPTS=-Xmx128m kafka /opt/kafka/bin/kafka-configs.sh \
       --bootstrap-server localhost:9092 --entity-type topics --describe
     ```

     Si el límite de un tópico es menor que el del productor, se sube a 1.048.588 bytes, por encima del 1 MB del
     productor:

     ```sh
     docker compose exec --env KAFKA_HEAP_OPTS=-Xmx128m kafka /opt/kafka/bin/kafka-configs.sh \
       --bootstrap-server localhost:9092 --entity-type topics --entity-name <topic> \
       --alter --add-config max.message.bytes=1048588
     ```

     Si el límite de un bróker es menor que el del productor, se sube en los parámetros del bróker. Si ningún límite es
     menor que el del productor, el evento mismo es demasiado grande: el producto escribió un evento que no debía, un
     defecto que se corrige en el código y se despliega antes de levantar la detención.
   - **Un mensaje no válido o un error de serialización** (`InvalidRecordException`, `SerializationException`): un
     mensaje que Kafka nunca va a aceptar; corrige primero su causa.
3. Levanta la detención con la sentencia que describe el
   [ADR 137](../../adr/0137-a-lane-stops-at-an-event-refused-for-good.md): las tres columnas del carril detenido de
   vuelta a NULL. Toma el carril y el evento de la línea del registro, abre psql en el contenedor de la base de datos y
   ejecútala:

   ```sh
   docker compose exec postgres psql --username=ledger --dbname=ledger
   ```

   ```sql
   UPDATE common.outbox_lanes
   SET stopped_at = NULL, stopped_by_event = NULL, stopped_reason = NULL
   WHERE lane = <lane> AND stopped_by_event = '<event id>';
   ```

   Responde `UPDATE 1`. `UPDATE 0` quiere decir que el carril ya no está detenido en ese evento: lee otra vez el
   registro antes de cualquier otra cosa.
4. El publicador toma el carril en una ronda posterior y lo publica desde el evento rechazado, en orden.

## Cómo saber que ya pasó

- `max(ledger_events_outbox_lanes_stopped)` es 0, y la alerta se resuelve en la siguiente evaluación de Prometheus.
- El publicador no registra ninguna detención nueva. Una detención nueva en el mismo evento quiere decir que la causa
  sigue ahí.
- Lo que espera en la bandeja de salida baja, y su evento más antiguo tiene menos de 30 segundos: la pantalla Salud del
  sistema muestra la bandeja de salida en estado Bien, y el atraso de cada consumidor bajando.
- Cuando se han puesto al día, `make invariants` termina sin error.

## Qué no hacer

- No levantes la detención antes de corregir la causa: el publicador envía otra vez el carril, Kafka rechaza otra vez
  el mismo evento, y eventos posteriores de la misma clave, enviados en esa ronda, pueden llegar al tópico antes que él
  ([ADR 87](../../adr/0087-the-relays-producer-never-gives-up-a-send-a-round-waits-for.md)).
- No borres el evento rechazado, no lo marques como publicado ni lo cambies: un hecho se perdería para cada consumidor,
  y las proyecciones ya no coincidirían con el libro mayor.
- No cambies nada más con SQL: la sentencia de arriba, para ese carril y ese evento, es el único cambio.
- No borres ni vuelvas a crear un tópico, y no apagues la alerta mientras un carril esté detenido.
