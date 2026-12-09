# El chart

[English](../../operations/chart.md) <!-- source: sha256 1b6a9113a5be6e57 -->

Cómo se despliega el producto en un clúster de Kubernetes, para quien lo instala.

[deploy/chart](../../../deploy/chart) tiene el chart de Helm del producto para un clúster de Kubernetes: la API, el worker
(como una sola carga de trabajo o repartido por sus consumidores), el panel y, solo cuando se pide, el simulador,
con la migración de la base de datos como un paso antes de ellos
([ADR 190](../adr/0190-the-charts-shape-and-what-it-leaves-outside.md),
[ADR 191](../adr/0191-the-migration-is-a-step-of-its-own-in-the-chart.md)). PostgreSQL y Kafka no están en él:
el chart recibe dónde están. Sus cargas de trabajo son Deployments, que se reemplazan un pod a la vez; en la forma
azul-verde, que es un valor, son Rollouts de Argo Rollouts, y una versión nueva sube al lado de la que sirve
([dos versiones a la vez](#dos-versiones-a-la-vez)).

El chart se comprueba sin un clúster con `make chart` ([Pruebas](../testing.md#análisis-estático),
[ADR 193](../adr/0193-the-chart-is-checked-without-a-cluster.md)), y se instala desde cero en un clúster local de un
nodo ([El clúster local](cluster.md)) en cada cambio con `make test-cluster`, en el CI
([Pruebas](../testing.md#el-ensayo-del-despliegue),
[ADR 203](../adr/0203-the-clusters-commands-and-the-deployment-rehearsal.md)). Un Rollout y un AnalysisTemplate no
tienen esquema sin conexión: las propias pruebas del chart verifican sus campos. El reparto entre nodos que fija el
chart solo se pone a prueba en una misma máquina, con los [experimentos de caos](chaos.md), cuyo clúster tiene tres.

## Lo que necesita una instalación

1. PostgreSQL 18 y Kafka 4 que el clúster alcance. Un PostgreSQL que corre en un pod necesita un `/dev/shm` en memoria
   para sus consultas en paralelo, como el que compose le da al local (`shm_size`).
2. Los Secrets, en el namespace del release, que nombra `secrets.*`
   ([ADR 192](../adr/0192-the-charts-secrets-by-reference-and-its-example-values-local-only.md)). El chart no crea
   ninguno y no toma ninguno de sus valores.
3. Las imágenes, en un registry del que el clúster las descarga, por tag y, opcionalmente, por
   digest, que fija cada imagen más allá de su tag (`images.*`).
4. Un archivo de valores con lo que exige el esquema. Un valor mal escrito, de un tipo equivocado o que falta
   se rechaza cuando se genera el chart, por su nombre:

```sh
helm install payments-ledger deploy/chart --namespace payments-ledger --values my-values.yaml --timeout 35m
```

El tiempo límite cubre los trabajos de migración, a los que Helm espera (`migrations.activeDeadlineSeconds`, treinta
minutos). Si una migración falla, la instalación o la actualización se detiene ahí y no arranca ningún servicio nuevo.
`helm uninstall` deja los últimos trabajos de migración, su cuenta de servicio y su política de red, que son hooks y no
objetos del release.

En el clúster local, `make cluster-up` lo instala con sus valores de ejemplo, `deploy/chart/values-local.yaml` y
`environment=local`, después de crear el Secret que nombran, cuyo nombre termina en `-local-only` y se rechaza en
cualquier otro lugar ([El clúster local](cluster.md)). Con `CLUSTER_OBSERVABILITY=on` también enciende la telemetría, hacia el
contenedor de observabilidad que levanta dentro del clúster, cuyo colector nombra como el par de
`networkPolicy.telemetry`.

## Los valores, al lado de compose

Los servicios reciben los mismos parámetros, con los mismos nombres, que les da compose; el chart fija cada uno
a partir de un valor. Un parámetro sin valor propio va en el mapa `environment` del servicio, con el nombre de compose
(`api.environment`, `worker.environment`, `simulator.environment`), que rechaza el nombre de un secreto y un parámetro
que el chart fija por sí mismo. La tabla nombra la variable que pasa cada valor, y lo que solo agrega el chart;
[Configuración](configuration.md) dice qué gobierna cada variable y su valor por defecto en los servicios.

| Valor | En compose | Qué fija |
| --- | --- | --- |
| `environment` (obligatorio) | `LEDGER_ENVIRONMENT: local` | el entorno en el que corren los servicios: `local` solo en un clúster local; `test` se rechaza |
| `images.registry`, `images.tag`, `images.<image>.repository`, `images.<image>.digest` | `image: payments-ledger-api` (y las demás), construidas en el portátil | la imagen de cada carga de trabajo: `registry/repository:tag@digest`; el tag, por defecto, es el `appVersion` del chart |
| `images.pullPolicy`, `images.pullSecrets` | — | cómo las descarga el clúster |
| `database.url` | `SPRING_DATASOURCE_URL`, `LEDGER_DB_URL` | la URL JDBC de la base de datos, para los servicios y los trabajos de migración |
| `database.adminUser` | `LEDGER_DB_ADMIN_USER` | el administrador con el que se conectan los trabajos de migración |
| `database.authority` (opcional) | — | el ConfigMap, y su clave, con la autoridad que firma el certificado de la base de datos, montada en `/etc/payments-ledger/database/<key>` para una URL que lo verifique (`?sslmode=verify-full&sslrootcert=...`) |
| `kafka.bootstrapServers` | `SPRING_KAFKA_BOOTSTRAP_SERVERS` | los brókeres de Kafka |
| `kafka.protocol`, `kafka.apiUser`, `kafka.workerUser` | — (sin cifrar) | `PLAINTEXT` por defecto, que no fija nada; `SASL_SSL` fija `LEDGER_KAFKA_PROTOCOL` y `LEDGER_KAFKA_USER`, sobre TLS con un usuario para la API y otro para el worker ([ADR 238](../adr/0238-kafka-over-tls-with-a-user-by-configuration.md)) |
| `kafka.replicationFactor` | — (el valor por defecto de los servicios, 1) | `LEDGER_EVENTS_RELAY_REPLICATIONFACTOR` y `LEDGER_EVENTS_CONSUMERS_REPLICATIONFACTOR` |
| `kafka.minInsyncReplicas` | — (el valor por defecto del publicador, 1) | `LEDGER_EVENTS_RELAY_MININSYNCREPLICAS` |
| `sealing.ledgerActiveKey`, `sealing.railActiveKey` | `LEDGER_SECRETS_ACTIVEKEY`, `RAIL_SECRETS_ACTIVEKEY` | la clave que cifra los secretos nuevos (ADR 173, 174) |
| `secrets.databaseAdminPassword` | `LEDGER_DB_ADMIN_PASSWORD` (de `LEDGER_DB_PASSWORD`) | la contraseña del administrador, solo para los trabajos de migración |
| `secrets.apiDatabasePassword`, `secrets.workerDatabasePassword`, `secrets.simulatorDatabasePassword` | `SPRING_DATASOURCE_PASSWORD` de cada servicio; `LEDGER_DB_API_PASSWORD`, `LEDGER_DB_WORKER_PASSWORD`, `LEDGER_DB_SIMULATOR_PASSWORD` de los trabajos | la contraseña del rol de cada servicio, que ponen los trabajos (ADR 176) |
| `secrets.ledgerSealingKeys`, `secrets.railSealingKeys` | `LEDGER_SECRETS_KEYS`, `RAIL_SECRETS_KEYS` | las claves que cifran los secretos que el producto vuelve a leer |
| `secrets.workerOperationsToken` | `LEDGER_WORKER_OPERATIONSTOKEN` | el token de las operaciones del worker (ADR 178) |
| `secrets.apiKafkaPassword`, `secrets.workerKafkaPassword` (con `SASL_SSL`) | — | el `LEDGER_KAFKA_PASSWORD` de la API y el del worker |
| `secrets.railSigningSecret` (opcional) | `LEDGER_RAIL_SIGNING_SECRET` de los trabajos | la antigua raíz de firma del riel (ADR 174) |
| `telemetry.enabled`, `telemetry.otlpEndpoint` | `TELEMETRY_EXPORT_ENABLED` (`make obs-up`), `TELEMETRY_OTLP_ENDPOINT` | con la telemetría y las políticas de red encendidas, `networkPolicy.telemetry.to` debe nombrar los pods del colector, el único par hacia el que sale la telemetría |
| `rail.url`, `bank.url` | `LEDGER_PAYMENTS_RAIL_URL`, `LEDGER_PAYOUTS_BANK_URL` | el riel y el banco; el Service del simulador cuando está desplegado |
| `rail.inboundUrl` | `LEDGER_PAYMENTS_RAIL_INBOUNDURL` | por dónde el riel llega al libro mayor, por defecto el Service de la API; su host fija el `RAIL_PARTICIPANTHOSTS` del simulador |
| `migrations.*` | los trabajos `migrate` y `simulator-migrate` (256 MB cada uno) | sus recursos, sus intentos y su plazo |
| `api.replicas`, `api.resources` | un `api` (`mem_limit: 768m`); dos en la pila de pruebas | las instancias de la API y sus recursos |
| `api.trustedProxies` | `LEDGER_TRUSTED_PROXIES` | los proxies en cuya dirección reenviada confía la API (ADR 155) |
| `api.secureCookies` | `LEDGER_IDENTITY_SESSION_COOKIE_SECURE: "false"` | el parámetro de TLS de las cookies (ADR 158): encendido por defecto en el chart |
| `worker.consumers` | `LEDGER_EVENTS_CONSUMERS_NAMES` | los consumidores que corre el worker principal; todos, cuando está vacío |
| `worker.groups` | `stack-worker-webhooks` y `stack-worker-reconciliation`, de la pila de pruebas | más workers; cada uno corre los consumidores que nombra (ADR 144) |
| `worker.replicas`, `worker.resources` | un `worker` (`mem_limit: 768m`) | las instancias del worker principal y los recursos de cada worker |
| `web.replicas`, `web.resources` | un `web` (`mem_limit: 64m`) | los servidores web del panel y sus recursos |
| `web.resolver` | `resolver 127.0.0.11` (el DNS de Docker) en `web/nginx/conf.d/upstreams.conf` | el servicio DNS del clúster, al que el servidor web del panel le pregunta por la API |
| `simulator.enabled`, `simulator.resources` | `simulator` (`mem_limit: 768m`), siempre en la pila local | el riel y el banco simulados, solo para una demostración |
| `networkPolicy.*` | — (las redes de compose) | quién puede hablar con quién: los pares de la base de datos, de Kafka y del colector (el del colector, obligatorio con la telemetría y las políticas encendidas), y quienes llaman al panel y a la API |
| `clusterDomain` | — | el dominio del clúster, para el nombre completo del Service de la API que usa el panel |
| `versionChange.strategy` | — | `rolling` (Deployments, un pod a la vez; el valor por defecto) o `blueGreen` (Rollouts de Argo Rollouts, que debe estar instalado) |
| `versionChange.blueGreen.prometheus` | — | el Prometheus al que preguntan los análisis, por su URL; obligatorio en la forma azul-verde |
| `versionChange.blueGreen.beforeSeconds` | — | cuánto tiempo corre el tráfico de prueba de las comprobaciones contra la versión nueva antes del paso a la versión nueva (300) |
| `versionChange.blueGreen.after.*` | — | el análisis posterior al paso a la versión nueva: cada `intervalSeconds` (60) sobre los últimos `windowSeconds` (300), `count` veces (10) |
| `versionChange.blueGreen.checks.*` | — | el tráfico de prueba: asientos por segundo (`perSecond`, 2), el Secret con su token y sus cuentas, su imagen y sus recursos |

El chart también fija estas, como lo hace compose: `TZ` (UTC) y `LEDGER_WEBHOOKS_INTERNALRECEIVERS`, el Service del
simulador, solo en un clúster local con el simulador (compose: `simulator,stack-tests`).

El endurecimiento de compose (`x-hardened`) es el contexto de seguridad de cada contenedor
([ADR 177](../adr/0177-containers-run-without-privileges-on-read-only-file-systems.md)): `read_only` es un sistema de
archivos raíz de solo lectura, con `/tmp` en memoria (el `tmpfs` de compose); `cap_drop: [ALL]` quita todas las
capacidades; `no-new-privileges` prohíbe escalar privilegios; `user` es el usuario de la imagen, por número; y el
perfil de llamadas al sistema por defecto del runtime. El `pids_limit` de compose no tiene campo en un pod: es el
`podPidsLimit` del kubelet. El `restart: "no"` de compose tampoco tiene equivalente: el clúster reinicia los pods de un
Deployment o de un Rollout.

## Dos versiones a la vez

Con `versionChange.strategy: blueGreen` ([ADR 225](../adr/0225-versions-change-blue-green-not-by-percentages.md),
[ADR 226](../adr/0226-argo-rollouts-as-the-controller-of-the-changes.md)), la API, el worker, el panel y el simulador
son Rollouts con los mismos pods, sondas, límites, contextos de seguridad y políticas de red que los Deployments. Una
versión nueva sube completa al lado de la que sirve: el Service de la API, `payments-ledger-api`, se queda con la
versión que sirve; `payments-ledger-api-preview` llega a la nueva, y ninguna entrada lo hace. [Cambios de versión](versions.md)
dice cómo se mide la versión nueva, cómo toma el tráfico y cómo lo devuelve.

Los presupuestos de interrupciones y el reparto entre nodos son los mismos que en la forma gradual. En un nodo, la forma
azul-verde del clúster local corre una réplica por servicio, lo que no pone a prueba a ninguno de los dos; en tres, dos
de la API y del panel, y [un experimento de caos](chaos.md#drain) vacía un nodo en medio de un cambio. En el clúster
local, los cambios tienen sus propios comandos ([Cambios de versión](versions.md)).

## Rotar un secreto

Cambia el Secret y luego haz una actualización: su trabajo de migración pone las contraseñas de los roles y vuelve a cifrar
con la clave activa. Una clave activa nueva (`sealing.*`) es un valor, así que los pods de los servicios se reemplazan
con ella; si solo cambia el Secret, no lo ven los pods que ya están corriendo, que lo leen al arrancar: reinícialos
después de la actualización (`kubectl rollout restart deployment --namespace payments-ledger`).

## Lo que queda afuera

La entrada con TLS, la observabilidad que recibe la telemetría y el controlador de los cambios de versión son del
entorno, no del chart ([ADR 190](../adr/0190-the-charts-shape-and-what-it-leaves-outside.md)): los del clúster local
están en el [ADR 201](../adr/0201-an-https-entrance-of-the-environments-own.md), el
[ADR 217](../adr/0217-the-observability-inside-the-local-cluster.md) y el
[ADR 226](../adr/0226-argo-rollouts-as-the-controller-of-the-changes.md). El [entorno de la nube](cloud.md), que está
descrito y nunca se ha aplicado, usa los mismos tres, detrás de un balanceador de carga.
