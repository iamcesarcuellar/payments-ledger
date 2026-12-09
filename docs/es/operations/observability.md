# Observabilidad

[English](../../operations/observability.md) <!-- source: sha256 e65b2316471ecd91 -->

Cómo ver el producto mientras trabaja: sus registros, métricas, trazas, tableros y alertas. Para quien lo opera.

Los servicios siempre escriben sus registros en JSON en la salida de sus contenedores, y siempre llevan el contexto de
las trazas. Las métricas, las trazas y los registros salen de ellos solo mientras el perfil de observabilidad está
encendido: entonces van por OTLP a un solo contenedor, `grafana/otel-lgtm`, que tiene un colector de OpenTelemetry,
Prometheus, Tempo, Loki y Grafana, con un Alertmanager a su lado (ADR 216). Con el perfil apagado, los servicios no
exportan nada ni gastan nada en eso (ADR 210), y el panel funciona igual: su pantalla Salud del sistema lee la base de
datos, nunca una métrica (ADR 218).

El contenedor corre los objetivos de este repositorio ([objetivos](objectives.md)), sus alertas ([alertas](alerts.md)),
cada una con el nombre de su guía de respuesta ([guías de respuesta](runbooks)), y seis tableros; los parámetros del
colector, de Prometheus, de Tempo y de Loki y el aprovisionamiento de Grafana están en `deploy/observability`, y la
conservación de los datos de Prometheus, el resto de los parámetros de Grafana y los dos interruptores de Pyroscope, en
`compose.yaml`. Las señales en sí están listadas en [señales](signals.md).

## Encenderla y apagarla

```sh
make up        # the stack, with no observability
make obs-up    # the observability container and its Alertmanager; the services restart exporting to them
make demo      # some activity to look at
make obs-down  # both stop and the services stop exporting; the data stays in the volume observability-data
```

`make obs-up` espera hasta que cada contenedor que tiene una comprobación de salud esté sano. Fija `LEDGER_TELEMETRY`,
que compose les pasa a los servicios como `TELEMETRY_EXPORT_ENABLED` ([configuración](configuration.md)). Es una
herramienta para una sesión, y nunca se deja corriendo: `make down` la detiene con el resto, y `make clean` también
borra su volumen. El contenedor tiene un límite de 2 GB de memoria, que comparten sus seis programas; el colector, Tempo
y Loki tienen topes para rechazar datos antes que pasarse de ella, y una prueba falla cuando los servicios exportan más
series que su tope (ADR 207 y 216); el contenedor guarda sus datos en el volumen del proyecto `observability-data`: las
métricas por 30 días y nunca más de 1 GB, las trazas por 3 días y los registros por 7; Pyroscope, que la imagen arranca
y que nada aquí usa, no guarda nada. Ninguno de sus programas le informa a nadie de su uso.

En el clúster local, la misma imagen, los mismos tableros y las mismas reglas corren dentro del clúster cuando este se
crea con `CLUSTER_OBSERVABILITY=on` o con `CLUSTER_BLUE_GREEN=on` ([el clúster local](cluster.md)).

## Qué abrir

Grafana está en <http://127.0.0.1:8703>, abierto para mirar y explorar sin iniciar sesión; nada de lo que se cambie en
la pantalla se guarda. Su página de inicio es el tablero Ledger overview, y la carpeta Payments ledger tiene los seis:

| Tablero | La pregunta que responde | Lo que muestra |
| --- | --- | --- |
| Ledger overview | ¿Está sano? | Cada objetivo con lo que le queda de su presupuesto de errores y qué tan rápido se consume, las alertas disparadas, y el peor estado de cada parte de la salud del sistema. |
| Money path | ¿Funcionan las operaciones que mueven dinero, y son rápidas? | Las solicitudes por segundo, por estado y por ruta, la proporción de errores del servidor y de rechazos por error de quien llama, la proporción respondida en medio segundo o menos, la latencia de cada ruta, y las llamadas al riel y al banco simulados. |
| Events | ¿Llegan a tiempo los eventos? | La bandeja de salida (lo que espera, la edad de lo más antiguo, los carriles detenidos), el atraso de cada consumidor, los reintentos y los eventos fallidos, la demora desde la transacción hasta cada consumidor, y la proyección de movimientos. |
| Background work | ¿Corren los trabajos de fondo, y van al día? | El estado de cada trabajo, ocho tipos de trabajo en espera y la edad del más antiguo en cuatro de ellos, las invariantes que no se cumplen, los archivos de la conciliación que esperan y su diferencia abierta más antigua, las corridas y los tiempos de cada tarea programada, y las corridas programadas que fallaron. |
| Dependencies | ¿Cómo están la base de datos y Kafka? | El pool de conexiones de cada servicio (en uso, inactivas, en espera, tiempos límite), el tiempo para obtener una conexión y para ejecutar una sentencia, las llamadas al riel y al banco simulados, y Kafka como lo ven el publicador y los consumidores. |
| Processes | ¿Cómo está cada proceso? | La memoria y su límite, las pausas de la recolección de basura, el procesador, los hilos, los archivos abiertos y las líneas del registro por nivel, de cada servicio y cada instancia. |

Explore lee directamente los tres almacenes:

- **Prometheus**: cada métrica, y las series grabadas de los objetivos (`slo:error_ratio:fast_short`,
  `slo:error_budget:remaining` y las demás, [objetivos](objectives.md)). `ALERTS` lista las alertas pendientes o
  disparadas.
- **Tempo**: las trazas que conservó el colector. Conserva cada traza de una operación que mueve dinero, cada traza con
  un error y cada traza de más de medio segundo, y una décima parte del resto (ADR 210). La traza de un pago cruza la
  solicitud, sus sentencias SQL, la bandeja de salida,
  Kafka y cada consumidor: `{ resource.service.name = "ledger-api" && name =
  "POST /rail/v1/transfers" }` encuentra una, y sus spans `publish ledger.movements.v1` y `process ledger.movements.v1`
  muestran adónde fue el evento.
- **Loki**: los registros de los servicios, `{service_name="ledger-api"}`, cada uno con su identificador de traza: un
  registro abre su traza, y un span abre sus registros. Las notificaciones de las alertas también están ahí,
  `{service_name="alert-receiver"}` ([alertas](alerts.md)).

De una métrica a una traza: las gráficas de latencia del tablero Money path muestran exemplars, los puntos sobre las
líneas, cada uno una solicitud con su identificador de traza; un punto abre su traza en Tempo.

## Lo que muestra una pila sin actividad

Justo después de `make obs-up`, los tableros se llenan en menos de un minuto: los servicios envían sus métricas cada 15
segundos, y una tasa necesita dos envíos. Sin actividad, las solicitudes y los eventos por segundo están en cero, y los
presupuestos de errores quedan intactos: un objetivo juzga solo lo que pasó (ADR 209). `make demo` hace pagos,
reembolsos, reservas, dispersiones y sus eventos, que luego muestran los tableros Money path y Events.

La pantalla Salud del sistema del panel (<http://127.0.0.1:8701/health>) y los estados de los tableros dicen lo mismo:
el medidor `ledger.health.state` exporta el cálculo que lee la pantalla (ADR 218).

## Alertas

Prometheus evalúa las alertas, y Alertmanager envía cada notificación, tanto de alertas disparadas como resueltas, a un
receptor de prueba local que la guarda en Loki: nada sale de la máquina y a ninguna persona se le avisa
([cómo viajan las notificaciones](alerts.md#cómo-viajan-las-notificaciones)).

Para ver algunas dispararse y resolverse en la pila de desarrollo, con la observabilidad encendida, detén el worker unos
minutos:

```sh
docker compose stop worker    # its jobs and consumers stop, and their last measurements grow old
docker compose start worker
```

Cuando las últimas mediciones tienen un minuto de antigüedad, la salud del sistema da por malos todos los trabajos y
todos los consumidores, y un minuto después se disparan `SealsNotAdvancing` y `ReconciliationNotRunning`. Las alertas
de consumo de los objetivos event-backlog y background-work siguen en cuestión de minutos: qué tan pronto depende de
cuánto de sus ventanas haya medido la observabilidad. El tablero Ledger overview muestra cómo los estados se ponen
en rojo y aparecen las alertas; en Explore, Loki, `{service_name="alert-receiver"} | json | status = "firing"` muestra
las notificaciones. Cuando el worker vuelve, sus primeras mediciones ponen los estados en verde: las alertas por causa
se resuelven en un minuto o dos, las de consumo rápido cuando su ventana de 5 minutos queda limpia y las de consumo
lento cuando queda limpia su ventana de 30 minutos, cada una con una notificación cuyo `status` es `resolved`.
El ensayo (`make test-alerts`) comprueba el mismo camino para cada alerta, con ventanas más cortas.

## Las comprobaciones

Lo que prueba los objetivos, los tableros y las alertas está en [pruebas](../testing.md#la-observabilidad), y los
comandos, en [su grupo](../commands.md#pruébalo).
