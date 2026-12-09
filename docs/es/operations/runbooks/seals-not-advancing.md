# Los sellos no avanzan

[English](../../../operations/runbooks/seals-not-advancing.md) <!-- source: sha256 f89f5b4ccdc20cee -->

Para quien opera el producto: qué significa la alerta de abajo, cómo confirmarla, qué hacer y cómo saber que ya pasó.

Alertas: `SealsNotAdvancing`

Gravedad: warning.

## Qué significa

Cada 10 segundos, el worker sella los asientos de cada organización que todavía no están en ningún sello, hasta 1.000
asientos por sello ([ADR 106](../../adr/0106-seals-by-membership-not-by-ranges.md)). Un sello es la evidencia, más
adelante, de que un asiento sellado no cambió. La salud del sistema sigue el sellado como el trabajo `sealing`,
cuyos pendientes son los asientos que esperan un sello. La alerta se dispara cuando ese trabajo lleva un minuto mal,
y el trabajo también está mal cuando el sellado no se mide
([cuándo está mal un trabajo](background-work.md#qué-significa)).

Nada en el camino del dinero espera un sello: los asientos se registran como antes. Lo que crece es el tramo
del libro mayor que todavía no está cubierto; una verificación reporta esos asientos como en espera, no como
verificados ([ADR 109](../../adr/0109-what-the-verification-detects.md)).

## Cómo se confirma

1. En el panel, la pantalla Salud del sistema (<http://127.0.0.1:8701/health>): el trabajo `sealing`, cuándo terminó
   bien por última vez, los asientos en espera y cuánto lleva esperando el más antiguo.
2. `make seals` muestra lo que espera un sello en todo el libro mayor.
3. En Explore, con Prometheus, el estado del trabajo (2 significa «mal») y los asientos en espera:

   ```
   max(ledger_health_state{part="job", name="sealing"})
   max(ledger_seals_entries_waiting)
   ```

   Grafana en <http://127.0.0.1:8703>, carpeta Payments ledger: Background work.
4. Las advertencias y los errores del worker, en Explore, con Loki:
   `{service_name="ledger-worker"} | severity_text =~ "WARN|ERROR"`.

## Qué hacer

- **El worker no está disponible**, y la medición de cada trabajo está desactualizada:
  `docker compose ps --all worker`; `make up` lo inicia.
- **El sellado falla en cada corrida**: el registro del worker dice por qué; la salud del sistema no anota ninguna
  falla de este trabajo, y una corrida cuyos sellos fallaron aun así cuenta como terminada bien. La base de datos
  rechaza un sello cuyos asientos no coinciden con los que el sello enumera: eso es un defecto, que se guarda con su
  línea del registro y su traza.
- **El trabajo está apagado** (`ledger.seals.sealing.enabled`): vuelve a encenderlo; los asientos que esperaron se
  sellan en las corridas siguientes.
- **Muchos asientos en espera**: cada corrida hace hasta 50 sellos de hasta 1.000 asientos por organización;
  `make seals` muestra cómo bajan, corrida tras corrida.
- Cuando los sellos vuelvan a avanzar, `make seals-verify` comprueba cada cadena.

## Cómo saber que ya pasó

- El trabajo `sealing` muestra «Bien» en la pantalla Salud del sistema, y la alerta se resuelve en la siguiente
  evaluación de Prometheus.
- `make seals` muestra solo lo que se registró en los últimos segundos.
- `make seals-verify` termina sin error.

## Qué no hacer

- No escribas sellos ni asientos sellados con SQL.
- No apagues el sellado ni subas los umbrales de la salud del sistema para acallar la alerta, y no desactives la
  alerta.
- No tomes un error de `make seals-verify` por una demora: una discrepancia es una alteración, y
  [Una invariante no se cumple](invariant-failing.md) dice qué hacer.
