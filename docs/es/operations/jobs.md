# Trabajos de fondo

[English](../../operations/jobs.md) <!-- source: sha256 392601d0dcfbc329 -->

Cada trabajo que corre por sí solo: dónde corre, cada cuánto, qué hace y qué pasa cuando falla. Para quien opera los
servicios o lee la pantalla Salud del sistema del panel.

`make reference` escribe las cuatro primeras columnas a partir del código: cada método programado, el parámetro de su
intervalo y el parámetro que lo enciende en cada servicio. `make lint` falla cuando el código y la tabla difieren; las
dos últimas columnas se escriben a mano ([ADR 278](../adr/0278-lists-that-come-from-the-code.md)). Un intervalo es una
duración de ISO 8601 (`PT5S`, cinco segundos); un corte, una expresión cron con su zona horaria.

El worker corre los trabajos que mueven dinero o mantienen el libro mayor
([ADR 27](../adr/0027-worker-runs-module-jobs.md)). Una corrida que falla queda en el registro, como una advertencia
del trabajo o como un error del planificador, y el trabajo corre otra vez en su siguiente intervalo. El worker mide
cada uno de sus trabajos para la pantalla Salud del sistema y para el objetivo de los trabajos de fondo
([ADR 116](../adr/0116-the-health-of-the-system.md)): [su guía de respuesta](runbooks/background-work.md) dice cuándo
un trabajo cuenta como atrasado, y qué hacer.

<!-- list: jobs -->
| Trabajo | Corre en | Cada | Parámetro | Qué hace | Si falla |
| --- | --- | --- | --- | --- | --- |
| `BalanceFolder` | ledger-worker | PT1S | `ledger.balances.folding.interval` | Incorpora a los saldos los deltas que los asientos dejan en las cuentas que no se actualizan directamente: las que pueden quedar en negativo ([ADR 22](../adr/0022-balances-and-hot-accounts.md)). | Las lecturas siguen siendo exactas, porque suman lo que todavía está pendiente. Una cuenta cuya tanda pasaría el límite de volumen deja de incorporar para siempre, y las demás siguen ([ADR 132](../adr/0132-the-turnover-limit-of-accounts-moved-by-deltas.md)). |
| `BankExchangeJob` | ledger-worker | PT5S | `ledger.payouts.jobs.interval` | Intercambia archivos con el banco simulado: envía los lotes cerrados, toma los archivos que publicó el banco y los aplica una vez, y pregunta por los lotes que este no ha respondido ([ADR 62](../adr/0062-files-through-an-outbox-and-a-status-query.md)). | Cada paso sigue cuando otro falla; la siguiente ejecución retoma lo que quedó. |
| `BatchCutoffJob` | ledger-worker | `0 0 15 * * MON-FRI`, America/Bogota | `ledger.payouts.cutoff` | Hace el corte de los lotes de dispersiones de cada organización con dispersiones solicitadas ([ADR 61](../adr/0061-batches-with-a-fixed-file-and-a-cutoff.md)). | Una organización cuyo corte falla conserva sus dispersiones solicitadas para el siguiente corte, o hasta que un miembro cierre el lote de inmediato. |
| `ChartUpgrader` | ledger-api | PT1M | `ledger.accounts.upgrade-charts-every` | Pone al día el plan de cuentas de cada organización con el plan inicial actual, al arrancar y cada minuto: las organizaciones que creó la versión anterior reciben las cuentas agregadas desde entonces ([ADR 236](../adr/0236-the-chart-upgrader-runs-every-minute.md)). | Una ronda que falla queda en el registro y la siguiente lo intenta otra vez; cuando falla la ronda del arranque, la API no arranca. |
| `DeadlineSweeper` | rail-simulator | PT2S | ninguno: fijo en el código | Rechaza por tiempo las transferencias del riel simulado que siguen pendientes unos segundos después de su plazo: `AB06` cuando la orden no llegó al acreedor antes del plazo, `AB05` cuando sí llegó. | Una transferencia que no se puede terminar queda en el registro y se deja para la siguiente pasada; las demás siguen. |
| `DeliverySender` | ledger-worker | PT1S | `ledger.webhooks.jobs.interval` | Envía las entregas de webhooks a las que ya les toca su intento, cada una firmada, y anota cada intento ([ADR 81](../adr/0081-webhooks.md)). | Un destino que falla recibe la entrega otra vez después de una espera que crece, hasta los intentos permitidos; luego la entrega termina fallida. Después de cierto número de entregas fallidas seguidas, el destino se desactiva. |
| `HealthMetrics` | ledger-api, cuando `TELEMETRY_EXPORT_ENABLED` es `true` | PT15S | `ledger.health.metrics.interval` | Convierte la salud del sistema, tal como la calcula la pantalla de salud del panel, en el medidor `ledger.health.state` ([ADR 218](../adr/0218-the-panel-and-the-dashboards-read-one-computation-of-health.md)). | La siguiente medición lo intenta otra vez. |
| `HoldExpirer` | ledger-worker | PT5S | `ledger.holds.expiry.interval` | Vence las reservas cuya fecha llegó, entre ellas las del plazo de liberación, y deja otra vez disponible lo que reservaban ([ADR 30](../adr/0030-hold-expiry.md)). | Hasta que una reserva se marca como vencida, su dinero sigue reservado: una ejecución tardía aparta el dinero por más tiempo, y nunca lo gasta. |
| `IdempotencyKeyPurge` | ledger-worker | PT5M | `ledger.idempotency.purge.interval` | Borra las claves de idempotencia vencidas, por tandas. | Una clave que pasó su vida útil ya cuenta como no usada; solo su fila espera. |
| `InvariantJob` | ledger-worker | PT30S | `ledger.invariants.job.interval` | Evalúa las invariantes de las organizaciones con actividad desde su última evaluación, y de aquellas donde una regla no se cumplió, hasta que se cumpla cada regla ([ADR 115](../adr/0115-invariants.md)). | La siguiente ejecución lo intenta otra vez. Una regla que no se cumple tiene su propia alerta ([guía de respuesta](runbooks/invariant-failing.md)). |
| `JobStatusMonitor` | ledger-worker | PT5S | `ledger.health.jobs.monitor.interval` | Mide cada trabajo del worker para la salud: qué tiene pendiente y desde cuándo, y la última vez que terminó bien y la última que falló. | Las mediciones dejan de renovarse, y la salud las da por desactualizadas. |
| `KeyRegistrationJanitor` | ledger-worker | PT30S | `ledger.payments.jobs.key-interval` | Termina de registrar o de cancelar las llaves que una caída o un riel que no respondió dejaron a medias: una llave así no termina ni en el libro mayor ni en el directorio del riel ([ADR 40](../adr/0040-payment-keys-and-holder-documents.md)). | La llave sigue a medias hasta la siguiente ejecución. |
| `LagMonitor` | ledger-worker | PT10S | `ledger.events.consumers.lag-interval` | Mide qué tan atrasado va cada consumidor, y lo que la proyección de movimientos todavía no muestra, para la API y los medidores ([ADR 85](../adr/0085-consumer-lag-measured-by-the-worker.md)). | La última medición se queda hasta la siguiente. |
| `OutboxPurge` | ledger-worker | PT10M | `ledger.events.outbox.purge.interval` | Borra de la bandeja de salida los eventos publicados hace más tiempo que el periodo de conservación, siete días por defecto; Kafka guarda cada hecho ([ADR 78](../adr/0078-fact-topics-never-expire-projections-rebuilt-by-replay.md)). | Los eventos publicados se quedan más tiempo en la bandeja de salida. |
| `PendingPaymentResolver` | ledger-worker | PT5S | `ledger.payments.jobs.interval` | Le pregunta al riel por los pagos aceptados cuya confirmación no llegó a tiempo, y aplica la respuesta como lo habría hecho el aviso ([ADR 36](../adr/0036-one-effect-per-rail-message.md)). | El pago queda pendiente para una ejecución posterior o para el aviso del riel; una respuesta se aplica una vez. |
| `PendingRefundResolver` | ledger-worker | PT5S | `ledger.payments.jobs.interval` | Resuelve los reembolsos que el riel dejó sin respuesta: pregunta cómo terminó cada uno, o envía otra vez el mismo mensaje cuando el riel nunca lo recibió ([ADR 65](../adr/0065-refunds-are-partial-returns-that-keep-the-charges.md)). | El dinero sigue apartado hasta que una ejecución posterior lo resuelva. |
| `PendingReturnResolver` | ledger-worker | PT5S | `ledger.payments.jobs.interval` | Resuelve de la misma forma las devoluciones que el riel dejó sin respuesta ([ADR 38](../adr/0038-returns-with-a-hold.md)). | El dinero sigue apartado hasta que una ejecución posterior lo resuelva. |
| `ReconciliationJob.readMailboxes` | ledger-worker | PT30S | `ledger.reconciliation.jobs.mailbox-interval` | Lee el buzón del riel de cada organización: los archivos de liquidación que el riel deja allí. | Los demás buzones se leen de todas formas, y la siguiente ejecución vuelve a leerlos todos. |
| `ReconciliationJob.reconcile` | ledger-worker | PT2S | `ledger.reconciliation.jobs.interval` | Concilia los archivos de liquidación que están listos, y mide lo que espera y lo que nada explica. | Cada paso sigue cuando otro falla; la siguiente ejecución retoma lo que quedó. |
| `SealingJob` | ledger-worker | PT10S | `ledger.seals.sealing.interval` | Sella los asientos que esperan un sello, organización por organización, en sellos que no pasan del tamaño configurado ([ADR 106](../adr/0106-seals-by-membership-not-by-ranges.md)). | Los asientos esperan, y se dispara la alerta [Los sellos no avanzan](runbooks/seals-not-advancing.md). |
| `SessionPurge` | ledger-worker | PT1H | `ledger.identity.sessions.purge.interval` | Borra las sesiones que vencieron o se revocaron hace más tiempo que el periodo de conservación, siete días ([ADR 136](../adr/0136-old-sessions-are-deleted.md)). | Una sesión vencida o revocada se rechaza, se haya borrado o no; solo su fila espera. |
<!-- /list -->

## Lo que corre sin horario

Dos tareas corren todo el tiempo, en hilos propios, y se miden como atrasos y no como trabajos:

- **El publicador de la bandeja de salida**, en la API, publica la bandeja de salida en Kafka; cuando Kafka no está
  disponible, espera más entre rondas, y las solicitudes nunca lo esperan ([los eventos](../events/README.md)).
- **Los consumidores**, en el worker, leen los tópicos y aplican cada evento una vez; un evento que falla va
  a los tópicos de reintentos y luego al tópico de fallidos ([los eventos](../events/README.md)).
