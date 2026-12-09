# Señales

[English](../../operations/signals.md) <!-- source: sha256 948802b0d3135f5e -->

Esta página lista cada señal que emiten los tres servicios (ledger-api, ledger-worker y rail-simulator): sus métricas,
los spans de sus trazas y sus registros. También lista las etiquetas que llevan las métricas y quién lee cada una. Para
quien arma un tablero, una alerta o una consulta sobre ellas, o agrega una señal.

Las métricas, las trazas y los registros salen de los servicios por OTLP solo mientras su exportación está encendida;
los registros JSON de la salida estándar y el contexto de las trazas no dependen de ella
([observabilidad](observability.md#encenderla-y-apagarla), ADR 210).

Los nombres y las unidades siguen las convenciones de OpenTelemetry (ADR 207). Un instrumento se nombra con puntos y
declara su unidad aparte. Prometheus, que guarda las métricas, cambia el nombre:

- convierte los puntos en guiones bajos;
- agrega la unidad como sufijo, salvo que el nombre ya tenga la palabra de la unidad;
- les agrega `_total` a los contadores.

Así, `jvm.memory.used` es `jvm_memory_used_bytes`, `jvm.compilation.time` es `jvm_compilation_time_milliseconds_total`
y `ledger.events.outbox.published` es `ledger_events_outbox_published_total`. Un temporizador se exporta como un
histograma en segundos, con un medidor de su máximo reciente: `hikaricp.connections.acquire` se vuelve
`hikaricp_connections_acquire_seconds_bucket`, `_count` y `_sum`, y `hikaricp_connections_acquire_max_seconds`.
Las tablas de abajo dan el nombre de cada instrumento como lo registra el código, y cada etiqueta como la muestra
Prometheus.

## Etiquetas

Esta tabla lista cada clave de etiqueta que puede llevar una métrica de los servicios. «Máximo» es el mayor número de
valores distintos que el código le permite a la etiqueta en una misma métrica; en una etiqueta del recurso, es lo que
guarda un Prometheus. Algunos conjuntos son abiertos en principio, como los nombres de las excepciones, los códigos de
estado y los recolectores de la JVM. En esos, «Máximo» es una estimación, y la fila lo dice. Las etiquetas del recurso
están en cada serie de cada métrica.

| Etiqueta | Máximo | Qué contiene |
|---|---|---|
| `account` | 3 | En los ajustes de la conciliación: la cuenta del otro lado de la cuenta de compensación del riel: unidentified_rail_funds, reconciliation_adjustments u other. Nunca una billetera ni la cuenta de un cliente. |
| `action` | 4 | En jvm.gc.pause: qué hizo la pausa, como lo nombra la JVM (end of minor GC, end of major GC y similares). Una estimación para los recolectores que la JVM puede elegir. |
| `answer` | 3 | En ledger.payouts.bank.answers: qué dijo el banco de una transacción de su archivo. |
| `area` | 1 | En jvm.memory.usage.after.gc: el área de memoria, siempre heap. |
| `cause` | 15 | En jvm.gc.pause: por qué pausó el recolector, como lo nombra la JVM. Una estimación para los recolectores que la JVM puede elegir. |
| `channel` | 3 | En rail.transfers.received: cómo ordenó el pagador la transferencia: por llave, por QR estático o por QR dinámico. |
| `client_name` | 3 | En http.client.requests: el host al que fue una llamada saliente. La API y el worker llaman al simulador, y el simulador llama a la API. |
| `code_function` | 15 | En tasks.scheduled.execution: el método programado: purge, evaluate, measure, foldPending, expireDue, sealWaiting, settleUnfinished, resolveAwaiting, resolvePending, exchange, cutoff, readMailboxes, reconcile, sendDue o sweep. |
| `code_namespace` | 18 | En tasks.scheduled.execution: la clase del método programado: las 17 clases de trabajos del worker y el DeadlineSweeper del simulador. |
| `compiler` | 1 | En jvm.compilation.time: el nombre del compilador JIT. |
| `concept` | 3 | En los cargos de las tarifas: qué es un cargo: la comisión, el IVA de la comisión o una retención en la fuente. |
| `consumer` | 3 | El consumidor de eventos: movements-projection, webhooks o reconciliation-movements. |
| `copy` | 2 | En rail.settlement.files.published: first, o repeated para la segunda copia de un archivo publicado dos veces. |
| `credential` | 4 | En ledger.identity.requests: qué llevaba una solicitud: session, token, token_invalid o none. |
| `currency` | 2 | La moneda: COP o USD. |
| `cutoff` | 2 | En los lotes de dispersiones: cómo se cortó el lote: scheduled, por el worker, o manual, de inmediato por un miembro. |
| `deployment_environment_name` | 1 | Atributo del recurso deployment.environment.name, en cada serie: el entorno de la pila, de ledger.environment (unnamed cuando no tiene valor). Uno por pila. |
| `entry_kind` | 11 | El tipo de un asiento: manual, reversal, hold_capture, incoming_payment, payment_return, payout_request, payout_cancellation, payout_settlement, payout_rejection, payout_return o reconciliation_adjustment. |
| `error` | 20 | En los temporizadores de las observaciones: none, o el nombre simple de la clase de la excepción que terminó la operación. Una estimación de las clases de excepción que salen de una operación observada. |
| `error_type` | 20 | En http.server.request.duration: el tipo de error que terminó la solicitud, o none. Una estimación, como en error. |
| `exception` | 20 | En los temporizadores de las librerías (http.client.requests, spring.data.repository.invocations, tasks.scheduled.execution, spring.kafka.template): none, o el nombre simple de la clase de la excepción lanzada. Una estimación. |
| `file_type` | 2 | En ledger.payouts.bank.apply: el tipo de archivo bancario aplicado. |
| `format` | 2 | En los reportes: en cuál de los 2 formatos se pidió el reporte. |
| `gc` | 3 | En jvm.gc.pause: el nombre del recolector. Una estimación para los recolectores que la JVM puede elegir. |
| `holder_kind` | 2 | En ledger.accounts.wallets.created: de quién es la billetera: de un cliente o de un comercio. |
| `how` | 4 | Cómo terminó algo. En ledger.reconciliation.differences.closed: adjusted, late o reversed. En bank.files.published: cómo publicó el archivo el banco simulado. |
| `http_request_method` | 9 | En http.server.request.duration: el método de la solicitud: GET, HEAD, POST, PUT, PATCH, DELETE, OPTIONS, TRACE, u _OTHER para cualquier otro. |
| `http_response_status_code` | 25 | En http.server.request.duration: el estado con el que respondió el servicio. Una estimación de los estados que producen los manejadores y el mapeo de errores. |
| `http_route` | 162 | En http.server.request.duration: la plantilla de ruta que coincidió, nunca la ruta concreta. Es una de estas: las 106 rutas del documento de la API (docs/api/openapi.json, bajo /api/v1 y /rail/v1); las 2 rutas que sirven ese documento; las 49 del simulador; /error. Cuando ninguna plantilla coincidió, es NOT_FOUND, REDIRECTION, root o UNKNOWN, salvo en un POST a una de las 11 operaciones que mueven dinero, que conserva la ruta de esa operación (TelemetryConfiguration). |
| `id` | 3 | En jvm.buffer.count, jvm.buffer.memory.used y jvm.buffer.total.capacity: el pool de búferes: direct, mapped o mapped non-volatile memory. |
| `instance` | 50 | La pone Prometheus a partir de service.instance.id, en cada serie. Cada proceso de cada servicio es un valor. Los reinicios en un clúster agregan valores nuevos hasta que la conservación de los datos los descarta. |
| `invariant` | 9 | La invariante del libro mayor: entries-balance, balances-match-lines, held-matches-holds, available-not-negative, one-event-per-fact, projection-matches-ledger, operations-have-entries, reconciliation-explained o seal-chain-verifies. |
| `jdbc_datasource_driver` | 1 | En jdbc.query: el driver JDBC, el de PostgreSQL. |
| `jdbc_datasource_name` | 3 | En jdbc.query: el nombre de la fuente de datos, una por servicio. |
| `jdbc_datasource_pool` | 3 | En jdbc.query: el nombre del pool de conexiones, uno por servicio. |
| `job` | 3 | La pone Prometheus a partir de service.namespace y service.name, en cada serie: payments-ledger/ledger-api, payments-ledger/ledger-worker o payments-ledger/rail-simulator. |
| `jvm_memory_pool_name` | 8 | En jvm.memory.committed, jvm.memory.limit, jvm.memory.used y jvm.memory.used_after_last_gc: el pool de memoria. Es decir, los pools del heap del recolector, el metaspace, el compressed class space o un segmento del code cache. |
| `jvm_memory_type` | 2 | En los mismos instrumentos jvm.memory: heap o non_heap. |
| `jvm_thread_state` | 6 | En jvm.thread.count: new, runnable, blocked, waiting, timed_waiting o terminated. |
| `key_type` | 5 | En ledger.payments.keys: el tipo de una llave de pago inmediato. |
| `kind` | 6 | Un tipo de una lista cerrada. La falla simulada en rail.faults.applied y bank.faults.applied. La diferencia en rail.settlement.differences. El límite en ledger.identity.requests.limited: session, token u origin. |
| `le` | 8 | El límite del bucket de Prometheus, en las series de buckets de los temporizadores y los histogramas. Es solo +Inf, con dos excepciones. http.server.request.duration, en las 11 operaciones que mueven dinero, tiene 0,05; 0,1; 0,25; 0,5; 1; 2,5; 5 y +Inf. ledger.events.delivery.delay tiene 1, 5, 10, 30, 60, 300 y +Inf. |
| `level` | 5 | En logback.events: trace, debug, info, warn o error. |
| `main_application_class` | 3 | En application.ready.time y application.started.time: la clase principal del servicio. |
| `manual` | 2 | En ledger.webhooks.attempts: true cuando una persona pidió el intento, false cuando lo hizo el horario. |
| `message` | 3 | En ledger.payments.rail.messages.repeated: cuál de los mensajes del riel llegó otra vez. |
| `method` | 50 | En spring.data.repository.invocations: el nombre del método del repositorio, una estimación para los métodos de sus 6 repositorios. En http.client.requests: el método HTTP. |
| `name` | 13 | En ledger.health.state: el nombre de la parte. Hoy son 13: outbox, los 3 consumidores, la proyección de movimientos y 8 trabajos (balance-folding, hold-expiry, sealing, invariant-evaluation, payment-resolution, payout-batches, reconciliation-mailbox, webhook-delivery). En spring.kafka.template: el nombre del bean de la plantilla. En jdbc.connections: el nombre de la fuente de datos. |
| `operation` | 3 | La operación de la que trata un conteo, de una lista cerrada. En ledger.holds.rejected: place, capture o release. También en ledger.payments.rail.status.queries, rail.directory.keys y rail.faults.applied. |
| `origin` | 4 | De dónde vino algo. En ledger.accounts.created: system, custom o wallet. En ledger.holds.created y ledger.holds.resolved: qué creó la reserva. |
| `outcome` | 9 | Cómo terminó una operación, de la lista cerrada de cada métrica. La lista más larga es la de ledger.reports.served: served, invalid-parameter, statement-account-required, account-not-found, wallet-not-found, report-period-too-long, report-too-many-rows, permission-denied, wallet-not-a-merchant. En los temporizadores de las librerías es SUCCESS, CLIENT_ERROR, SERVER_ERROR, REDIRECTION, INFORMATIONAL, ERROR o UNKNOWN. |
| `part` | 4 | En ledger.health.state: outbox, consumer, projection o job. |
| `path` | 1 | En disk.free y disk.total: el directorio cuyo disco se mide, el directorio de trabajo del proceso. |
| `pool` | 3 | En los instrumentos hikaricp: el pool de conexiones, con el nombre de su servicio (ledger-api, ledger-worker, rail-simulator). En jvm.memory.usage.after.gc: long-lived. |
| `pricing_setting` | 7 | En ledger.pricing.change: qué parámetro de las tarifas cambió. |
| `reason` | 15 | Por qué algo se negó, se rechazó, se devolvió, se revocó o se desactivó. Cada métrica tiene su propia lista cerrada de códigos, de 15 como mucho. Nunca texto libre. |
| `report` | 3 | En los reportes: statement, trial_balance o merchant_settlement. |
| `repository` | 6 | En spring.data.repository.invocations: la interfaz del repositorio. |
| `result` | 2 | En spring.kafka.template: success o failure. En ledger.seals.verifications: si la cadena de sellos pasó la verificación. |
| `route` | 23 | En ledger.idempotency.requests: el método y la plantilla de ruta de una escritura que acepta una Idempotency-Key (son 23). Nunca su ruta concreta. |
| `runtime` | 1 | En jvm.info: el nombre del entorno de ejecución de Java. |
| `sealed_by` | 3 | En ledger.seals.created: qué pidió el sello, de una lista cerrada de 3. |
| `service_instance_id` | 50 | Atributo del recurso service.instance.id, en cada serie: el nombre de host del proceso (el de su contenedor o el de su pod), o un identificador aleatorio cuando no tiene uno. Cada proceso de cada servicio es un valor. Los reinicios en un clúster agregan valores nuevos hasta que la conservación de los datos los descarta. |
| `service_name` | 3 | Atributo del recurso service.name, en cada serie: ledger-api, ledger-worker o rail-simulator. |
| `service_namespace` | 1 | Atributo del recurso service.namespace, en cada serie: payments-ledger. |
| `service_version` | 4 | Atributo del recurso service.version, en cada serie: el commit con el que se construyó la imagen del servicio (unknown cuando la imagen se construyó sin uno). Un valor por proceso, así que no agrega series propias. Dos corren a la vez solo durante un cambio de versión, la que sirve y la que espera (ADR 232), y cada cambio agrega un valor que queda hasta que la conservación de los datos lo descarta: cuatro es lo que deja el ensayo de los cambios de versión (make test-versions) en un Prometheus, su primera versión y tres nuevas. |
| `setting` | 7 | En ledger.pricing.changes: qué parámetro de las tarifas cambió. |
| `state` | 4 | En spring.data.repository.invocations: el estado de la invocación. En ledger.payouts.bank.status.queries: qué dijo el banco de un lote. |
| `status` | 20 | En http.client.requests: el código de estado de la respuesta, o CLIENT_ERROR o IO_ERROR cuando no hubo ninguna (20 es una estimación). En ledger.payouts.steps: el estado de la dispersión. En ledger.invariants.results: holds, not_evaluable o fails. |
| `telemetry_sdk_language` | 1 | Atributo del recurso, solo en target_info: el lenguaje de la librería que exporta las métricas. |
| `telemetry_sdk_name` | 1 | Atributo del recurso, solo en target_info: el nombre de la librería que exporta las métricas. |
| `telemetry_sdk_version` | 1 | Atributo del recurso, solo en target_info: la versión de la librería que exporta las métricas. |
| `topic` | 16 | El tópico de Kafka. En los contadores de la bandeja de salida: uno de los 6 tópicos de hechos (ledger.movements.v1 y los de reservas, pagos, dispersiones, conciliación y sellos). En ledger.events.consumed: los 4 tópicos de hechos que leen los consumidores, más los tópicos de reintentos de cada consumidor (ledger.{consumer}.retry.1 a 3) y su tópico de fallidos (ledger.{consumer}.failed). |
| `trigger` | 3 | En las evaluaciones de las invariantes: qué inició una: request, job o command. |
| `type` | 34 | Un tipo de una lista cerrada. En ledger.events.outbox.written: el tipo de evento (34). En las diferencias de la conciliación: el tipo de diferencia. En ledger.payouts.bank.files.received y bank.files.published: el tipo de archivo. |
| `uri` | 14 | En http.client.requests: la plantilla de URI de la llamada saliente, nunca la dirección expandida. Hay 5 para el directorio y las devoluciones del riel, 5 para el banco, 2 para el buzón de liquidación y 2 para las entregas del simulador a los participantes. |
| `url_scheme` | 2 | En http.server.request.duration: http o https. |
| `vendor` | 1 | En jvm.info: el proveedor del entorno de ejecución de Java. |
| `version` | 1 | En jvm.info: la versión del entorno de ejecución de Java. |

## Nunca una etiqueta

Ninguna etiqueta de una métrica guarda jamás un valor que identifique a un cliente o algo suyo (ADR 208). Ningún
atributo de un span guarda tampoco una dirección que lo haga (ADR 215). Una etiqueta así crearía una serie nueva por
cada valor y crecería sin límite. También copiaría datos personales y financieros en un almacén que se conserva para la
operación. Nunca son etiquetas:

- una organización: su identificador o su nombre;
- un usuario o un miembro: su identificador, su nombre o su correo electrónico;
- una persona: un nombre, un número de teléfono, una fecha de nacimiento;
- un documento: el número de un documento de identidad o tributario, o el nombre de un archivo de liquidación;
- un número de cuenta: el de una cuenta bancaria, o el identificador de una cuenta del libro mayor;
- un pago: el identificador de un pago, un reembolso, una devolución o una dispersión, o su referencia de extremo a
  extremo;
- un asiento: el identificador de un asiento o de una de sus líneas;
- una billetera: su identificador o su titular;
- una llave o una clave: una llave de pago, que es un número de documento, un número de celular, un correo
  electrónico, un identificador alfanumérico o un código de comercio, o una Idempotency-Key;
- una URL con identificadores: una ruta es una plantilla (/api/v1/payments/{paymentId}/refunds), nunca una ruta
  concreta;
- un token: un token de API, una sesión, un secreto o una firma.

Los montos tampoco son nunca etiquetas: se cuentan como valores. Aparte de las etiquetas del recurso y de las filas
cuyo límite es una estimación, una etiqueta toma sus valores de una lista cerrada, como una enumeración, las
plantillas de ruta o los nombres de clases. A una etiqueta nueva, o a una lista más larga, se le escribe su límite en
la tabla de arriba.

## Métricas

Hay una fila por instrumento:

- «Tipo» es contador, medidor, temporizador o histograma.
- «Unidad» es la unidad declarada: s, By, {event} o 1. Es «—» cuando el instrumento no tiene ninguna, o tiene una
  fuera de esa lista (mira las notas debajo de la tabla).
- «Etiquetas» lista las etiquetas propias del instrumento. Las etiquetas del recurso están en cada serie y no se
  repiten: service_name, service_namespace, service_instance_id, service_version, deployment_environment_name, job e
  instance.
- «Emitida por» nombra la clase o la librería que registra el instrumento, y dice qué servicios lo emiten.
- «Leída por» nombra los objetivos y las alertas que leen el instrumento, dice «tableros» cuando lo lee uno de los
  tableros (listados debajo de la tabla), o dice «nadie».

| Métrica | Tipo | Unidad | Etiquetas | Emitida por | Leída por |
|---|---|---|---|---|---|
| `application.ready.time` | medidor | s | `main_application_class` | Métricas de arranque de Spring Boot, ledger-api, ledger-worker y rail-simulator | nadie |
| `application.started.time` | medidor | s | `main_application_class` | Métricas de arranque de Spring Boot, ledger-api, ledger-worker y rail-simulator | nadie |
| `bank.days.closed` | contador | — | — | BankMetrics, rail-simulator (aparece con su primer evento) | nadie |
| `bank.deposits` | contador | — | — | BankMetrics, rail-simulator (aparece con su primer evento) | nadie |
| `bank.faults.applied` | contador | — | `kind` | BankMetrics, rail-simulator (aparece con su primer evento) | nadie |
| `bank.files.published` | contador | — | `how`, `type` | BankMetrics, rail-simulator (aparece con su primer evento) | nadie |
| `bank.files.received` | contador | — | `outcome` | BankMetrics, rail-simulator (aparece con su primer evento) | nadie |
| `bank.messages.refused` | contador | — | `reason` | BankMetrics, rail-simulator (aparece con su primer evento) | nadie |
| `bank.transactions.decided` | contador | — | `outcome`, `reason` | BankMetrics, rail-simulator (aparece con su primer evento) | nadie |
| `bank.transactions.returned` | contador | — | `reason` | BankMetrics, rail-simulator (aparece con su primer evento) | nadie |
| `disk.free` | medidor | By | `path` | Métricas de espacio en disco de Spring Boot, ledger-api, ledger-worker y rail-simulator | nadie |
| `disk.total` | medidor | By | `path` | Métricas de espacio en disco de Spring Boot, ledger-api, ledger-worker y rail-simulator | nadie |
| `hikaricp.connections` | medidor | — | `pool` | Métricas del pool de HikariCP, ledger-api, ledger-worker y rail-simulator | nadie |
| `hikaricp.connections.acquire` | temporizador | s | `pool`, `le` | Métricas del pool de HikariCP, ledger-api, ledger-worker y rail-simulator | tableros |
| `hikaricp.connections.active` | medidor | — | `pool` | Métricas del pool de HikariCP, ledger-api, ledger-worker y rail-simulator | tableros |
| `hikaricp.connections.creation` | temporizador | s | `pool`, `le` | Métricas del pool de HikariCP, ledger-api, ledger-worker y rail-simulator | nadie |
| `hikaricp.connections.idle` | medidor | — | `pool` | Métricas del pool de HikariCP, ledger-api, ledger-worker y rail-simulator | tableros |
| `hikaricp.connections.max` | medidor | — | `pool` | Métricas del pool de HikariCP, ledger-api, ledger-worker y rail-simulator | tableros |
| `hikaricp.connections.min` | medidor | — | `pool` | Métricas del pool de HikariCP, ledger-api, ledger-worker y rail-simulator | nadie |
| `hikaricp.connections.pending` | medidor | — | `pool` | Métricas del pool de HikariCP, ledger-api, ledger-worker y rail-simulator | DatabaseConnectionsExhausted, tableros |
| `hikaricp.connections.timeout` | contador | — | `pool` | Métricas del pool de HikariCP, ledger-api, ledger-worker y rail-simulator | tableros |
| `hikaricp.connections.usage` | temporizador | s | `pool`, `le` | Métricas del pool de HikariCP, ledger-api, ledger-worker y rail-simulator | tableros |
| `http.client.requests` | temporizador | s | `client_name`, `error`, `exception`, `method`, `outcome`, `status`, `uri`, `le` | Observaciones de RestClient de Spring. En ledger-api y ledger-worker: SimulatorRail, SimulatorBank y SimulatorSettlementFiles. En rail-simulator: ParticipantClient. (aparece con su primer evento) | tableros |
| `http.server.request.duration` | temporizador | s | `error`, `error_type`, `http_request_method`, `http_response_status_code`, `http_route`, `outcome`, `url_scheme`, `le` | Observaciones de servidor de Spring MVC con las convenciones de OpenTelemetry, ledger-api y rail-simulator. Buckets solo para las 11 operaciones que mueven dinero (MoneyOperations, TelemetryConfiguration). (aparece con su primer evento) | money-availability, money-latency, MoneyAvailabilityBudgetFastBurn, MoneyAvailabilityBudgetSlowBurn, MoneyLatencyBudgetFastBurn, MoneyLatencyBudgetSlowBurn, tableros |
| `jdbc.connections.active` | medidor | — | `name` | Métricas de fuente de datos de Spring Boot, solo en un servicio cuyo pool estaba abierto cuando se enlazaron las métricas | nadie |
| `jdbc.connections.idle` | medidor | — | `name` | Métricas de fuente de datos de Spring Boot, solo en un servicio cuyo pool estaba abierto cuando se enlazaron las métricas | nadie |
| `jdbc.connections.max` | medidor | — | `name` | Métricas de fuente de datos de Spring Boot, ledger-api, ledger-worker y rail-simulator | nadie |
| `jdbc.connections.min` | medidor | — | `name` | Métricas de fuente de datos de Spring Boot, ledger-api, ledger-worker y rail-simulator | nadie |
| `jdbc.query` | temporizador | s | `error`, `jdbc_datasource_driver`, `jdbc_datasource_name`, `jdbc_datasource_pool`, `le` | Observaciones de consultas de datasource-micrometer, ledger-api, ledger-worker y rail-simulator. Solo las sentencias dentro de una traza (TelemetryConfiguration). | tableros |
| `jvm.buffer.count` | medidor | — | `id` | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `jvm.buffer.memory.used` | medidor | By | `id` | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `jvm.buffer.total.capacity` | medidor | By | `id` | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `jvm.class.count` | medidor | — | — | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `jvm.class.loaded` | contador | — | — | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `jvm.class.unloaded` | contador | — | — | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `jvm.compilation.time` | contador | — | `compiler` | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `jvm.cpu.count` | medidor | — | — | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `jvm.cpu.recent_utilization` | medidor | 1 | — | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | tableros |
| `jvm.cpu.time` | contador | — | — | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `jvm.gc.live.data.size` | medidor | By | — | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `jvm.gc.max.data.size` | medidor | By | — | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `jvm.gc.memory.allocated` | contador | By | — | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `jvm.gc.memory.promoted` | contador | By | — | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `jvm.gc.overhead` | medidor | 1 | — | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `jvm.gc.pause` | temporizador | s | `action`, `cause`, `gc`, `le` | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | tableros |
| `jvm.info` | medidor | — | `runtime`, `vendor`, `version` | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `jvm.memory.committed` | medidor | By | `jvm_memory_pool_name`, `jvm_memory_type` | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | tableros |
| `jvm.memory.limit` | medidor | By | `jvm_memory_pool_name`, `jvm_memory_type` | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | tableros |
| `jvm.memory.usage.after.gc` | medidor | 1 | `area`, `pool` | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `jvm.memory.used` | medidor | By | `jvm_memory_pool_name`, `jvm_memory_type` | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | tableros |
| `jvm.memory.used_after_last_gc` | medidor | By | `jvm_memory_pool_name`, `jvm_memory_type` | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `jvm.thread.count` | medidor | — | `jvm_thread_state` | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `jvm.threads.daemon` | medidor | — | — | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `jvm.threads.live` | medidor | — | — | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | tableros |
| `jvm.threads.peak` | medidor | — | — | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `jvm.threads.started` | contador | — | — | Métricas de la JVM de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `ledger.accounts.chart.upgrade` | temporizador | s | `error`, `le` | ChartUpgrader, ledger-api, en cada arranque y luego cada minuto (ADR 236) | nadie |
| `ledger.accounts.created` | contador | — | `origin` | AccountsMetrics, ledger-api (aparece con su primer evento) | nadie |
| `ledger.accounts.wallets.created` | contador | — | `currency`, `holder_kind` | AccountsMetrics, ledger-api (aparece con su primer evento) | nadie |
| `ledger.balances.deltas.folded` | contador | — | — | BalanceFolder, ledger-worker | tableros |
| `ledger.balances.deltas.oldest.age` | medidor | s | — | BalanceFolder, ledger-worker | tableros |
| `ledger.balances.deltas.pending` | medidor | — | — | BalanceFolder, ledger-worker | tableros |
| `ledger.balances.fold` | temporizador | s | `error`, `le` | BalanceFolder, ledger-worker | nadie |
| `ledger.balances.folding.stopped` | medidor | — | — | BalanceFolder, ledger-worker | tableros |
| `ledger.entries.lines.recorded` | contador | — | `entry_kind` | LedgerMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.entries.record` | temporizador | s | `entry_kind`, `error`, `le` | PostingService, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.entries.recorded` | contador | — | `entry_kind` | LedgerMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.entries.rejected` | contador | — | `reason` | LedgerMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.events.consumed` | contador | — | `consumer`, `outcome`, `topic` | EventProcessor, ledger-worker (aparece con su primer evento) | nadie |
| `ledger.events.consumer.failed` | medidor | — | `consumer` | LagMonitor, ledger-worker | ConsumerRefusingEvents, tableros |
| `ledger.events.consumer.lag` | medidor | — | `consumer` | LagMonitor, ledger-worker | tableros |
| `ledger.events.consumer.retrying` | medidor | — | `consumer` | LagMonitor, ledger-worker | tableros |
| `ledger.events.delivery.delay` | temporizador | s | `consumer`, `le` | EventProcessor, ledger-worker. No se mide durante una reconstrucción. (aparece con su primer evento) | event-delivery, EventDeliveryBudgetFastBurn, EventDeliveryBudgetSlowBurn, tableros |
| `ledger.events.outbox.lanes.stopped` | medidor | — | — | OutboxRelay, ledger-api | OutboxLaneStopped, tableros |
| `ledger.events.outbox.oldest.age` | medidor | s | — | OutboxRelay, ledger-api | tableros |
| `ledger.events.outbox.pending` | medidor | — | — | OutboxRelay, ledger-api | tableros |
| `ledger.events.outbox.published` | contador | — | `topic` | OutboxRelay, ledger-api (aparece con su primer evento) | nadie |
| `ledger.events.outbox.purge` | temporizador | s | `error`, `le` | OutboxPurge, ledger-worker | nadie |
| `ledger.events.outbox.purged` | contador | — | — | OutboxPurge, ledger-worker | nadie |
| `ledger.events.outbox.republished` | contador | — | `topic` | OutboxRelay, ledger-api (aparece con su primer evento) | nadie |
| `ledger.events.outbox.written` | contador | — | `topic`, `type` | Outbox, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.health.state` | medidor | — | `name`, `part` | HealthMetrics, a partir del cálculo de SystemHealth, ledger-api, solo mientras la exportación está encendida | event-backlog, background-work, SealsNotAdvancing, ReconciliationNotRunning, EventBacklogBudgetFastBurn, EventBacklogBudgetSlowBurn, BackgroundWorkBudgetFastBurn, BackgroundWorkBudgetSlowBurn, tableros |
| `ledger.holds.capture` | temporizador | s | `error`, `le` | HoldingService, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.holds.created` | contador | — | `currency`, `origin` | LedgerMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.holds.expire` | temporizador | s | `error`, `le` | HoldExpirer, ledger-worker | nadie |
| `ledger.holds.expiry.oldest.age` | medidor | s | — | HoldExpirer, ledger-worker | tableros |
| `ledger.holds.expiry.pending` | medidor | — | — | HoldExpirer, ledger-worker | tableros |
| `ledger.holds.place` | temporizador | s | `error`, `le` | HoldingService, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.holds.rejected` | contador | — | `operation`, `reason` | LedgerMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.holds.release` | temporizador | s | `error`, `le` | HoldingService, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.holds.resolved` | contador | — | `origin`, `outcome` | LedgerMetrics y HoldExpirer, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.idempotency.keys.purged` | contador | — | — | IdempotencyKeyPurge, ledger-worker | nadie |
| `ledger.idempotency.purge` | temporizador | s | `error`, `le` | IdempotencyKeyPurge, ledger-worker | nadie |
| `ledger.idempotency.requests` | contador | — | `outcome`, `route` | Idempotency, ledger-api (aparece con su primer evento) | nadie |
| `ledger.identity.password.changes` | contador | — | `outcome` | MeController, ledger-api | nadie |
| `ledger.identity.registrations` | contador | — | `outcome` | AuthController, ledger-api | nadie |
| `ledger.identity.requests` | contador | — | `credential` | CredentialAuthenticationFilter, ledger-api (aparece con su primer evento) | nadie |
| `ledger.identity.requests.limited` | contador | — | `kind` | RequestLimitFilter, ledger-api (aparece con su primer evento) | nadie |
| `ledger.identity.sessions.purge` | temporizador | s | `error`, `le` | SessionPurge, ledger-worker | nadie |
| `ledger.identity.sessions.purged` | contador | — | — | SessionPurge, ledger-worker | nadie |
| `ledger.identity.sign.ins` | contador | — | `outcome` | AuthController, ledger-api | nadie |
| `ledger.identity.tokens.created` | contador | — | — | ApiTokenService, ledger-api (aparece con su primer evento) | nadie |
| `ledger.identity.tokens.refused` | contador | — | `reason` | ApiTokenService, ledger-api (aparece con su primer evento) | nadie |
| `ledger.identity.tokens.rejected` | contador | — | `reason` | ApiTokenService, ledger-api (aparece con su primer evento) | nadie |
| `ledger.identity.tokens.revoked` | contador | — | `reason` | ApiTokenService, ledger-api (aparece con su primer evento) | nadie |
| `ledger.invariants.evaluate` | temporizador | s | `error`, `trigger`, `le` | InvariantEvaluator, en ledger-api (request) y ledger-worker (job, command) | nadie |
| `ledger.invariants.evaluations` | contador | — | `outcome`, `trigger` | InvariantEvaluator, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.invariants.failing` | medidor | — | `invariant` | InvariantJob, ledger-worker | background-work, InvariantFailing, BackgroundWorkBudgetFastBurn, BackgroundWorkBudgetSlowBurn, tableros |
| `ledger.invariants.results` | contador | — | `invariant`, `status` | InvariantEvaluator, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payments.incoming.answer.duration` | temporizador | s | `le` | PaymentsMetrics, ledger-api (aparece con su primer evento) | nadie |
| `ledger.payments.incoming.awaiting` | medidor | — | — | PendingPaymentResolver, ledger-worker | tableros |
| `ledger.payments.incoming.awaiting.oldest.age` | medidor | s | — | PendingPaymentResolver, ledger-worker | tableros |
| `ledger.payments.incoming.decided` | contador | — | `outcome`, `reason` | PaymentsMetrics, ledger-api (aparece con su primer evento) | nadie |
| `ledger.payments.incoming.entry.duration` | temporizador | s | `le` | PaymentsMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payments.incoming.resolved` | contador | — | `outcome`, `reason` | PaymentsMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payments.keys` | contador | — | `key_type`, `outcome` | PaymentsMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payments.keys.settle` | temporizador | s | `error`, `le` | KeyRegistrationJanitor, ledger-worker | nadie |
| `ledger.payments.rail.messages.rejected` | contador | — | `reason` | PaymentsMetrics, ledger-api (aparece con su primer evento) | nadie |
| `ledger.payments.rail.messages.repeated` | contador | — | `message` | PaymentsMetrics, ledger-api (aparece con su primer evento) | nadie |
| `ledger.payments.rail.status.queries` | contador | — | `operation`, `outcome` | PaymentsMetrics, ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payments.receive` | temporizador | s | `error`, `le` | IncomingPaymentService, ledger-api (aparece con su primer evento) | nadie |
| `ledger.payments.refund.send` | temporizador | s | `error`, `le` | PaymentRefundService, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payments.refunds.requested` | contador | — | — | PaymentsMetrics, ledger-api (aparece con su primer evento) | nadie |
| `ledger.payments.refunds.resolved` | contador | — | `outcome` | PaymentsMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payments.release.holds` | contador | — | `outcome` | PaymentsMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payments.resolve.awaiting` | temporizador | s | `error`, `le` | PendingPaymentResolver, ledger-worker | nadie |
| `ledger.payments.resolve.refunds` | temporizador | s | `error`, `le` | PendingRefundResolver, ledger-worker | nadie |
| `ledger.payments.resolve.returns` | temporizador | s | `error`, `le` | PendingReturnResolver, ledger-worker | nadie |
| `ledger.payments.return.send` | temporizador | s | `error`, `le` | PaymentReturnService, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payments.returns.requested` | contador | — | — | PaymentsMetrics, ledger-api (aparece con su primer evento) | nadie |
| `ledger.payments.returns.resolved` | contador | — | `outcome` | PaymentsMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payments.settle` | temporizador | s | `error`, `le` | IncomingPaymentService, ledger-api (aparece con su primer evento) | nadie |
| `ledger.payouts.answer.duration` | temporizador | s | `outcome`, `le` | PayoutsMetrics, ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payouts.bank.answers` | contador | — | `answer`, `outcome` | PayoutsMetrics, ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payouts.bank.apply` | temporizador | s | `error`, `file_type`, `le` | BankExchange, ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payouts.bank.exchange` | temporizador | s | `error`, `le` | BankExchangeJob, ledger-worker | tableros |
| `ledger.payouts.bank.files.received` | contador | — | `outcome`, `type` | PayoutsMetrics, ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payouts.bank.files.retries` | contador | — | — | PayoutsMetrics, ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payouts.bank.files.sent` | contador | — | `outcome` | PayoutsMetrics, ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payouts.bank.reports.recovered` | contador | — | — | PayoutsMetrics, ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payouts.bank.status.queries` | contador | — | `state` | PayoutsMetrics, ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payouts.bank.take` | temporizador | s | `error`, `le` | BankExchange, ledger-worker | tableros |
| `ledger.payouts.batch.amount` | histograma | — | `cutoff`, `le` | PayoutsMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payouts.batch.send` | temporizador | s | `error`, `le` | BankExchange, ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payouts.batch.size` | histograma | — | `cutoff`, `le` | PayoutsMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payouts.batches.cut` | temporizador | s | `cutoff`, `error`, `le` | BatchService, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payouts.batches.unanswered` | medidor | — | — | PayoutsMetrics, ledger-api (registrada, se queda en cero) y ledger-worker (medida) | tableros |
| `ledger.payouts.batches.unsent` | medidor | — | — | PayoutsMetrics, ledger-api (registrada, se queda en cero) y ledger-worker (medida) | tableros |
| `ledger.payouts.in_transit.amount` | medidor | — | — | PayoutsMetrics, ledger-api (registrada, se queda en cero) y ledger-worker (medida) | nadie |
| `ledger.payouts.request` | temporizador | s | `error`, `le` | PayoutService, ledger-api (aparece con su primer evento) | nadie |
| `ledger.payouts.returns.waiting` | medidor | — | — | PayoutsMetrics, ledger-api (registrada, se queda en cero) y ledger-worker (medida) | tableros |
| `ledger.payouts.steps` | contador | — | `reason`, `status` | PayoutsMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.payouts.to_return.amount` | medidor | — | — | PayoutsMetrics, ledger-api (registrada, se queda en cero) y ledger-worker (medida) | nadie |
| `ledger.payouts.to_return.count` | medidor | — | — | PayoutsMetrics, ledger-api (registrada, se queda en cero) y ledger-worker (medida) | nadie |
| `ledger.pricing.change` | temporizador | s | `error`, `pricing_setting`, `le` | PriceService, ledger-api (aparece con su primer evento) | nadie |
| `ledger.pricing.changes` | contador | — | `setting` | PricingMetrics, ledger-api (aparece con su primer evento) | nadie |
| `ledger.pricing.charge` | temporizador | s | `error`, `le` | ChargingService, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.pricing.charges.amount` | contador | — | `concept`, `currency` | PricingMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.pricing.charges.applied` | contador | — | `concept` | PricingMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.pricing.charges.undone` | contador | — | `concept` | PricingMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.pricing.charges.undone.amount` | contador | — | `concept`, `currency` | PricingMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.pricing.fee.reduced` | contador | — | — | PricingMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.pricing.undo` | temporizador | s | `error`, `le` | ChargingService, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.pricing.withholdings.cut` | contador | — | — | PricingMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.projection.movements.behind` | medidor | s | — | MovementProjection, ledger-worker | tableros |
| `ledger.projection.movements.missing` | medidor | — | — | MovementProjection, ledger-worker | tableros |
| `ledger.projection.movements.rebuilds` | contador | — | `outcome` | MovementProjection, ledger-worker (aparece con su primer evento) | nadie |
| `ledger.reconciliation.adjustments` | contador | — | `account` | ReconciliationMetrics, ledger-api (aparece con su primer evento) | nadie |
| `ledger.reconciliation.adjustments.amount` | contador | — | `account` | ReconciliationMetrics, ledger-api (aparece con su primer evento) | nadie |
| `ledger.reconciliation.approve` | temporizador | s | `error`, `le` | ResolutionService, ledger-api (aparece con su primer evento) | nadie |
| `ledger.reconciliation.differences.closed` | contador | — | `how`, `type` | ReconciliationMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.reconciliation.differences.oldest.age` | medidor | s | — | ReconciliationMetrics, medida por ReconciliationMonitor, ledger-worker | tableros |
| `ledger.reconciliation.differences.opened` | contador | — | `type` | ReconciliationMetrics, ledger-worker (aparece con su primer evento) | nadie |
| `ledger.reconciliation.file.wait` | temporizador | s | `le` | ReconciliationMetrics, ledger-worker (aparece con su primer evento) | nadie |
| `ledger.reconciliation.files` | contador | — | `outcome` | ReconciliationMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.reconciliation.files.waiting` | medidor | — | — | ReconciliationMetrics, medida por ReconciliationMonitor, ledger-worker | tableros |
| `ledger.reconciliation.lines.matched` | contador | — | — | ReconciliationMetrics, ledger-worker (aparece con su primer evento) | nadie |
| `ledger.reconciliation.mailbox.read` | temporizador | s | `error`, `le` | MailboxService, ledger-api y ledger-worker | tableros |
| `ledger.reconciliation.mailboxes` | temporizador | s | `error`, `le` | ReconciliationJob, ledger-worker | nadie |
| `ledger.reconciliation.propose` | temporizador | s | `error`, `le` | ResolutionService, ledger-api (aparece con su primer evento) | nadie |
| `ledger.reconciliation.reconcile` | temporizador | s | `error`, `le` | ReconciliationEngine, ledger-worker | nadie |
| `ledger.reconciliation.resolutions` | contador | — | `outcome` | ReconciliationMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.reconciliation.unexplained` | medidor | — | — | ReconciliationMetrics, medida por ReconciliationMonitor, ledger-worker | nadie |
| `ledger.reconciliation.unexplained.organizations` | medidor | — | — | ReconciliationMetrics, medida por ReconciliationMonitor, ledger-worker | tableros |
| `ledger.reports.duration` | temporizador | s | `format`, `report`, `le` | ReportMetrics, ledger-api (aparece con su primer evento) | nadie |
| `ledger.reports.read` | temporizador | s | `error`, `format`, `report`, `le` | ReportController y SettlementController, ledger-api (aparece con su primer evento) | nadie |
| `ledger.reports.rows` | histograma | — | `format`, `report`, `le` | ReportMetrics, ledger-api (aparece con su primer evento) | nadie |
| `ledger.reports.served` | contador | — | `format`, `outcome`, `report` | ReportMetrics, ledger-api (aparece con su primer evento) | nadie |
| `ledger.reports.size` | histograma | By | `format`, `report`, `le` | ReportMetrics, ledger-api (aparece con su primer evento) | nadie |
| `ledger.seals.created` | contador | — | `sealed_by` | SealService, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.seals.entries` | histograma | — | `le` | SealService, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.seals.entries.late` | contador | — | — | SealService, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.seals.entries.waiting` | medidor | — | — | SealingJob, ledger-worker | tableros |
| `ledger.seals.entries.waiting.oldest.age` | medidor | s | — | SealingJob, ledger-worker | tableros |
| `ledger.seals.seal` | temporizador | s | `error`, `le` | SealService, ledger-api y ledger-worker | nadie |
| `ledger.seals.verifications` | contador | — | `result` | SealService, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `ledger.seals.verify` | temporizador | s | `error`, `le` | SealService, ledger-api y ledger-worker | nadie |
| `ledger.webhooks.attempts` | contador | — | `manual`, `outcome` | WebhooksMetrics, ledger-worker (aparece con su primer evento) | nadie |
| `ledger.webhooks.deliveries` | contador | — | `outcome` | WebhooksMetrics, ledger-worker (aparece con su primer evento) | nadie |
| `ledger.webhooks.delivery.time` | temporizador | s | `le` | WebhooksMetrics, ledger-worker (aparece con su primer evento) | nadie |
| `ledger.webhooks.endpoints.disabled` | contador | — | `reason` | WebhooksMetrics, ledger-api y ledger-worker (aparece con su primer evento) | nadie |
| `logback.events` | contador | {event} | `level` | Métricas de Logback de Micrometer, ledger-api, ledger-worker y rail-simulator | tableros |
| `process.files.max` | medidor | — | — | Métricas de proceso de Micrometer, ledger-api, ledger-worker y rail-simulator | tableros |
| `process.files.open` | medidor | — | — | Métricas de proceso de Micrometer, ledger-api, ledger-worker y rail-simulator | tableros |
| `process.start.time` | medidor | s | — | Métricas de proceso de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `process.uptime` | medidor | s | — | Métricas de proceso de Micrometer, ledger-api, ledger-worker y rail-simulator | tableros |
| `rail.directory.keys` | contador | — | `operation`, `outcome` | SimulatorMetrics, rail-simulator (aparece con su primer evento) | nadie |
| `rail.faults.applied` | contador | — | `kind`, `operation` | SimulatorMetrics, rail-simulator (aparece con su primer evento) | nadie |
| `rail.messages.refused` | contador | — | `reason` | SimulatorMetrics, rail-simulator (aparece con su primer evento) | nadie |
| `rail.returns.resolved` | contador | — | `outcome`, `reason` | SimulatorMetrics, rail-simulator (aparece con su primer evento) | nadie |
| `rail.settlement.close` | temporizador | s | `error`, `le` | SettlementDay, rail-simulator (aparece con su primer evento) | nadie |
| `rail.settlement.days.closed` | contador | — | — | SettlementMetrics, rail-simulator (aparece con su primer evento) | nadie |
| `rail.settlement.differences` | contador | — | `kind`, `outcome` | SettlementMetrics, rail-simulator (aparece con su primer evento) | nadie |
| `rail.settlement.files.published` | contador | — | `copy` | SettlementMetrics, rail-simulator (aparece con su primer evento) | nadie |
| `rail.settlement.lines` | contador | — | — | SettlementMetrics, rail-simulator (aparece con su primer evento) | nadie |
| `rail.settlement.mailbox.reads` | contador | — | `outcome` | SettlementMetrics, rail-simulator (aparece con su primer evento) | nadie |
| `rail.transfer.process` | temporizador | s | `error`, `le` | TransferProcessor, rail-simulator (aparece con su primer evento) | nadie |
| `rail.transfers.duration` | temporizador | s | `outcome`, `le` | SimulatorMetrics, rail-simulator (aparece con su primer evento) | nadie |
| `rail.transfers.received` | contador | — | `channel` | SimulatorMetrics, rail-simulator (aparece con su primer evento) | nadie |
| `rail.transfers.resolved` | contador | — | `outcome`, `reason` | SimulatorMetrics, rail-simulator (aparece con su primer evento) | nadie |
| `spring.data.repository.invocations` | temporizador | s | `exception`, `method`, `repository`, `state`, `le` | Métricas de repositorios de Spring Data, ledger-api (aparece con su primer evento) | nadie |
| `spring.kafka.template` | temporizador | s | `exception`, `name`, `result`, `le` | El KafkaTemplate autoconfigurado de Spring Kafka, ledger-worker. Se registra al arrancar y nunca se envía nada por él, porque los servicios arman sus clientes de Kafka a mano, así que se queda en cero. | nadie |
| `system.cpu.usage` | medidor | 1 | — | Métricas de sistema de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `system.load.average.1m` | medidor | — | — | Métricas de sistema de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `tasks.scheduled.execution` | temporizador | s | `code_function`, `code_namespace`, `error`, `exception`, `outcome`, `le` | Observaciones de tareas programadas de Spring, ledger-worker y rail-simulator | tableros |
| `tomcat.sessions.active.current` | medidor | — | — | Métricas de Tomcat de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `tomcat.sessions.active.max` | medidor | — | — | Métricas de Tomcat de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `tomcat.sessions.alive.max` | medidor | s | — | Métricas de Tomcat de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `tomcat.sessions.created` | contador | — | — | Métricas de Tomcat de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `tomcat.sessions.expired` | contador | — | — | Métricas de Tomcat de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |
| `tomcat.sessions.rejected` | contador | — | — | Métricas de Tomcat de Micrometer, ledger-api, ledger-worker y rail-simulator | nadie |

Cómo funciona la tabla:

- **Temporizadores e histogramas.** Un histograma mide algo distinto del tiempo, como filas, dispersiones o bytes. Se
  exporta igual que un temporizador, con su propia unidad o sin ninguna.
- **Unidades fuera de la lista.** La unidad «—» cubre un instrumento sin unidad,
  o uno cuya unidad queda fuera de s, By, {event} y 1:
  - búferes (jvm.buffer.count), clases (los instrumentos jvm.class), hilos (jvm.thread.count y los instrumentos
    jvm.threads);
  - milisegundos (jvm.compilation.time), nanosegundos (jvm.cpu.time);
  - archivos (los instrumentos process.files), sesiones (los instrumentos tomcat.sessions, salvo alive.max),
    conexiones (los instrumentos jdbc.connections).

  Los montos de dinero se cuentan en la unidad menor de su moneda y no llevan unidad. La unidad 1 marca una fracción
  entre 0 y 1.
- **Instrumentos perezosos.** Un instrumento marcado «(aparece con su primer evento)» lo registra el código que
  anota el evento, así que no tiene series hasta que pasa el primero de esos eventos: su ausencia no es un cero.
  Algunos instrumentos sin la marca tampoco tienen series al arrancar:
  - los temporizadores de los trabajos aparecen con la primera corrida del trabajo, o con la primera organización
    que atiende; los medidores de LagMonitor, MovementProjection, ReconciliationMetrics e InvariantJob aparecen con su
    primera medición, en el worker;
  - ledger.health.state aparece solo mientras la exportación está encendida.
- **target_info** no es un instrumento. Prometheus lo arma a partir del recurso de cada servicio, con las etiquetas
  telemetry_sdk.
- **Lectores.** Los lectores son de tres tipos:
  - objetivos, por su nombre (deploy/observability/rules/objectives.yaml, docs/operations/objectives.md);
  - alertas, por su nombre (deploy/observability/rules/alerts.yaml); las alertas por ritmo de consumo de un objetivo
    leen su métrica a través de las series grabadas del objetivo;
  - tableros, los de deploy/observability/grafana/dashboards/ (ADR 211).

Qué lee cada tablero:

- ledger-overview (Ledger overview): ledger.health.state, ledger.events.delivery.delay y, a través de las series
  grabadas de los objetivos, http.server.request.duration y ledger.invariants.failing.
- ledger-money (Money path): http.server.request.duration, http.client.requests.
- ledger-events (Events): ledger.health.state, ledger.events.outbox.pending, ledger.events.outbox.oldest.age,
  ledger.events.outbox.lanes.stopped, ledger.events.consumer.lag, ledger.events.consumer.retrying,
  ledger.events.consumer.failed, ledger.events.delivery.delay, ledger.projection.movements.missing,
  ledger.projection.movements.behind.
- ledger-jobs (Background work): ledger.health.state, ledger.invariants.failing,
  ledger.reconciliation.unexplained.organizations, ledger.reconciliation.files.waiting,
  ledger.reconciliation.differences.oldest.age, ledger.balances.folding.stopped, ledger.balances.deltas.pending,
  ledger.balances.deltas.oldest.age, ledger.balances.deltas.folded, ledger.seals.entries.waiting,
  ledger.seals.entries.waiting.oldest.age, ledger.holds.expiry.pending, ledger.holds.expiry.oldest.age,
  ledger.payments.incoming.awaiting, ledger.payments.incoming.awaiting.oldest.age, ledger.payouts.batches.unsent,
  ledger.payouts.batches.unanswered, ledger.payouts.returns.waiting, tasks.scheduled.execution.
- ledger-processes (Processes): process.uptime, process.files.open, process.files.max, logback.events,
  jvm.memory.used, jvm.memory.committed, jvm.memory.limit, jvm.gc.pause, jvm.cpu.recent_utilization,
  jvm.threads.live, http.server.request.duration.
- ledger-dependencies (Dependencies): hikaricp.connections.active, hikaricp.connections.idle,
  hikaricp.connections.max, hikaricp.connections.pending, hikaricp.connections.timeout,
  hikaricp.connections.acquire, hikaricp.connections.usage, jdbc.query, http.client.requests,
  ledger.payouts.bank.exchange, ledger.payouts.bank.take, ledger.reconciliation.mailbox.read,
  ledger.events.consumer.lag, ledger.events.outbox.pending, ledger.events.outbox.oldest.age.

## Trazas

Una traza sigue una operación a través de los servicios: el HTTP entre ellos, la bandeja de salida, Kafka y los
consumidores. El `traceparent` de W3C viaja en los encabezados HTTP, en una columna de la fila de la bandeja de salida
y en un encabezado del mensaje de Kafka. Un servicio respeta el `traceparent` que le llega, así que una llamada de un
servicio a otro continúa la traza de quien llama, salvo la entrega de un webhook, que no lleva ninguno.

Spans por tipo:

- **SERVER.** Un span por cada solicitud HTTP que atiende un servicio, con el nombre `{METHOD} {route}`, como
  `POST /api/v1/entries`.
  - Atributos: `http.request.method`, `http.route`, `http.response.status_code`, `url.scheme`, `error.type` y la clave
    `outcome` de la observación.
  - Una solicitud fallida agrega un evento de excepción.
  - Las solicitudes a `/actuator` no se observan.
- **CLIENT, por HTTP.** Un span por cada llamada hecha con RestClient de Spring: al riel simulado, al banco simulado,
  al buzón de liquidación del riel, y las entregas del simulador a los participantes.
  - Atributos: `method`, `uri` (la plantilla), `status`, `client.name`, `outcome` y `exception`.
- **CLIENT, a la base de datos.** Un span `query` por cada sentencia SQL que se ejecuta dentro de una traza.
  - Atributos: `jdbc.query[n]`, la sentencia con sus marcadores de posición, nunca los valores enlazados;
    `jdbc.row-affected`; `jdbc.datasource.name`, `jdbc.datasource.driver` y `jdbc.datasource.pool`.
  - Las sentencias que no están dentro de ninguna operación no crean span: los sondeos del publicador y las mediciones
    de la salud del sistema.
- **CLIENT, `deliver webhook`.** Un span por cada intento de entrega de un webhook. Las entregas de webhooks no crean
  ningún span de cliente HTTP aparte de este.
  - Atributos: `ledger.webhooks.event.type`; `ledger.webhooks.delivery.id`, el identificador propio de la entrega;
    `http.response.status_code`, que es none cuando no llegó respuesta; `ledger.webhooks.outcome`: delivered,
    http_error o connection_error.
  - Nunca la URL ni el host del destino del webhook.
- **PRODUCER, `publish {topic}`.** Un span cada vez que el publicador envía un evento que se escribió con un
  `traceparent`. Su padre es el span que estaba en curso cuando se escribió el evento, cuyo `traceparent` se guarda
  con la fila de la bandeja de salida.
  - Atributos: `messaging.system` (kafka), `messaging.destination.name` y `messaging.message.id` (el identificador del
    evento).
- **CONSUMER, `process {topic}`.** Un span cada vez que un consumidor procesa un mensaje, hijo del span del productor
  a través del encabezado `traceparent` del mensaje, cuando lleva uno.
  - Atributos: `messaging.system`, `messaging.destination.name`, `messaging.consumer.group.name`,
    `messaging.message.id` y `ledger.events.outcome`: applied, duplicate, ignored, failed, o undone cuando
    los mensajes de una lectura, aplicados juntos, se deshicieron.
- **INTERNAL.** Un span por cada observación del producto, con su nombre contextual:
  - asientos: record entry, reverse entry, record capture entry;
  - reservas: place hold, capture hold, release hold, expire holds;
  - saldos y sellos: fold balance deltas, seal entries, verify seals;
  - reportes: read statement, read trial balance, read merchant settlement;
  - purgas: purge idempotency keys, purge sessions, purge published events;
  - otros trabajos: evaluate invariants, upgrade charts;
  - pagos: receive incoming payment, settle incoming payment, send payment return, send payment refund,
    resolve awaiting payments, resolve pending returns, resolve pending refunds, settle unfinished keys;
  - tarifas: charge incoming payment, undo payment charges, change price;
  - dispersiones: request payout, cut payout batches, exchange files with the bank, send payout batch,
    take bank files, apply bank file;
  - conciliación: read the rail's mailboxes, read the rail's mailbox, reconcile a settlement file,
    propose an adjustment, approve an adjustment;
  - simulador: process transfer, close settlement day.

  Sus atributos son las claves de baja cardinalidad de la observación: `entry.kind`, `report`, `format`, `trigger`,
  `pricing.setting`, `cutoff` y `file.type`. Un método programado crea un span `task {bean}.{method}`, con
  `code.namespace`, `code.function`, `outcome` y `exception`.

Se quitan antes de exportar: `url.path`, `url.full`, `url.query`, `http.url` y `http.target`. El filtro de
observaciones de TelemetryConfiguration quita cada atributo de su lista ADDRESSES (ADR 215): una ruta concreta nombra
billeteras, pagos y personas, y en su lugar se conserva la plantilla de la ruta.

Muestreo:

- Con la exportación encendida, se graba cada span (parent-based, always on), y el muestreo de cola del colector
  (deploy/observability/otelcol.yaml) decide qué trazas conserva.
- Con la exportación apagada, no se graba ningún span. El contexto de las trazas sigue viajando, así que los registros
  conservan sus identificadores.
- Las observaciones de Spring Security están apagadas.

## Registros

- **Salida estándar.** Cada servicio escribe un objeto JSON por línea en la salida estándar,
  en el formato estructurado ECS de Spring Boot. Lo hace siempre, con la exportación encendida o apagada.
  - Campos: `@timestamp`, `log.level`, `log.logger`, `process.pid`, `process.thread.name`, `service.name`,
    `service.version` (el commit con el que se construyó la imagen, como en el recurso de la telemetría:
    `unknown` fuera de una imagen), `message` y `ecs.version`.
  - Cuando se registra una excepción, también `error.type`, `error.message` y `error.stack_trace`.
  - `traceId` y `spanId` mientras hay un span activo, con la exportación encendida o apagada. Son los mismos
    identificadores que llevan los spans, así que una línea del registro lleva a su traza.
  - No se agrega ningún otro contexto, ni pares clave-valor, ni marcadores.
- **OTLP.** Solo mientras la exportación está encendida, los servicios también envían cada registro al colector, con
  estos campos:
  - su marca de tiempo y su marca de tiempo observada, su número y su texto de gravedad, y su cuerpo;
  - el nombre del logger como ámbito de instrumentación;
  - el id de la traza, el id del span y las banderas de traza del span activo;
  - `exception.type`, `exception.message` y `exception.stacktrace`;
  - los atributos del recurso del servicio.

  Los registros no llevan atributos de código ni de hilo, ni mapa de contexto: `captureCodeAttributes` y
  `captureExperimentalAttributes` están apagados.
- **Trabajos de migración.** Los trabajos de migración son programas simples, no servicios. Escriben sus registros con
  los nombres ledger-migrations y rail-migrations, sin identificadores de traza ni de span,
  y no exportan nada por OTLP.

## El resto de la pila

Aparte de las notificaciones de Alertmanager, que el colector del contenedor de observabilidad guarda como registros,
las demás partes de la pila no le envían nada a ese contenedor. Cada una que corre en un contenedor escribe
sus registros en la salida del contenedor, que muestra `docker compose logs` (y `kubectl logs` en el clúster),
y ninguna exporta una métrica. Lo que ve de ellas quien opera el producto lo miden los servicios desde su lado:

| Parte | Qué emite | Dónde lo ven los tableros |
|---|---|---|
| PostgreSQL | su registro del servidor | los pools de los servicios (`hikaricp.*`), sus sentencias (`jdbc.query`) y los spans SQL de cada traza |
| Kafka | su registro del bróker | la bandeja de salida que lee el publicador (`ledger.events.outbox.*`), el atraso de cada consumidor (`ledger.events.consumer.*`) y los spans `publish` y `process` |
| El servidor web del panel (nginx) | sus registros de acceso y de errores | nada: el panel llama a la API, cuyas solicitudes se miden (`http.server.request.duration`) |
| El panel, en el navegador | nada | las mismas solicitudes a la API |
| Alertmanager | su propio registro | las notificaciones que envía, que guarda el receptor de prueba local (`service_name="alert-receiver"` en Loki) |

## Series

Como mucho 2.500 series a la vez de un proceso, y 12.000 de toda la pila de pruebas (ADR 207). `SignalsTest` comprueba
esos máximos al final de `make test-stack` ([pruebas](../testing.md#la-pila-completa-de-pruebas)). Se midió una vez en
la máquina de desarrollo ([ADR 207](../adr/0207-the-model-of-the-signals-names-units-labels-and-a-cap-on-series.md)):
3.544 series en toda la corrida, 3.502 de ellas todavía al final, de seis procesos, y 931 como máximo de un solo
proceso. Eso es lo que produjo una corrida, no lo que deba producir cualquier corrida. Durante un cambio de versión,
los procesos de las dos versiones exportan a la vez, cada uno con su propio `service_version`: el ensayo
de los cambios de versión cuenta las series del producto en el Prometheus del clúster cada 15 s
durante su cambio bueno y el minuto anterior a él, e imprime en el resumen de la corrida el máximo a la vez
del producto y de un solo proceso.
