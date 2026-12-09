# Alertas

[English](../../operations/alerts.md) <!-- source: sha256 99144e798060a8e9 -->

Lo que se dispara cuando el producto necesita a una persona, y cómo le llega una notificación: para quien lo opera.

Las alertas del producto son reglas de Prometheus, en
[deploy/observability/rules/alerts.yaml](../../../deploy/observability/rules/alerts.yaml) (ADR 212). Diez vienen de los
[objetivos](objectives.md): el presupuesto de errores de cada uno, que se consume rápido o despacio. Seis nombran una
causa que el producto ya mide. Cada una lleva su gravedad, lo que significa en una frase y la dirección de su guía de
respuesta, que dice qué significa la alerta, cómo confirmarla, qué hacer, cómo saber que ya pasó y qué no hacer. Las
pruebas fallan ante una alerta sin guía de respuesta, ante una guía de respuesta sin alerta, y ante una guía de
respuesta que nombra un target que el Makefile no tiene.

Prometheus las evalúa en el contenedor de observabilidad, que arranca `make obs-up` y que el clúster local corre solo
cuando se le pide ([el clúster local](cluster.md#la-observabilidad-en-el-clúster)). Con él apagado, nada las evalúa; la pantalla
Salud del sistema del panel y las operaciones `make events`, `make seals` y `make invariants` funcionan como antes. Las
notificaciones van solo a un [receptor de prueba local](#cómo-viajan-las-notificaciones) en esta máquina: a ninguna persona
se le avisa.

## Las alertas

| Alerta | Gravedad | Qué significa | Guía de respuesta |
| --- | --- | --- | --- |
| `MoneyAvailabilityBudgetFastBurn` | critical | Las operaciones que mueven dinero terminan en errores del servidor a un ritmo que gastaría el presupuesto de 28 días en menos de dos días. | [Las operaciones que mueven dinero fallan](runbooks/money-availability.md) |
| `MoneyAvailabilityBudgetSlowBurn` | warning | Las operaciones que mueven dinero terminan en errores del servidor con una frecuencia que gastaría el presupuesto de 28 días en menos de cinco días. | [Las operaciones que mueven dinero fallan](runbooks/money-availability.md) |
| `MoneyLatencyBudgetFastBurn` | critical | Las operaciones que mueven dinero tardan más de medio segundo con una frecuencia que gastaría el presupuesto de 28 días en menos de dos días. | [Las operaciones que mueven dinero están lentas](runbooks/money-latency.md) |
| `MoneyLatencyBudgetSlowBurn` | warning | Las operaciones que mueven dinero tardan más de medio segundo con una frecuencia que gastaría el presupuesto de 28 días en menos de cinco días. | [Las operaciones que mueven dinero están lentas](runbooks/money-latency.md) |
| `EventDeliveryBudgetFastBurn` | critical | Los eventos tardan más de 30 segundos en llegar a sus consumidores con una frecuencia que gastaría el presupuesto de 28 días en menos de dos días. | [Los eventos llegan tarde a sus consumidores](runbooks/event-delivery.md) |
| `EventDeliveryBudgetSlowBurn` | warning | Los eventos tardan más de 30 segundos en llegar a sus consumidores con una frecuencia que gastaría el presupuesto de 28 días en menos de cinco días. | [Los eventos llegan tarde a sus consumidores](runbooks/event-delivery.md) |
| `EventBacklogBudgetFastBurn` | critical | La bandeja de salida o un consumidor se atrasa durante tanto tiempo que gastaría el presupuesto de 28 días en menos de dos días. | [La bandeja de salida o un consumidor se atrasa](runbooks/event-backlog.md) |
| `EventBacklogBudgetSlowBurn` | warning | La bandeja de salida o un consumidor se atrasa durante tanto tiempo que gastaría el presupuesto de 28 días en menos de cinco días. | [La bandeja de salida o un consumidor se atrasa](runbooks/event-backlog.md) |
| `BackgroundWorkBudgetFastBurn` | critical | Un trabajo de fondo va atrasado o una invariante no se cumple durante tanto tiempo que gastaría el presupuesto de 28 días en menos de dos días. | [Un trabajo de fondo se retrasa, o una invariante no se cumple](runbooks/background-work.md) |
| `BackgroundWorkBudgetSlowBurn` | warning | Un trabajo de fondo va atrasado o una invariante no se cumple durante tanto tiempo que gastaría el presupuesto de 28 días en menos de cinco días. | [Un trabajo de fondo se retrasa, o una invariante no se cumple](runbooks/background-work.md) |
| `OutboxLaneStopped` | critical | Un carril de la bandeja de salida se detuvo en un evento que Kafka rechazó de forma definitiva, y los eventos que vienen después esperan. | [Se detuvo un carril de la bandeja de salida](runbooks/outbox-lane-stopped.md) |
| `ConsumerRefusingEvents` | warning | Un consumidor no pudo aplicar algunos eventos después de todos los reintentos, y esos eventos esperan en su tópico de fallidos. | [Un consumidor rechaza eventos](runbooks/consumer-refusing-events.md) |
| `DatabaseConnectionsExhausted` | critical | Las solicitudes de un servicio esperan una conexión a la base de datos, porque todas las conexiones de su pool están ocupadas. | [Un servicio espera conexiones a la base de datos](runbooks/database-connections-exhausted.md) |
| `InvariantFailing` | critical | Una regla que el libro mayor siempre debe cumplir no se cumple en al menos una organización. | [Una invariante no se cumple](runbooks/invariant-failing.md) |
| `SealsNotAdvancing` | warning | Los asientos esperan su sello más tiempo del que permite la salud del sistema, o el sellado no se mide. | [Los sellos no avanzan](runbooks/seals-not-advancing.md) |
| `ReconciliationNotRunning` | warning | Los archivos de liquidación del riel no se leen ni se concilian a tiempo, o la conciliación no se mide. | [La conciliación no se ejecuta](runbooks/reconciliation-not-running.md) |

En la forma azul-verde del clúster local, los mismos indicadores deciden cada cambio de versión, con el umbral del
consumo rápido ([cambios de versión](versions.md)): una alerta que se dispara poco después de que un cambio haya
quedado en firme apunta primero a la versión nueva, y cada guía de respuesta de un objetivo dice cuándo
[volver atrás a mano](versions.md#volver-atrás-a-mano).

## Cómo se construyen

### A partir de los objetivos

Cada objetivo apunta a una proporción de eventos buenos en 28 días: [objetivos](objectives.md#los-objetivos) da la
meta de cada uno, lo que juzga y cómo se calcula.

El presupuesto de errores es lo que deja la meta: el 0,1 % de las operaciones para money-availability, el 1 % para
money-latency. El ritmo de consumo es la proporción que falló en una ventana, dividida entre el presupuesto: en 1, el
presupuesto dura exactamente los 28 días. Cada objetivo tiene dos alertas, y cada una se juzga en una ventana larga y
en una corta:

| Consumo | Gravedad | Ritmo de consumo mayor que | Ventana larga | Ventana corta | A ese ritmo, el presupuesto se acaba en |
| --- | --- | --- | --- | --- | --- |
| Rápido | critical | 14,4 | 1 hora | 5 minutos | menos de dos días |
| Lento | warning | 6 | 6 horas | 30 minutos | menos de cinco días |

Una hora de consumo rápido gasta cerca del 2 % del presupuesto, y seis horas de consumo lento, cerca del 5 %. Las dos
ventanas deben estar por encima del umbral. La larga muestra que el consumo no es un pico pasajero; la corta deja que
la alerta termine minutos después de que termina la falla. Cada proporción suma lo que falló y lo que se juzgó en su
ventana, así que un minuto con mucha actividad pesa más que uno tranquilo
([windows/operating.yaml](../../../deploy/observability/windows/operating.yaml)). Un minuto que nadie midió no se juzga:
event-backlog y background-work leen la salud del sistema, que la API exporta solo mientras la telemetría está
encendida, y los objetivos del dinero no ven nada de una API caída. `slo:error_budget:remaining` dice cuánto queda de
cada presupuesto en los 28 días: 1, intacto; 0, gastado; por debajo de 0, gastado de más.

### A partir de una causa

| Alerta | Se dispara cuando | Después de |
| --- | --- | --- |
| `OutboxLaneStopped` | un carril de la bandeja de salida está detenido: `ledger_events_outbox_lanes_stopped` por encima de 0 | un minuto |
| `ConsumerRefusingEvents` | el tópico de fallidos de un consumidor tiene eventos aún sin reprocesar: `ledger_events_consumer_failed` por encima de 0 | un minuto |
| `DatabaseConnectionsExhausted` | las solicitudes de un servicio esperan una conexión: `hikaricp_connections_pending` por encima de 0 | un minuto |
| `InvariantFailing` | una regla no se cumple en alguna organización: `ledger_invariants_failing` por encima de 0 | de inmediato |
| `SealsNotAdvancing` | el trabajo `sealing` de la salud del sistema está en `bad` | un minuto |
| `ReconciliationNotRunning` | el trabajo `reconciliation-mailbox` de la salud del sistema está en `bad` | un minuto |

### Las mismas reglas en la operación y en el ensayo

Prometheus evalúa las reglas cada 15 segundos, y las dos series grabadas del presupuesto cada minuto
([prometheus.yaml](../../../deploy/observability/prometheus.yaml),
[windows/operating.yaml](../../../deploy/observability/windows/operating.yaml)), a partir de los mismos archivos en la
operación y en el ensayo de las alertas (ADR 213). Allí solo cambian dos cosas: las ventanas,
[windows/rehearsal.yaml](../../../deploy/observability/windows/rehearsal.yaml) en lugar de las de la operación, con las
mismas series grabadas en minutos en vez de horas (1 y 3 minutos para el consumo rápido, 2 y 6 para el lento, 30
minutos para el presupuesto); y los ritmos de los servicios de la pila de pruebas,
[rehearsal.env](../../../deploy/observability/rehearsal.env), que exportan cada 5 segundos y juzgan su salud con umbrales
más cortos. Así, una falla provocada durante un minuto o dos dispara sus alertas, y su fin deja que se resuelvan dentro
del ensayo.

## Cómo viajan las notificaciones

1. Prometheus, en el contenedor de observabilidad, le envía a Alertmanager cada alerta que se dispara, y otra vez cuando
   se resuelve.
2. Alertmanager ([alertmanager.yaml](../../../deploy/observability/alertmanager.yaml)), un contenedor a su lado que no
   publica ningún puerto, agrupa las alertas por nombre. Espera 10 segundos antes de la primera notificación de un
   grupo, 30 segundos antes de avisar qué cambió en un grupo, y repite cada 4 horas un grupo que sigue disparado. Envía
   cada notificación, tanto de alertas disparadas como resueltas, a un solo receptor: el receptor de prueba local
   (ADR 214).
3. El receptor de prueba local es el propio colector del contenedor de observabilidad, en
   `http://observability:8088/alerts` ([otelcol.yaml](../../../deploy/observability/otelcol.yaml)). Guarda cada
   notificación como un registro en Loki, con el nombre de servicio `alert-receiver`.

Nada más las recibe. Alertmanager guarda lo que envió solo en memoria: después de `make obs-down` y `make obs-up`, una
alerta que sigue disparada se vuelve a notificar.

### Cómo verlas en Grafana

Grafana está en <http://127.0.0.1:8703>, con los tableros en la carpeta Payments ledger
([observabilidad](observability.md)).

- **Las notificaciones**: Explore, Loki, `{service_name="alert-receiver"}`. Cada línea es una notificación tal como la
  envió Alertmanager, en JSON: su `status` (`firing` o `resolved`) y cada alerta con sus etiquetas (su nombre, su
  gravedad y las etiquetas de su expresión, como `consumer`, `service_name` o `invariant`), sus anotaciones (el
  resumen y la guía de respuesta), y cuándo empezó y cuándo terminó. Las notificaciones de una alerta:
  `{service_name="alert-receiver"} |= "OutboxLaneStopped"`; las resueltas:
  `{service_name="alert-receiver"} | json | status = "resolved"`.
- **La vista del propio Alertmanager**, a través de su fuente de datos: Alerting, active notifications, con la fuente
  de datos Alertmanager elegida, muestra cada grupo como Alertmanager lo tiene en ese momento.
- **La vista de Prometheus**: Explore, Prometheus, `ALERTS` lista cada alerta pendiente o disparada, con su estado en
  la etiqueta `alertstate`.

## El canal propio de quien opera el producto

Este repositorio no construye ningún canal hacia una persona y no envía nada fuera de la máquina: su único receptor es
el receptor de prueba local. Quien opera el producto pone sus propios receptores en el
`deploy/observability/alertmanager.yaml` de su despliegue, con los receptores de Alertmanager:

- **Correo electrónico**, por su propio servidor SMTP: mira la documentación de Alertmanager sobre sus receptores.
- **Su herramienta de incidentes**: `webhook_configs`, que envía por POST el JSON de Alertmanager a la dirección de la
  herramienta.
- **Una sala de chat**: también `webhook_configs`, para una herramienta de chat que acepte el JSON de Alertmanager. Para
  una con un formato propio, mira la documentación de Alertmanager sobre sus receptores.

En un clúster, la política de red de Alertmanager solo le deja llegar al colector y al DNS del clúster: un receptor
propio necesita que esa política se le abra.

Quien opera el producto enruta las alertas por su gravedad, que cada una lleva: `critical` despierta a quien está
de guardia, y `warning` va a una cola que se lee en horas de trabajo. El ejemplo de abajo espera más que los parámetros
del receptor de prueba local antes de notificar:

| Parámetro | Receptor de prueba local | El ejemplo de abajo |
| --- | --- | --- |
| `group_wait` | 10s | 30s |
| `group_interval` | 30s | 5m |
| `repeat_interval` | 4h | 4h |

Sean cuales sean, una alerta que se resuelve y se vuelve a disparar dentro de un `group_interval` no se notifica otra
vez: Alertmanager envía la resolución en el siguiente intervalo del grupo, y hasta entonces, para quien la recibe, la
alerta nunca se detuvo. Un ejemplo, que ninguna de las comprobaciones del repositorio valida, con los secretos (la
contraseña de SMTP, una dirección que lleva un token) en archivos que monta el contenedor, nunca en el repositorio:

```yaml
route:
  receiver: operations-queue
  group_by: [alertname]
  group_wait: 30s
  group_interval: 5m
  repeat_interval: 4h
  routes:
    - matchers: ['severity = "critical"']
      receiver: on-call
    - matchers: ['severity = "warning"']
      receiver: operations-queue

receivers:
  - name: on-call
    webhook_configs:
      - url_file: /etc/alertmanager/secrets/incident-tool-url
        send_resolved: true
  - name: operations-queue
    email_configs:
      - to: operations@example.com
        from: alerts@example.com
        smarthost: smtp.example.com:587
        auth_username: alerts@example.com
        auth_password_file: /etc/alertmanager/secrets/smtp-password
        send_resolved: true
    webhook_configs:
      - url_file: /etc/alertmanager/secrets/chat-room-url
        send_resolved: true
```

`docker compose --profile observability exec alertmanager amtool check-config /etc/alertmanager/alertmanager.yaml`
comprueba un archivo cambiado. El archivo propio del repositorio conserva solo el receptor de prueba local: el ensayo
comprueba que cada notificación le llega.

## Ensayo

`make test-alerts` ensaya cada alerta en una pila de pruebas, con las ventanas y los ritmos del ensayo; ninguna
notificación le llega a una persona. [Pruebas](../testing.md#la-observabilidad) dice qué provoca, qué comprueba y qué
muestra.
