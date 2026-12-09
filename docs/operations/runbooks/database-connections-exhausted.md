# A service waits for database connections

[Español](../../es/operations/runbooks/database-connections-exhausted.md)

For whoever operates the product: what the alert below means, how to confirm it, what to do and how to know it passed.

Alerts: `DatabaseConnectionsExhausted`

Severity: critical.

## What it means

Each Java service talks to PostgreSQL through a pool of connections: 20 for the API (`ledger-api`), 8 for the worker
(`ledger-worker`) and 10 for the simulator (`rail-simulator`). When every connection of a pool is taken, the next
request waits for one, and past the pool's connection timeout it fails. The alert fires once requests of a service
have waited for a minute, named by `service_name`.

While the API's pool is taken, the operations that move money are slow and then fail, and
[the money objectives](money-availability.md) burn; while the worker's is, its consumers and jobs fall behind.

What takes the connections: statements or locks that last longer than usual, so that each request holds its connection
longer; more load than the pool serves at that pace; the relay's rounds, each holding a connection while Kafka confirms,
and longer when Kafka is slow ([ADR 74](../../adr/0074-the-relay-keeps-the-order-of-each-key.md)); or a database that
is itself slow. PostgreSQL takes 60 connections on the local stack, more than the three pools together.

## How to confirm

1. Open Grafana at <http://127.0.0.1:8703>, folder Payments ledger: Dependencies for the pools, Processes for each
   service.
2. In Explore, with Prometheus, per service, the requests waiting, the connections in use and the pool's size:

   ```
   max by (service_name) (hikaricp_connections_pending)
   max by (service_name) (hikaricp_connections_active)
   max by (service_name) (hikaricp_connections_max)
   ```

3. A request that gave up waiting is logged, with the exception beside the message. In Explore, with Loki,
   `{service_name="ledger-api"} | severity_text =~ "WARN|ERROR"`, or the same for `ledger-worker` and `rail-simulator`.
4. What holds the connections: the slow traces, in Explore, with Tempo,
   `{ resource.service.name = "ledger-api" && duration > 500ms }`; their SQL spans name the statements and their time.
5. When the worker's pool is the one taken, the panel's System health screen (<http://127.0.0.1:8701/health>) shows its
   consumers and jobs falling behind.

## What to do

- **The database is slow or restarting**: `docker compose ps --all postgres` and
  `docker compose logs --since=15m postgres`. A stopped database starts again with `make up`, and the pools connect
  again on their own.
- **Kafka is slow, and the relay's rounds hold connections**: see whether it runs and answers
  (`docker compose ps --all kafka`, `docker compose logs --since=15m kafka`);
  [Events reach their consumers late](event-delivery.md) covers the rest.
- **One statement or lock holds the rest**: the slow traces name it. Operations on one wallet take turns on its balance
  by design, and a burst on one wallet passes when it ends. A statement slower than it should be is a defect: keep its
  trace.
- **More load than the stack is sized for**: it passes when the load ends. Sizing the pools again, in each service's
  `spring.datasource.hikari.maximum-pool-size`, with PostgreSQL's `max_connections` above every pool together, is a
  change reviewed and deployed, not a step in the middle of an incident.
- **A pool stays full with no load and no statement running**: keep the log lines and the traces, then restart that
  service alone, for instance `docker compose restart worker`. What was in flight is rolled back, or completed later by
  the worker, as when the stack's tests kill a process under load.

## How to know it passed

- `max by (service_name) (hikaricp_connections_pending)` is 0 for every service, and the connections in use are under
  the pool's size; the alert resolves at Prometheus's next evaluation.
- No new connection timeouts on the Dependencies dashboard.
- The money objectives' short windows fall under their lines: [Operations that move money fail](money-availability.md)
  and [Operations that move money are slow](money-latency.md).

## What not to do

- Do not raise a pool's size or PostgreSQL's `max_connections` before knowing what holds the connections: a bigger pool
  in front of a slow database moves the wait into the database.
- Do not end database sessions with SQL, and do not restart PostgreSQL to free connections: every service loses every
  connection at once, and every operation in flight fails.
- Do not turn the alert off.
