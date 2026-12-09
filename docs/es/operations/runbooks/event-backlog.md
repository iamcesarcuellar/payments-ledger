# La bandeja de salida o un consumidor se atrasa

[English](../../../operations/runbooks/event-backlog.md) <!-- source: sha256 4f5c7cf4aaa5cf5b -->

Para quien opera el producto: qué significan las alertas de abajo, cómo confirmarlas, qué hacer y cómo saber que ya
pasó.

Alertas: `EventBacklogBudgetFastBurn`, `EventBacklogBudgetSlowBurn`

Gravedad: critical para el consumo rápido, warning para el consumo lento.

## Qué significa

El objetivo event-backlog juzga el tiempo: el 99,5 % del tiempo, en 28 días, la bandeja de salida y cada consumidor
de eventos deben ir al día según los mide la salud del sistema, sin ninguna parte que pida atención o esté mal
([objetivos](../objectives.md), [ADR 116](../../adr/0116-the-health-of-the-system.md)). Los umbrales:

| Parte | Atención | Mal |
| --- | --- | --- |
| La bandeja de salida | su evento más antiguo lleva 30 segundos esperando | 2 minutos |
| Un consumidor | 100 eventos de atraso, o eventos en espera de un reintento | 1.000 de atraso, un evento en su tópico de fallidos todavía sin reprocesar, o una medición de más de un minuto |

- El consumo rápido se dispara cuando una parte estuvo atrasada durante más del 7,2 % de la última hora y de los
  últimos 5 minutos (14,4 veces el ritmo del presupuesto).
- El consumo lento se dispara por encima del 3 %, en las últimas 6 horas y en los últimos 30 minutos.

[Alertas](../alerts.md#a-partir-de-los-objetivos) dice qué tan rápido gasta cada uno el presupuesto de 28 días.

La API mide la salud, y solo la exporta mientras la telemetría está encendida; un minuto que nadie midió no se
juzga. Una reconstrucción de la proyección de movimientos lee su tópico desde el principio: su consumidor va
atrasado por todo el tópico hasta que se pone al día, y mientras tanto este presupuesto se consume. Ese es el costo de
una reconstrucción, no una falla.

## Cómo confirmarlo

1. La pantalla Salud del sistema del panel (<http://127.0.0.1:8701/health>) nombra la parte atrasada y por qué: la edad
   del evento más antiguo de la bandeja de salida, o el atraso, los reintentos y los eventos fallidos de un consumidor,
   y cuándo se midió.
2. Abre Grafana en <http://127.0.0.1:8703>, carpeta Payments ledger: Ledger overview y luego Events.
3. En Explore, con Prometheus, el estado de cada parte (0 bien, 1 atención, 2 mal):

   ```
   max by (part, name) (ledger_health_state{part=~"outbox|consumer"})
   ```

4. `make events` muestra cada consumidor, si la proyección se está reconstruyendo y los simulacros.

## Qué hacer

- **Un cambio de versión está en curso o acaba de quedar en firme**, en la forma azul-verde del clúster local
  (`make cluster-versions`): mientras dura, los workers de las dos versiones comparten los grupos de consumidores, y las
  particiones se mueven dos veces: cuando el worker nuevo se une a ellos y cuando uno de los dos se va. Una acumulación
  que sigue después de que terminó el cambio apunta al worker nuevo:
  [vuelve atrás a mano](../versions.md#volver-atrás-a-mano).
- **La bandeja de salida espera**:
  - Kafka no está disponible: `docker compose ps --all kafka`; `make up` lo arranca, y el publicador publica lo que
    esperaba, en orden.
  - Un carril se detuvo: [Se detuvo un carril de la bandeja de salida](outbox-lane-stopped.md).
  - Una ráfaga de escrituras más grande de lo que el publicador publica de una vez: se vacía sola; mira cómo baja la
    edad del evento más antiguo.
- **Un consumidor va atrasado**:
  - Su medición es vieja: el worker no está disponible, o no logra conectarse con Kafka (su registro dice
    «The consumers' lag cannot be measured now»). `docker compose ps --all worker kafka`; `make up` los arranca.
  - Reintenta: el registro del worker dice por qué, en Explore, con Loki,
    `{service_name="ledger-worker"} |= "could not apply the record"`. Si la causa desaparece antes del tercer reintento
    de un evento, su siguiente reintento lo aplica; si no, el evento va al tópico de fallidos.
  - Tiene eventos fallidos: [Un consumidor rechaza eventos](consumer-refusing-events.md).
  - Hay un simulacro encendido: `make drill-off CONSUMER=<consumer>`.
  - Hay una reconstrucción en curso: termina sola, y `make events` muestra cuándo.

## Cómo saber que ya pasó

- La pantalla Salud del sistema muestra la bandeja de salida y cada consumidor en estado Bien.
- `max(ledger_health_state{part=~"outbox|consumer"})` es 0.
- El consumo rápido se resuelve cuando en menos del 7,2 % de sus últimos 5 minutos hubo una parte atrasada; el consumo
  lento, cuando eso pasó en menos del 3 % de sus últimos 30 minutos. En Explore, con Loki,
  `{service_name="alert-receiver"} |= "EventBacklogBudget"` muestra la resolución.

## Qué no hacer

- No subas los umbrales de la salud (`ledger.health.*`) para acallar la alerta: el panel muestra los mismos estados.
- No te saltes eventos, no muevas los offsets de un grupo de consumidores ni borres un tópico para acortar un atraso.
- No reconstruyas la proyección para remediar un atraso: una reconstrucción deja a su consumidor atrasado por todo el
  tópico.
- No levantes la detención de un carril antes de corregir su causa, y no apagues la alerta.
