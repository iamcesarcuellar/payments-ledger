# Un trabajo de fondo se retrasa, o una invariante no se cumple

[English](../../../operations/runbooks/background-work.md) <!-- source: sha256 6b2548b9618dbec1 -->

Para quien opera el producto: qué significan las alertas de abajo, cómo confirmarlas, qué hacer y cómo saber que ya
pasó.

Alertas: `BackgroundWorkBudgetFastBurn`, `BackgroundWorkBudgetSlowBurn`

Gravedad: critical para el consumo rápido, warning para el consumo lento.

## Qué significa

El worker ejecuta los trabajos de fondo que mide la salud del sistema: la incorporación de los deltas a los saldos, el
vencimiento de las reservas, el sellado, la resolución de pagos, devoluciones y reembolsos con el riel, el envío de los
lotes de dispersiones, las entregas de los webhooks, el buzón de la conciliación y la evaluación de las invariantes
([ADR 116](../../adr/0116-the-health-of-the-system.md)). El objetivo background-work juzga el tiempo: el 99 % del
tiempo, en 28 días, ningún trabajo puede estar mal y ninguna invariante puede dejar de cumplirse en ninguna
organización ([objetivos](../objectives.md)).

Un trabajo está mal cuando el más antiguo de sus pendientes lleva 10 minutos esperando, cuando está encendido y lleva
10 minutos sin terminar bien, o cuando su última medición tiene más de un minuto. Pide atención, algo que este objetivo
no cuenta, cuando está apagado, cuando falló la última vez o cuando cualquiera de esos dos tiempos pasa de 2 minutos.

- El consumo rápido se dispara cuando en más del 14,4 % de la última hora y de los últimos 5 minutos hubo un trabajo
  mal o una invariante que no se cumplía.
- El consumo lento se dispara por encima del 6 %, en las últimas 6 horas y en los últimos 30 minutos.

[Alertas](../alerts.md#a-partir-de-los-objetivos) dice qué tan rápido gasta cada uno el presupuesto de 28 días.

Dos trabajos y las invariantes tienen alertas propias, que se disparan antes y nombran la causa:
[Los sellos no avanzan](seals-not-advancing.md), [La conciliación no se ejecuta](reconciliation-not-running.md) y
[Una invariante no se cumple](invariant-failing.md).

## Cómo confirmarlo

1. La pantalla Salud del sistema del panel (<http://127.0.0.1:8701/health>) lista cada trabajo con su estado, cuándo
   terminó bien y cuándo falló por última vez (solo la clase de la falla), qué tiene pendiente y desde cuándo; y las
   invariantes de la organización activa.
2. Abre Grafana en <http://127.0.0.1:8703>, carpeta Payments ledger: Ledger overview y luego Background work.
3. En Explore, con Prometheus, el estado de cada trabajo (0 bien, 1 atención, 2 mal) y en cuántas organizaciones no se
   cumple cada regla:

   ```
   max by (name) (ledger_health_state{part="job"})
   max by (invariant) (ledger_invariants_failing)
   ```

4. Las advertencias y los errores del worker, en Explore, con Loki:
   `{service_name="ledger-worker"} | severity_text =~ "WARN|ERROR"`.

## Qué hacer

- **Un cambio de versión acaba de quedar en firme**, en la forma azul-verde del clúster local
  (`make cluster-versions`), y con él los trabajos pasaron a estar mal o una invariante dejó de cumplirse:
  [vuelve atrás a mano](../versions.md#volver-atrás-a-mano), y luego investiga la versión nueva por sus señales, que
  llevan `service_version`.
- **Todos los trabajos están mal a la vez, con mediciones viejas**: el worker no está disponible, o no logra
  conectarse con la base de datos. `docker compose ps --all worker postgres` y
  `docker compose logs --since=15m worker`; `make up` arranca lo que se detuvo.
- **Están mal los trabajos que hablan con el riel o con el banco** (la resolución de pagos, devoluciones y reembolsos,
  los lotes de dispersiones, el buzón de la conciliación): el simulador no responde, o hay una falla simulada encendida
  en la sección Simulador del panel. `docker compose ps --all simulator`; apaga una falla simulada que nadie quiso
  encender.
- **Un trabajo falla en cada corrida**: su última falla en la pantalla de salud y el registro del worker dicen por
  qué. Un defecto se corrige en el código; el trabajo retoma lo pendiente en su siguiente corrida.
- **Un trabajo está apagado** en sus parámetros: lo que le toca hacer espera, y el trabajo está mal cuando lo más
  antiguo que cuenta como pendiente lleva 10 minutos esperando. La evaluación de las invariantes no cuenta entonces
  nada como pendiente, y el buzón de la conciliación y los lotes de dispersiones solo cuentan los archivos ya tomados
  del riel y los lotes ya cerrados. Quien lo apagó lo vuelve a encender.
- **El sellado, la conciliación o una invariante**: sus propias guías de respuesta, enlazadas arriba.

## Cómo saber que ya pasó

- Cada trabajo aparece en estado Bien en la pantalla Salud del sistema, o en estado Atención por un motivo conocido.
- `max(ledger_health_state{part="job"})` está por debajo de 2, y `sum(ledger_invariants_failing)` es 0.
- El consumo rápido se resuelve cuando menos del 14,4 % de sus últimos 5 minutos estuvo mal; el consumo lento, cuando
  menos del 6 % de sus últimos 30 minutos lo estuvo. En Explore, con Loki,
  `{service_name="alert-receiver"} |= "BackgroundWorkBudget"` muestra la resolución.

## Qué no hacer

- No apagues un trabajo, ni subas los umbrales de la salud, para acallar la alerta.
- No hagas a mano en la base de datos lo que hace un trabajo: vencer reservas, incorporar deltas a los saldos, marcar
  archivos o entregas.
- No apagues la alerta.
