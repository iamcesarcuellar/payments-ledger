# Las operaciones que mueven dinero están lentas

[English](../../../operations/runbooks/money-latency.md) <!-- source: sha256 8414b37794d6ffc6 -->

Para quien opera el producto: qué significan las alertas de abajo, cómo confirmarlas, qué hacer y cómo saber que
ya pasó.

Alertas: `MoneyLatencyBudgetFastBurn`, `MoneyLatencyBudgetSlowBurn`

Gravedad: critical para el consumo rápido, warning para el consumo lento.

## Qué significa

El objetivo money-latency juzga las operaciones que movieron dinero: las de las rutas de
[money-availability](money-availability.md), respondidas con éxito (2xx). El 99 % de ellas debe responderse en medio
segundo o menos, a lo largo de 28 días ([objetivos](../objectives.md)).

- La alerta del consumo rápido se dispara cuando más del 14,4 % de ellas tardó más de medio segundo, en la
  última hora y en los últimos 5 minutos.
- La del consumo lento se dispara por encima del 6 %, en las últimas 6 horas y en los últimos 30 minutos.

[Alertas](../alerts.md#a-partir-de-los-objetivos) dice qué tan rápido gasta cada una el presupuesto de 28 días.

El tiempo es el de la API, desde que llega una solicitud hasta su respuesta. Dentro de ese tiempo, los reembolsos y
las devoluciones esperan la respuesta del riel. Cada operación espera una conexión a la base de datos, sus
bloqueos y sus sentencias; las operaciones sobre la misma billetera se turnan sobre su saldo, así que una
ráfaga sobre una billetera hace fila por diseño.

## Cómo se confirma

1. Abre Grafana en <http://127.0.0.1:8703>, carpeta Payments ledger: Ledger overview, luego Money path para las
   rutas lentas, Dependencies para lo que espera la API, y Processes para la memoria, la CPU y las pausas de cada
   servicio.
2. En Explore, con Prometheus, la proporción de respuestas lentas en las ventanas del consumo rápido, frente a su
   umbral de 0,144 (las del consumo lento, `slow_short` y `slow_long`, frente a 0,06):

   ```
   slo:error_ratio:fast_short{slo="money-latency"}
   slo:error_ratio:fast_long{slo="money-latency"}
   ```

   El percentil 99 de cada ruta:

   ```
   histogram_quantile(0.99, sum by (le, http_route) (rate(http_server_request_duration_seconds_bucket{http_request_method="POST", http_response_status_code=~"2.."}[5m])))
   ```

3. En qué se va el tiempo. El colector guarda cada traza de más de medio segundo; en Explore, con Tempo,
   `{ resource.service.name = "ledger-api" && kind = server && duration > 500ms }`. Sus spans muestran cada
   sentencia SQL y cada llamada al riel o al banco, con su tiempo.
4. Las solicitudes que esperan una conexión, `max by (service_name) (hikaricp_connections_pending)` por encima de 0,
   son el caso de [Un servicio espera conexiones a la base de datos](database-connections-exhausted.md). Cuando la
   causa es la base de datos, en el panel, la pantalla Salud del sistema (<http://127.0.0.1:8701/health>) también
   muestra que los trabajos y los consumidores del worker se atrasan.

## Qué hacer

- **Un cambio de versión acaba de quedar en firme**, en la forma azul-verde del clúster local
  (`make cluster-versions`): su análisis posterior deja pasar una versión que es lenta con menos frecuencia que la
  que marca el umbral del consumo rápido. [Vuelve atrás a mano](../versions.md#volver-atrás-a-mano) y luego
  investiga la versión nueva por sus señales, que llevan `service_version`.
- **El riel está lento**: los reembolsos y las devoluciones lo esperan. Mira si en la sección Simulador del panel
  hay encendida una falla simulada de lentitud, y apaga la que nadie haya querido encender;
  `docker compose logs --since=15m simulator` muestra lo que el simulador escribió en su registro.
- **La base de datos está lenta**: los spans de SQL de las trazas lentas nombran las sentencias, y
  `docker compose logs --since=15m postgres` muestra lo que PostgreSQL escribió en su registro. Una sentencia más
  lenta de lo que debería es un defecto: guarda su traza.
- **A un proceso le falta memoria o CPU**: en Processes, un heap cerca de su límite y pausas largas del recolector
  de basura vuelven lenta cada solicitud; busca qué creció. Otra cosa que corra en la máquina, como otra pila o
  una corrida de las pruebas, le quita CPU a la pila: una pila a la vez.
- **Una billetera recibe una ráfaga**: por diseño, sus operaciones se turnan, y pasa cuando la ráfaga termina.

## Cómo saber que ya pasó

- El percentil 99 de cada ruta vuelve a estar por debajo de medio segundo.
- `slo:error_ratio:fast_short{slo="money-latency"}` baja de 0,144, y la alerta del consumo rápido se resuelve en
  cuestión de minutos; la del consumo lento se resuelve cuando `slo:error_ratio:slow_short{slo="money-latency"}`
  baja de 0,06, en media hora como máximo.
- En Explore, con Loki, `{service_name="alert-receiver"} |= "MoneyLatencyBudget"` muestra la resolución.
- `slo:error_budget:remaining{slo="money-latency"}` dice la parte del presupuesto de 28 días que todavía queda:
  1, intacto; 0, gastado; por debajo de 0, gastado de más.

## Qué no hacer

- No subas el umbral de medio segundo ni bajes el objetivo para acallar la alerta, y no la desactives.
- No acortes el tiempo que la API espera al riel para que responda antes: una operación cortada se responde
  como pendiente, y el worker le pregunta al riel cómo terminó.
- No termines sesiones de la base de datos ni cambies datos con SQL para despejar el camino.
