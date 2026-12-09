# Los eventos llegan tarde a sus consumidores

[English](../../../operations/runbooks/event-delivery.md) <!-- source: sha256 e2b59e857d097830 -->

Para quien opera el producto: qué significan las alertas de abajo, cómo confirmarlas, qué hacer y cómo saber que ya
pasó.

Alertas: `EventDeliveryBudgetFastBurn`, `EventDeliveryBudgetSlowBurn`

Gravedad: critical para el consumo rápido, warning para el consumo lento.

## Qué significa

Cada hecho sale del libro mayor como un evento por la bandeja de salida: el publicador, en la API, lo publica en Kafka,
y tres consumidores del worker, `movements-projection`, `webhooks` y `reconciliation-movements`, aplican los eventos de
los tópicos que leen ([eventos](../../events/README.md)). El objetivo event-delivery juzga los eventos que un
consumidor aplicó fuera de una reconstrucción o de un reprocesamiento de su tópico de fallidos: el 99 % debe
aplicarse en los 30 segundos siguientes a la transacción que los registró, en 28 días ([objetivos](../objectives.md)).

- El consumo rápido se dispara cuando más del 14,4 % de los eventos aplicados en la última hora y en los últimos
  5 minutos llegaron con más de 30 segundos de demora.
- El consumo lento se dispara por encima del 6 %, en las últimas 6 horas y en los últimos 30 minutos.

[Alertas](../alerts.md#a-partir-de-los-objetivos) dice qué tan rápido gasta cada uno el presupuesto de 28 días.

Un evento cuenta cuando se aplica. Mientras Kafka o el worker no están disponibles, nada se aplica y aquí nada se
juzga; mientras tanto, lo ve [el objetivo de la acumulación](event-backlog.md). Cuando vuelven, los eventos que
esperaron se aplican tarde y consumen este presupuesto. Un evento que falla se reintenta después de 5 segundos, luego
de 20 y luego de un minuto: uno que llega a su tercer reintento llega tarde.

## Cómo confirmarlo

1. Abre Grafana en <http://127.0.0.1:8703>, carpeta Payments ledger: Ledger overview y luego Events.
2. En Explore, con Prometheus, el percentil 99 de la demora, por consumidor:

   ```
   histogram_quantile(0.99, sum by (le, consumer) (rate(ledger_events_delivery_delay_seconds_bucket[5m])))
   ```

   Lo que espera en la bandeja de salida, y la edad del más antiguo, en segundos:

   ```
   max(ledger_events_outbox_pending)
   max(ledger_events_outbox_oldest_age_seconds)
   ```

   Qué tan atrasado va cada consumidor, y sus eventos en espera de un reintento:

   ```
   max by (consumer) (ledger_events_consumer_lag)
   max by (consumer) (ledger_events_consumer_retrying)
   ```

3. `make events` muestra cada consumidor, el estado de la proyección de movimientos y los simulacros. La pantalla Salud
   del sistema del panel (<http://127.0.0.1:8701/health>) muestra la bandeja de salida y cada consumidor con su estado.
4. Los registros dicen cuándo Kafka no estuvo disponible y qué mensajes fallaron. En Explore, con Loki, para el
   publicador `{service_name="ledger-api"} |= "cannot publish the outbox"`, y para los consumidores
   `{service_name="ledger-worker"} |= "cannot consume now"` y
   `{service_name="ledger-worker"} |= "could not apply the record"`.

## Qué hacer

- **Un cambio de versión está en curso o acaba de quedar en firme**, en la forma azul-verde del clúster local
  (`make cluster-versions`): mientras dura, los workers de las dos versiones comparten los grupos de consumidores, y
  cada paso a la versión nueva mueve particiones. Una demora que sigue después de que terminó el cambio apunta al
  worker nuevo: [vuelve atrás a mano](../versions.md#volver-atrás-a-mano).
- **Kafka no está disponible**: `docker compose ps --all kafka` y `docker compose logs --since=15m kafka`; un bróker
  detenido vuelve a arrancar con `make up`. El publicador y los consumidores siguen por sí solos cuando responde: sus
  registros dicen «The relay publishes the outbox again» y «consumes again». Los eventos esperaron en la bandeja de
  salida, y ninguno se pierde.
- **El worker no está disponible**: `docker compose ps --all worker`; `make up` lo arranca, y cada consumidor sigue
  desde el último offset que confirmó.
- **Hay un simulacro encendido** (solo en la pila local y en el clúster local): `make events` lo lista, y
  `make drill-off CONSUMER=<consumer>` lo apaga; en el clúster, los dos llevan `ON=cluster`.
- **Hay mensajes que fallan y se reintentan**: la línea del registro dice por qué; una base de datos que no responde
  es una causa. Cuando la causa desaparece, los reintentos que todavía faltan los aplican; uno que falla en su tercer
  reintento va al tópico de fallidos.
- **Se detuvo un carril de la bandeja de salida**:
  [Se detuvo un carril de la bandeja de salida](outbox-lane-stopped.md).
- **Hay eventos esperando en un tópico de fallidos**: [Un consumidor rechaza eventos](consumer-refusing-events.md).

## Cómo saber que ya pasó

- El percentil 99 de la demora de cada consumidor vuelve a estar por debajo de 30 segundos.
- El evento más antiguo de la bandeja de salida tiene menos de 30 segundos y el atraso de cada consumidor está cerca de
  cero; la pantalla Salud del sistema muestra la bandeja de salida y los consumidores en estado Bien.
- El consumo rápido se resuelve cuando los eventos que llegaron tarde en la puesta al día salen de su ventana de
  5 minutos o bajan de su umbral; el consumo lento, cuando lo hacen en su ventana de 30 minutos. En Explore, con Loki,
  `{service_name="alert-receiver"} |= "EventDeliveryBudget"` muestra la resolución.

## Qué no hacer

- No muevas los offsets de un grupo de consumidores, no te saltes eventos ni borres un tópico para recuperar el atraso:
  un evento saltado es un hecho que su consumidor no aplica.
- No reconstruyas la proyección de movimientos para recuperar el atraso: una reconstrucción lee otra vez su tópico
  desde el principio, y el consumidor se atrasa todavía más.
- No levantes la detención de un carril antes de corregir su causa.
- No dejes un simulacro encendido cuando no estás haciendo un simulacro, y no apagues la alerta.
