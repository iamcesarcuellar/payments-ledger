# Las operaciones que mueven dinero fallan

[English](../../../operations/runbooks/money-availability.md) <!-- source: sha256 bcff453e2d7d8ac9 -->

Para quien opera el producto: qué significan las alertas de abajo, cómo confirmarlas, qué hacer y cómo saber que ya
pasó.

Alertas: `MoneyAvailabilityBudgetFastBurn`, `MoneyAvailabilityBudgetSlowBurn`

Gravedad: critical para el consumo rápido, warning para el consumo lento.

## Qué significa

El objetivo money-availability juzga las once [operaciones que mueven dinero](../objectives.md#cómo-se-mide-cada-uno),
entre ellas los mensajes del riel al libro mayor (`/rail/v1/transfers` y `/rail/v1/status-reports`). De las que no se
rechazan por un error propio de quien llama (4xx), el 99,9 % debe responderse sin un error del servidor (5xx) en
28 días.

- El consumo rápido se dispara cuando los errores del servidor gastan ese presupuesto a más de 14,4 veces su ritmo, en
  la última hora y en los últimos 5 minutos.
- El consumo lento se dispara a más de 6 veces su ritmo, en las últimas 6 horas y en los últimos 30 minutos.

[Alertas](../alerts.md#a-partir-de-los-objetivos) dice qué tan rápido gasta cada uno el presupuesto de 28 días.

En las operaciones que juzga este objetivo, un error del servidor es `internal-error` (500, una falla inesperada,
registrada con la traza de la solicitud) ([tipos de problema](../../../api/problems.md)). Una API caída no responde nada y
no registra nada, así que este objetivo no la ve: `docker compose ps --all` sí la ve.

## Cómo confirmarlo

1. Abre Grafana en <http://127.0.0.1:8703>, carpeta Payments ledger: Ledger overview y luego Money path, para ver las
   operaciones por estado y desde cuándo terminan en errores del servidor.
2. En Explore, con Prometheus, la proporción de errores del servidor en las ventanas del consumo rápido, frente a su
   umbral de 0,0144 (las del consumo lento, `slow_short` y `slow_long`, frente a 0,006):

   ```
   slo:error_ratio:fast_short{slo="money-availability"}
   slo:error_ratio:fast_long{slo="money-availability"}
   ```

   Qué rutas POST de cualquier servicio responden errores del servidor, y con qué estado:

   ```
   sum by (http_route, http_response_status_code) (rate(http_server_request_duration_seconds_count{http_request_method="POST", http_response_status_code=~"5.."}[5m]))
   ```

3. Por qué. El colector guarda la traza de cada operación de dinero y de cada error; en Explore, con Tempo,
   `{ resource.service.name = "ledger-api" && status = error }`. La API registra cada falla inesperada con el
   identificador de su traza; en Explore, con Loki, `{service_name="ledger-api"} | severity_text = "ERROR"`.
4. Qué está corriendo: `docker compose ps --all` lista cada contenedor de la pila y cómo terminó. La pantalla Salud del
   sistema del panel (<http://127.0.0.1:8701/health>) muestra si el worker, sus trabajos y los eventos van al día.

## Qué hacer

- **Un cambio de versión acaba de quedar en firme**, en la forma azul-verde del clúster local
  (`make cluster-versions`): su análisis posterior deja pasar una versión que falla más despacio que el umbral del
  consumo rápido. [Vuelve atrás a mano](../versions.md#volver-atrás-a-mano), y luego investiga la versión nueva por sus
  señales, que llevan `service_version`.
- **`internal-error`**: lee la falla registrada y su traza.
  - La base de datos se detuvo o se niega a atender: `docker compose ps --all postgres`,
    `docker compose logs --since=15m postgres`. Una base de datos detenida vuelve a arrancar con `make up`, y los
    servicios se conectan otra vez por sí solos.
  - Las solicitudes esperan una conexión:
    [Un servicio espera conexiones a la base de datos](database-connections-exhausted.md).
  - A un contenedor que terminó con el código 137 lo mataron por su memoria: si es la API, el worker o el simulador,
    lee la memoria de su JVM en el tablero Processes, y guarda lo que muestra, antes de arrancarlo otra vez con
    `make up`.
  - Cualquier otra cosa es un defecto: guarda el identificador de la traza, la ruta y la línea del registro, y
    corrígelo en el código.

## Cómo saber que ya pasó

- Ninguna de las once rutas del objetivo está por encima de 0 en la consulta de rutas y estados de los últimos
  5 minutos.
- `slo:error_ratio:fast_short{slo="money-availability"}` baja de 0,0144, y el consumo rápido se resuelve a los pocos
  minutos del fin de la falla; el consumo lento se resuelve cuando
  `slo:error_ratio:slow_short{slo="money-availability"}` baja de 0,006, en media hora como máximo.
- El receptor de prueba local guarda la resolución: en Explore, con Loki,
  `{service_name="alert-receiver"} |= "MoneyAvailabilityBudget"` muestra una notificación cuyo `status` es `resolved`.
- `slo:error_budget:remaining{slo="money-availability"}` dice qué parte del presupuesto de 28 días queda todavía:
  1, intacto; 0, gastado; por debajo de 0, gastado de más. Lo que gastó el incidente sigue gastado hasta que pasen esos
  días.

## Qué no hacer

- No repitas un reembolso, una devolución o una dispersión con una clave de idempotencia nueva: una clave nueva es una
  operación nueva, y el worker completa con el riel los reembolsos y las devoluciones que el riel pueda haber liquidado.
  Un programa cliente que reintenta envía la misma clave.
- No escribas en las tablas del libro mayor para terminar una operación a mano.
- No bajes el objetivo, ni apagues la alerta, para acallarla.
- No arranques un contenedor que termina una y otra vez: primero averigua por qué termina.
