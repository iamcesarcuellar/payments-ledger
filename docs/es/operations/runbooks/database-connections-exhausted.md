# Un servicio espera conexiones a la base de datos

[English](../../../operations/runbooks/database-connections-exhausted.md) <!-- source: sha256 da843c7a68491906 -->

Para quien opera el producto: qué significa la alerta de abajo, cómo confirmarla, qué hacer y cómo saber que ya pasó.

Alertas: `DatabaseConnectionsExhausted`

Gravedad: critical.

## Qué significa

Cada servicio Java habla con PostgreSQL a través de un pool de conexiones: 20 para la API (`ledger-api`), 8 para el
worker (`ledger-worker`) y 10 para el simulador (`rail-simulator`). Cuando todas las conexiones de un pool están
ocupadas, la siguiente solicitud espera una, y falla si pasa el tiempo límite de conexión del pool. La alerta se
dispara cuando las solicitudes de un servicio llevan un minuto esperando, identificada por `service_name`.

Mientras el pool de la API está ocupado, las operaciones que mueven dinero están lentas y luego fallan, y
[los objetivos del dinero](money-availability.md) consumen su presupuesto; mientras lo está el del worker, sus
consumidores y sus trabajos se atrasan.

Qué ocupa las conexiones: sentencias o bloqueos que duran más de lo normal, de modo que cada solicitud retiene su
conexión por más tiempo; más carga de la que el pool atiende a ese ritmo; las rondas del publicador, cada una
con una conexión retenida mientras Kafka confirma, y por más tiempo cuando Kafka está lento
([ADR 74](../../adr/0074-the-relay-keeps-the-order-of-each-key.md)); o una base de datos que está lenta por sí
misma. En la pila local, PostgreSQL admite 60 conexiones, más que los tres pools juntos.

## Cómo se confirma

1. Abre Grafana en <http://127.0.0.1:8703>, carpeta Payments ledger: Dependencies para los pools, Processes para
   cada servicio.
2. En Explore, con Prometheus, por servicio, las solicitudes en espera, las conexiones en uso y el tamaño del pool:

   ```
   max by (service_name) (hikaricp_connections_pending)
   max by (service_name) (hikaricp_connections_active)
   max by (service_name) (hikaricp_connections_max)
   ```

3. Una solicitud que dejó de esperar queda en el registro, con la excepción junto al mensaje. En Explore, con Loki,
   `{service_name="ledger-api"} | severity_text =~ "WARN|ERROR"`, o lo mismo para `ledger-worker` y `rail-simulator`.
4. Qué retiene las conexiones: las trazas lentas, en Explore, con Tempo,
   `{ resource.service.name = "ledger-api" && duration > 500ms }`; sus spans de SQL nombran las sentencias y su
   tiempo.
5. Cuando el pool ocupado es el del worker, en el panel, la pantalla Salud del sistema
   (<http://127.0.0.1:8701/health>) muestra que sus consumidores y sus trabajos se atrasan.

## Qué hacer

- **La base de datos está lenta o se está reiniciando**: `docker compose ps --all postgres` y
  `docker compose logs --since=15m postgres`. Una base de datos detenida vuelve a arrancar con `make up`, y los
  pools se vuelven a conectar por sí solos.
- **Kafka está lento, y las rondas del publicador retienen conexiones**: mira si está en ejecución y responde
  (`docker compose ps --all kafka`, `docker compose logs --since=15m kafka`);
  [Los eventos llegan tarde a sus consumidores](event-delivery.md) cubre el resto.
- **Una sentencia o un bloqueo detiene al resto**: las trazas lentas dicen cuál es. Por diseño, las operaciones
  sobre una billetera se turnan sobre su saldo, y una ráfaga sobre una billetera pasa cuando termina. Una sentencia
  más lenta de lo que debería es un defecto: guarda su traza.
- **Más carga de la que admite el tamaño de la pila**: pasa cuando la carga termina. Volver a dimensionar los
  pools, en `spring.datasource.hikari.maximum-pool-size` de cada servicio, con `max_connections` de PostgreSQL
  por encima de todos los pools juntos, es un cambio que se revisa y se despliega, no un paso en medio de un
  incidente.
- **Un pool sigue lleno sin carga y sin ninguna sentencia en ejecución**: guarda las líneas del registro y las
  trazas, y luego reinicia solo ese servicio, por ejemplo `docker compose restart worker`. Lo que estaba en curso
  se deshace con un rollback, o el worker lo completa después, como cuando las pruebas de la pila matan un proceso
  bajo carga.

## Cómo saber que ya pasó

- `max by (service_name) (hikaricp_connections_pending)` es 0 para cada servicio, y las conexiones en uso están por
  debajo del tamaño del pool; la alerta se resuelve en la siguiente evaluación de Prometheus.
- El tablero Dependencies no muestra nuevas esperas de conexión que pasen del tiempo límite.
- Las ventanas cortas de los objetivos del dinero bajan de sus umbrales:
  [Las operaciones que mueven dinero fallan](money-availability.md) y
  [Las operaciones que mueven dinero están lentas](money-latency.md).

## Qué no hacer

- No subas el tamaño de un pool ni `max_connections` de PostgreSQL antes de saber qué retiene las conexiones: un
  pool más grande frente a una base de datos lenta lleva la espera a la base de datos.
- No termines sesiones de la base de datos con SQL, y no reinicies PostgreSQL para liberar conexiones: cada
  servicio pierde todas sus conexiones a la vez, y cada operación en curso falla.
- No desactives la alerta.
