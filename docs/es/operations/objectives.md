# Objetivos

[English](../../operations/objectives.md) <!-- source: sha256 6e17f363cbd7a814 -->

A qué apunta el producto, dicho desde el lado de quien lo usa: que mover dinero funcione y sea rápido,
que cada hecho llegue a tiempo a sus lectores y que los trabajos de fondo sigan corriendo. Para quien lo opera o
juzga una versión nueva. Cada objetivo es una meta con su indicador, su ventana y su presupuesto de errores, que
Prometheus calcula a partir de señales que emiten los servicios
([ADR 209](../adr/0209-objectives-their-targets-and-their-windows.md)). Son metas, no resultados: las cifras de
abajo dicen contra qué se mide el producto, nunca lo que logró.

Las reglas están en [`deploy/observability/rules/objectives.yaml`](../../../deploy/observability/rules/objectives.yaml) y
las ventanas, en [`deploy/observability/windows/operating.yaml`](../../../deploy/observability/windows/operating.yaml);
esta página dice lo mismo en palabras, y `ObservabilityAsCodeTest` falla cuando los objetivos, las metas,
la ventana o los porcentajes del presupuesto de la tabla no coinciden con las reglas. El tablero *Ledger overview*,
en la carpeta Payments ledger de Grafana, muestra cada objetivo y la parte de su presupuesto que queda; las alertas
que los leen están en [alerts.md](alerts.md).

## Los objetivos

| Objetivo | Lo que obtiene el usuario | Indicador: eventos buenos / eventos juzgados | Meta | Ventana | Presupuesto de errores |
|---|---|---|---|---|---|
| `money-availability` | Una operación que mueve dinero recibe respuesta sin un error del servidor. | Solicitudes a las operaciones que mueven dinero respondidas sin un 5xx / esas solicitudes, sin las rechazadas por un error propio de quien llama (4xx). | 99,9 % | 28 días | 0,1 % de esas solicitudes: todas fallando durante 40 min 19 s |
| `money-latency` | Una operación que movió dinero recibió respuesta en medio segundo o menos. | Solicitudes a las operaciones que mueven dinero respondidas con 2xx en 0,5 s o menos / las respondidas con 2xx. | 99 % | 28 días | 1 % de esas solicitudes: todas lentas durante 6 h 43 min |
| `event-delivery` | Un hecho llega a los lectores de sus eventos a más tardar 30 segundos después de la transacción que lo registró. | Eventos que un consumidor aplicó a más tardar 30 s después de registrarse / eventos que aplicaron los consumidores, fuera de una reconstrucción o de un reprocesamiento de un tópico de fallidos. | 99 % | 28 días | 1 % de esos eventos: todos tardíos durante 6 h 43 min |
| `event-backlog` | La bandeja de salida y cada consumidor van al día. | Momentos, medidos cada 15 s, en que ni la bandeja de salida ni ningún consumidor pide atención ni está mal / momentos medidos. | 99,5 % | 28 días | 0,5 % del tiempo: 3 h 21 min 36 s |
| `background-work` | Los trabajos de fondo (incorporar deltas a los saldos, vencer reservas, sellar, liquidar con el riel pagos, devoluciones y reembolsos, dispersar, entregar webhooks, conciliar, evaluar las invariantes) corren y están al día, y ninguna invariante deja de cumplirse. | Momentos, medidos cada 15 s, en que ningún trabajo de fondo está mal y ninguna invariante deja de cumplirse / momentos medidos. | 99 % | 28 días | 1 % del tiempo: 6 h 43 min |

## Cómo se mide cada uno

**Las operaciones que mueven dinero** son once, cada una por `POST`: registrar, reversar y reservar dinero;
capturar y liberar una reserva; reembolsar y devolver un pago; solicitar y cancelar una dispersión;
y los dos mensajes del riel, un pago entrante y el estado de uno enviado (`MoneyOperations` en el código).
Las listas que comparten una ruta son lecturas, y no se juzgan. Sus solicitudes las mide
`http.server.request.duration` de los servicios, que solo en estas operaciones tiene buckets, entre ellos el de
medio segundo ([ADR 207](../adr/0207-the-model-of-the-signals-names-units-labels-and-a-cap-on-series.md)).

- `money-availability` cuenta una solicitud como buena salvo que el servidor la haya respondido con un 5xx.
  Un 4xx es un error propio de quien llama, y no se juzga en absoluto: un programa cliente que envía un monto
  equivocado no gasta el presupuesto. Una solicitud que falla antes de que se elija su controlador, en la puerta,
  cuenta de todos modos bajo la ruta a la que se envió (`TelemetryConfiguration`).
- `money-latency` juzga solo las solicitudes respondidas con 2xx, y cuenta como buenas las que tardaron como mucho
  0,5 s en el servidor.

**Los eventos** se miden donde tienen efecto: cada consumidor anota, por cada evento que aplica por primera vez
fuera de una reconstrucción o de un reprocesamiento de su tópico de fallidos, el tiempo desde que el evento se
registró (en la transacción de su hecho) hasta su efecto, `ledger.events.delivery.delay`, en buckets de
1, 5, 10, 30, 60 y 300 s. Cuentan la espera del publicador, Kafka y cada reintento. Una reconstrucción vuelve a
aplicar eventos viejos a propósito, y queda por fuera.

**Ir al día y los trabajos de fondo** se juzgan a partir de la salud del sistema, el cálculo que muestra la pantalla
de salud del panel (`ledger.health.state`, 0 bien, 1 atención, 2 mal,
[ADR 218](../adr/0218-the-panel-and-the-dashboards-read-one-computation-of-health.md)):

- `event-backlog` cuenta un momento como malo cuando la bandeja de salida o algún consumidor pide atención o está
  mal: un evento más viejo que los umbrales de la bandeja de salida espera para enviarse, o un consumidor
  va atrasado, reintenta, guarda eventos fallidos o no está medido.
- `background-work` cuenta un momento como malo cuando algún trabajo de fondo está mal (tarde, sin medir o
  sin un éxito por más tiempo que su umbral) o cuando alguna invariante no se cumple (`ledger.invariants.failing`).

Un momento que nadie midió (con la API caída, o con el propio contenedor de observabilidad caído) no lo juzgan estos
dos; el tablero Processes muestra cuántos procesos de cada servicio reportaron en los últimos cinco minutos.

## Los presupuestos y las alertas que los vigilan

Dos alertas vigilan cada presupuesto de errores, una para el consumo rápido y otra para el consumo lento
([ADR 212](../adr/0212-alerts-by-the-spending-of-the-budget-and-a-few-by-cause.md)): en
[alertas](alerts.md#a-partir-de-los-objetivos) se dice cómo se arma cada una.

## Durante un cambio de versión

En la forma azul-verde del clúster local, los análisis de un cambio de versión juzgan estos indicadores
con el umbral del consumo rápido ([cambios de versión](versions.md),
[ADR 228](../adr/0228-what-the-analyses-measure-and-their-thresholds.md)); cada serie nombra la versión que
la emitió, [`service_version`](signals.md#etiquetas), así que un tablero puede distinguir las dos versiones mientras
ambas corren.

## En el ensayo de las alertas

`make test-alerts` corre las mismas metas, reglas y alertas en una pila de pruebas, con ventanas de minutos
en vez de horas ([alertas](alerts.md#las-mismas-reglas-en-la-operación-y-en-el-ensayo),
[ADR 213](../adr/0213-a-rehearsal-of-the-alerts-against-the-real-stack.md)).

## Lo que los objetivos no dicen

- Son metas para el producto, fijadas antes de que haya tenido ningún tráfico real: ninguna cifra de esta página es
  una disponibilidad o una latencia medida.
- Juzgan el lado del servidor. El tiempo que un programa cliente espera en su propia red, y la velocidad del propio
  panel, no hacen parte de ellos.
- Las lecturas (extractos, movimientos, reportes) no se juzgan: no mueven dinero.
