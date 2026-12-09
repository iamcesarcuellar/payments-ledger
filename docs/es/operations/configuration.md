# Configuración

[English](../../operations/configuration.md) <!-- source: sha256 e75787728b4c4d85 -->

Las variables de entorno que leen los servicios del producto, las que nombra el código y las que da un despliegue del
repositorio: qué gobierna cada una, su valor por defecto, quién la lee y quién la define. Para quien corre los
servicios fuera de la pila local, y para quien cambia lo que leen.

La tabla sale del código: `make reference` la escribe a partir de los archivos de configuración de los servicios
(`backend/services/*/src/main/resources/application.yaml` y `backend/common/src/main/resources/ledger-defaults.yaml`),
del código que lee el entorno por sí mismo, de `compose.yaml` y de los parámetros del ensayo de las alertas,
del chart y de las imágenes. `make lint` falla cuando el código y la tabla difieren
([ADR 278](../adr/0278-lists-that-come-from-the-code.md)). Solo la última columna se escribe a mano.

- **La lee**: los servicios cuya configuración o cuyo código nombra la variable. `ledger migrations` (migraciones del
  libro mayor) y `rail migrations` (migraciones del riel) son los dos trabajos de migración, que corren una vez
  antes de los servicios, desde las imágenes de la API y del simulador
  ([ADR 176](../adr/0176-each-service-connects-with-a-role-of-its-own.md)). El servidor web del panel no lee ninguna
  variable.
- **Parámetro**: el parámetro que da la variable. Spring asocia una variable al parámetro del mismo nombre, con los
  puntos cambiados por guiones bajos y sin los guiones, así que cualquier parámetro de los archivos de configuración
  se puede dar de esa forma; esta tabla tiene las variables que nombra el código y las que da un despliegue del
  repositorio. `read as it is` (se lee tal cual): el código lee la variable por sí mismo,
  sin un parámetro de por medio.
- **Por defecto**: lo que toma quien la lee cuando la variable no se da. `none: required` (ninguno: obligatorio): la
  configuración la nombra sin valor por defecto, y quien la lee falla sin ella. El valor de un secreto nunca
  se escribe aquí, ni en ningún lugar de los documentos.
- **La define**: `local stack` (pila local), los servicios de `compose.yaml` sin perfil (`make up`);
  `stack under test` (pila de pruebas), los de su perfil `stack` (`make test-stack`); `chart`, el chart de Helm
  ([sus valores](chart.md)); `local cluster` (clúster local), lo que agregan los valores del chart para
  [el clúster local](cluster.md); `image` (imagen), el Dockerfile de la imagen; `container runtime` (motor de
  contenedores), Docker o Kubernetes; `rehearsal of the alerts` (ensayo de las alertas), lo que `make test-alerts`
  agrega a los servicios Java de la pila de pruebas ([rehearsal.env](../../../deploy/observability/rehearsal.env),
  [el ensayo](alerts.md)). Los secretos que dan compose y los valores locales del chart son ejemplos del repositorio;
  un servicio se niega a arrancar con uno de ellos dondequiera que `LEDGER_ENVIRONMENT` no sea ni `local` ni `test`
  ([ADR 160](../adr/0160-example-secrets-stop-the-start-outside-the-local-stack.md)).

<!-- list: configuration -->
| Variable | La lee | Parámetro | Por defecto | La define | Qué gobierna |
| --- | --- | --- | --- | --- | --- |
| `HOSTNAME` | ledger-api, ledger-worker, rail-simulator | `management.opentelemetry.resource-attributes.[service.instance.id]` | un UUID al azar | motor de contenedores | El nombre de la instancia en la telemetría: el nombre de host del contenedor en compose, el nombre del pod en Kubernetes, para que dos réplicas nunca escriban la misma serie (ADR 207). |
| `LEDGER_DB_ADMIN_PASSWORD` (secreto) | migraciones del libro mayor, migraciones del riel | se lee tal cual | ninguno: obligatorio | chart, pila local, pila de pruebas | La contraseña del administrador de la base de datos, que solo tienen los trabajos de migración. |
| `LEDGER_DB_ADMIN_USER` | migraciones del libro mayor, migraciones del riel | se lee tal cual | ninguno: obligatorio | chart, pila local, pila de pruebas | El administrador de la base de datos, con el que se conectan los trabajos de migración; no tiene que ser un superusuario (ADR 239). |
| `LEDGER_DB_API_PASSWORD` (secreto) | migraciones del libro mayor | se lee tal cual | ninguno: obligatorio | chart, pila local, pila de pruebas | La contraseña que el trabajo de migración del libro mayor le da al rol de base de datos de la API. |
| `LEDGER_DB_SIMULATOR_PASSWORD` (secreto) | migraciones del riel | se lee tal cual | ninguno: obligatorio | chart, pila local, pila de pruebas | La contraseña que el trabajo de migración del riel le da al rol de base de datos del simulador. |
| `LEDGER_DB_URL` | migraciones del libro mayor, migraciones del riel | se lee tal cual | ninguno: obligatorio | chart, pila local, pila de pruebas | La URL JDBC de la base de datos, para los trabajos de migración. |
| `LEDGER_DB_WORKER_PASSWORD` (secreto) | migraciones del libro mayor | se lee tal cual | ninguno: obligatorio | chart, pila local, pila de pruebas | La contraseña que el trabajo de migración del libro mayor le da al rol de base de datos del worker. |
| `LEDGER_ENVIRONMENT` | ledger-api, ledger-worker, rail-simulator, migraciones del libro mayor, migraciones del riel | `ledger.environment` | ninguno para migraciones del libro mayor, migraciones del riel; `unnamed` para ledger-api, ledger-worker, rail-simulator | chart, pila local, pila de pruebas | Dónde corre el proceso: `local` en las pilas locales, `test` en las pruebas; cualquier otro valor, o ninguno, es un entorno real, donde se rechazan los secretos de ejemplo del repositorio (ADR 160). Con ella, la telemetría nombra el despliegue. |
| `LEDGER_EVENTS_CONSUMERS_NAMES` | ledger-worker | `ledger.events.consumers.names` | (vacío) | chart, pila de pruebas | Los consumidores que corre este worker, por nombre, separados por comas; todos cuando está vacía (ADR 144). |
| `LEDGER_EVENTS_CONSUMERS_REPLICATIONFACTOR` | ledger-worker | `ledger.events.consumers.replication-factor` | `1` | chart | Las réplicas de los tópicos de reintentos y de fallidos que declara el worker. |
| `LEDGER_EVENTS_CONSUMERS_RETRYDELAYS` | ledger-worker | `ledger.events.consumers.retry-delays` | `PT5S,PT20S,PT1M` | pila de pruebas | La espera de cada tópico de reintentos, en orden: un evento que falla va al primero, luego al siguiente, y al tópico de fallidos después del último (ADR 77). |
| `LEDGER_EVENTS_DRILLS` | ledger-worker | `ledger.events.consumers.drills` | `false` | clúster local, pila local, pila de pruebas | Si las fallas de los simulacros se pueden encender (`make drill-on`). |
| `LEDGER_EVENTS_RELAY_HOLDLIMIT` | ledger-api | `ledger.events.relay.hold-limit` | `60s` | pila de pruebas | El tiempo máximo que la transacción de una ronda del publicador puede quedar inactiva antes de que PostgreSQL la termine: una red de seguridad. |
| `LEDGER_EVENTS_RELAY_MININSYNCREPLICAS` | ledger-api | `ledger.events.relay.min-insync-replicas` | `1` | chart | Las réplicas que deben tener un evento antes de que Kafka se lo confirme al publicador. |
| `LEDGER_EVENTS_RELAY_REPLICATIONFACTOR` | ledger-api | `ledger.events.relay.replication-factor` | `1` | chart | Las réplicas de cada tópico que declara el publicador. |
| `LEDGER_HEALTH_JOBS_ATTENTIONAGE` | ledger-api | `ledger.health.jobs.attention-age` | `PT2M` | ensayo de las alertas | La edad que puede alcanzar lo más antiguo que un trabajo de fondo tiene pendiente, o su último éxito, antes de que la salud del sistema diga que el trabajo pide atención (ADR 116). |
| `LEDGER_HEALTH_JOBS_BADAGE` | ledger-api | `ledger.health.jobs.bad-age` | `PT10M` | ensayo de las alertas | La edad que puede alcanzar lo más antiguo que un trabajo de fondo tiene pendiente, o el último éxito de un trabajo encendido, antes de que la salud del sistema diga que el trabajo está mal. |
| `LEDGER_HEALTH_METRICS_INTERVAL` | ledger-api | `ledger.health.metrics.interval` | `PT15S` | ensayo de las alertas | Cada cuánto lleva la API los estados de la salud al medidor `ledger.health.state`, solo mientras se exporta la telemetría (ADR 218). |
| `LEDGER_HEALTH_OUTBOX_ATTENTIONAGE` | ledger-api | `ledger.health.outbox.attention-age` | `PT30S` | ensayo de las alertas | Cuánto puede esperar el evento más antiguo en la bandeja de salida antes de que la salud del sistema diga que la bandeja de salida pide atención. |
| `LEDGER_HEALTH_OUTBOX_BADAGE` | ledger-api | `ledger.health.outbox.bad-age` | `PT2M` | ensayo de las alertas | Cuánto puede esperar el evento más antiguo en la bandeja de salida antes de que la salud del sistema diga que la bandeja de salida está mal. |
| `LEDGER_HEALTH_STALEAFTER` | ledger-api | `ledger.health.stale-after` | `PT1M` | ensayo de las alertas | La edad que puede alcanzar la medición de un consumidor o de un trabajo antes de que la salud del sistema la muestre como desactualizada, y diga que esa parte está mal. |
| `LEDGER_IDENTITY_RATELIMITS_ORIGINCAPACITY` | ledger-api | `ledger.identity.rate-limits.origin-capacity` | `60` | pila de pruebas | Las solicitudes sin credencial que una dirección puede hacer de una vez (ADR 161). |
| `LEDGER_IDENTITY_RATELIMITS_ORIGINPERSECOND` | ledger-api | `ledger.identity.rate-limits.origin-per-second` | `1` | pila de pruebas | Las solicitudes sin credencial que una dirección recupera cada segundo. |
| `LEDGER_IDENTITY_RATELIMITS_SESSIONCAPACITY` | ledger-api | `ledger.identity.rate-limits.session-capacity` | `300` | pila de pruebas | Las solicitudes que una sesión del panel puede hacer de una vez. |
| `LEDGER_IDENTITY_RATELIMITS_SESSIONPERSECOND` | ledger-api | `ledger.identity.rate-limits.session-per-second` | `20` | pila de pruebas | Las solicitudes que una sesión del panel recupera cada segundo. |
| `LEDGER_IDENTITY_RATELIMITS_TOKENCAPACITY` | ledger-api | `ledger.identity.rate-limits.token-capacity` | `300` | pila de pruebas | Las solicitudes que un token de API puede hacer de una vez. |
| `LEDGER_IDENTITY_RATELIMITS_TOKENPERSECOND` | ledger-api | `ledger.identity.rate-limits.token-per-second` | `20` | pila de pruebas | Las solicitudes que un token de API recupera cada segundo. |
| `LEDGER_IDENTITY_REGISTRATION_ORIGINFREEATTEMPTS` | ledger-api | `ledger.identity.registration.origin-free-attempts` | `10` | pila de pruebas | Los intentos de crear una cuenta de usuario desde una dirección, sea cual sea su resultado, que no cuestan ninguna espera (ADR 156). |
| `LEDGER_IDENTITY_SESSION_COOKIE_SECURE` | ledger-api | `ledger.identity.session.cookie.secure` | `true` | chart, pila local, pila de pruebas | Si las cookies de la sesión viajan solo por TLS (ADR 158); la pila local, sobre HTTP sin cifrar, lo apaga. |
| `LEDGER_IDENTITY_SIGNIN_ORIGINFREEFAILURES` | ledger-api | `ledger.identity.sign-in.origin-free-failures` | `20` | pila de pruebas | Los inicios de sesión fallidos desde una dirección que no cuestan ninguna espera (ADR 155). |
| `LEDGER_INVARIANTS_LEASE` | ledger-api, ledger-worker | `ledger.invariants.lease` | `PT5M` | pila de pruebas | Cuánto tiempo una evaluación de las invariantes de una organización la tiene tomada. Una instancia que se detiene suelta lo que tenía tomado (ADR 229); solo una que muere deja la organización tomada hasta entonces. |
| `LEDGER_KAFKA_AUTHORITY` | ledger-api, ledger-worker | `ledger.events.relay.security.authority`, `ledger.events.consumers.security.authority` | (vacío) | — | El certificado de la autoridad de los brókeres, en PEM, cuando el entorno de ejecución de Java no confía en ella (ADR 265). |
| `LEDGER_KAFKA_PASSWORD` (secreto) | ledger-api, ledger-worker | `ledger.events.relay.security.password`, `ledger.events.consumers.security.password` | (un secreto: nunca se muestra) | chart | La contraseña que los servicios le dan a Kafka con `SASL_SSL` (ADR 238). |
| `LEDGER_KAFKA_PROTOCOL` | ledger-api, ledger-worker | `ledger.events.relay.security.protocol`, `ledger.events.consumers.security.protocol` | `PLAINTEXT` | chart | Cómo llegan los servicios a Kafka: `PLAINTEXT`, o `SASL_SSL` con un usuario y una contraseña (ADR 238). |
| `LEDGER_KAFKA_USER` | ledger-api, ledger-worker | `ledger.events.relay.security.user`, `ledger.events.consumers.security.user` | (vacío) | chart | El usuario que los servicios le dan a Kafka con `SASL_SSL`. |
| `LEDGER_PAYMENTS_RAIL_INBOUNDURL` | ledger-api, ledger-worker | `ledger.payments.rail.inbound-url` | `http://localhost:8700/rail/v1` | chart, pila local, pila de pruebas | Adónde entrega el riel los mensajes para los participantes del libro mayor: los endpoints del riel en la API. |
| `LEDGER_PAYMENTS_RAIL_URL` | ledger-api, ledger-worker | `ledger.payments.rail.url` | `http://localhost:8702` | chart, pila local, pila de pruebas | La dirección base del riel, como llegan a ella los servicios del libro mayor. |
| `LEDGER_PAYOUTS_BANK_DIRECTORYTTL` | ledger-api | `ledger.payouts.bank.directory-ttl` | `10m` | pila de pruebas | Cuánto tiempo se guarda el directorio de bancos de destino del banco antes de pedirlo otra vez. |
| `LEDGER_PAYOUTS_BANK_URL` | ledger-api, ledger-worker | `ledger.payouts.bank.url` | `http://localhost:8702` | chart, pila local, pila de pruebas | La dirección base del banco, como llegan a ella los servicios del libro mayor. |
| `LEDGER_RAIL_SIGNING_SECRET` (secreto) | migraciones del libro mayor, migraciones del riel | se lee tal cual | ninguno | chart, pila local, pila de pruebas | La antigua raíz de firma del riel, que los trabajos de migración necesitan solo mientras una base de datos conserve participantes inscritos antes de que cada uno tuviera una clave propia (ADR 174). |
| `LEDGER_REVISION` | ledger-api, ledger-worker, rail-simulator | `logging.structured.ecs.service.version`, `management.opentelemetry.resource-attributes.[service.version]` | `unknown` | imagen | El commit a partir del cual se construyó la imagen: la versión que nombran los registros y la telemetría (ADR 232). |
| `LEDGER_SECRETS_ACTIVEKEY` | ledger-api, ledger-worker, migraciones del libro mayor | `ledger.secrets.active-key` | ninguno: obligatorio | chart, pila local, pila de pruebas | Cuál de las claves del libro mayor cifra los secretos nuevos (ADR 173). |
| `LEDGER_SECRETS_KEYS` (secreto) | ledger-api, ledger-worker, migraciones del libro mayor | `ledger.secrets.keys` | ninguno: obligatorio | chart, pila local, pila de pruebas | Las claves del libro mayor, `id:value` separadas por comas, que cifran los secretos que vuelve a leer enteros, los secretos de los webhooks y las claves del riel: la activa cifra, todas descifran (ADR 173). |
| `LEDGER_TRUSTED_PROXIES` | ledger-api | `server.tomcat.remoteip.internal-proxies` | (vacío) | chart, pila local, pila de pruebas | Los proxies en cuya dirección reenviada confía la API (ADR 155). |
| `LEDGER_WEBHOOKS_INTERNALRECEIVERS` | ledger-api, ledger-worker, rail-simulator | `ledger.webhooks.internal-receivers` | (vacío) | chart, pila local, pila de pruebas | Los hosts dentro de la red que pueden nombrar los destinos del webhook: solo la pila local, la pila de pruebas, las pruebas y el clúster local con su simulador nombran alguno, el receptor de prueba del simulador (ADR 170). |
| `LEDGER_WORKER_OPERATIONSTOKEN` (secreto) | ledger-worker | `ledger.worker.operations-token` | ninguno: obligatorio | chart, pila local, pila de pruebas | El token que pide cada operación del endpoint de gestión del worker, salvo su salud (ADR 178). |
| `RAIL_PARTICIPANTHOSTS` | rail-simulator | `rail.participant-hosts` | `api` | chart | Los hosts a los que entrega el riel simulado: la dirección de entrega de un participante nombra uno de ellos (ADR 170). |
| `RAIL_SECRETS_ACTIVEKEY` | rail-simulator, migraciones del riel | `rail.secrets.active-key` | ninguno: obligatorio | chart, pila local, pila de pruebas | Cuál de las claves del simulador cifra los secretos nuevos (ADR 173). |
| `RAIL_SECRETS_KEYS` (secreto) | rail-simulator, migraciones del riel | `rail.secrets.keys` | ninguno: obligatorio | chart, pila local, pila de pruebas | Las claves del simulador, `id:value` separadas por comas, que cifran las claves de sus participantes y los secretos de sus receptores (ADR 173). |
| `RAIL_TRANSFERTIMEOUT` | rail-simulator | `rail.transfer-timeout` | `PT20S` | pila de pruebas | Cuánto puede tardar una transferencia entera en el riel simulado: de 1 a 20 segundos. |
| `RAIL_WEBHOOKRECEIVERSURL` | rail-simulator | `rail.webhook-receivers-url` | `http://simulator:8080/webhooks` | chart | La dirección base de los receptores de prueba de webhooks del simulador, con la que empiezan las direcciones que da para ellos. |
| `SPRING_DATASOURCE_PASSWORD` (secreto) | ledger-api, ledger-worker, rail-simulator | `spring.datasource.password` | ninguno | chart, pila local, pila de pruebas | La contraseña del rol de base de datos propio del servicio. |
| `SPRING_DATASOURCE_URL` | ledger-api, ledger-worker, rail-simulator | `spring.datasource.url` | `jdbc:postgresql://localhost:5432/ledger` | chart, pila local, pila de pruebas | La URL JDBC de la base de datos. |
| `SPRING_DATASOURCE_USERNAME` | ledger-api, ledger-worker, rail-simulator | `spring.datasource.username` | ninguno | chart, pila local, pila de pruebas | El rol de base de datos propio del servicio, que no es dueño de nada (ADR 176). |
| `SPRING_KAFKA_BOOTSTRAP_SERVERS` | ledger-api, ledger-worker | `ledger.events.relay.bootstrap-servers`, `spring.kafka.bootstrap-servers` | `localhost:9092` | chart, pila local, pila de pruebas | Los brókeres de Kafka. |
| `TELEMETRY_EXPORT_ENABLED` | ledger-api, ledger-worker, rail-simulator | `ledger.telemetry.export-enabled` | `false` | chart, pila local, pila de pruebas | Si las métricas, las trazas y los registros salen por OTLP. Apagado por defecto: en compose, encendido mientras corre el contenedor de observabilidad (`make obs-up`); en el chart, con `telemetry.enabled`. |
| `TELEMETRY_METRICS_STEP` | ledger-api, ledger-worker, rail-simulator | `management.otlp.metrics.export.step` | `15s` | ensayo de las alertas | Cada cuánto se envían las métricas al colector. |
| `TELEMETRY_OTLP_ENDPOINT` | ledger-api, ledger-worker, rail-simulator | `ledger.telemetry.otlp-endpoint` | `http://localhost:4318` | chart, pila local, pila de pruebas | La dirección OTLP del colector. |
| `TZ` | ledger-api, ledger-worker, rail-simulator, migraciones del libro mayor, migraciones del riel | — | ninguno | chart, pila local, pila de pruebas | La zona horaria del proceso: UTC dondequiera que el repositorio lo corra. |
<!-- /list -->
